/*
 * Copyright 2026 Anton Tananaev (anton@traccar.org)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.traccar.api.gpswox;

import org.traccar.api.security.FeaturePermissions;
import org.traccar.model.ApiRecord;
import org.traccar.model.Device;
import org.traccar.model.ManagedUser;
import org.traccar.model.ObjectOperation;
import org.traccar.model.Permission;
import org.traccar.model.User;
import org.traccar.notification.NotificationMessage;
import org.traccar.notification.NotificatorManager;
import org.traccar.storage.StorageException;
import org.traccar.storage.query.Columns;
import org.traccar.storage.query.Condition;
import org.traccar.storage.query.Order;
import org.traccar.storage.query.Request;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Administration: clients (users), their objects and broadcast messages. Managers see the users they manage,
 * administrators see everybody.
 */
@Singleton
public class AdminApi extends GpswoxModule {

    private static final Map<String, Integer> CHANNEL_LIMITS = Map.of(
            "sms", 160, "apps", 100, "socket", 200, "email", 3000);
    private static final Map<String, String> CHANNEL_TITLES = Map.of(
            "email", "Email", "apps", "Mobile apps", "socket", "Popup notification", "sms", "SMS");
    private static final SecureRandom RANDOM = new SecureRandom();

    @Inject
    private DeviceApi deviceApi;

    @Inject
    private RecordApi recordApi;

    @Inject
    private NotificatorManager notificatorManager;

    @Override
    public void register(GpswoxRouter router) {
        router.add("GET", "admin/clients", this::clients);
        router.add("DELETE,POST", "admin/clients", this::deleteClients);
        router.add("POST", "admin/client", request -> saveClient(request, null));
        router.add("PUT", "admin/client", request -> saveClient(request, requireClient(request,
                request.getParams().getLong("id"))));
        router.add("GET", "admin/client/create", this::createData);
        router.add("POST", "admin/client/status", this::clientStatus);
        router.add("DELETE", "admin/client/{id}", request -> deleteClient(request, request.getPathId("id")));
        router.add("GET", "admin/client/{id}/devices", this::clientDevices);
        router.add("GET", "admin/client/{id}/edit", this::editData);
        router.add("GET", "admin/users/{id}/client", request -> map("data", AccountApi.client(
                requireClient(request, request.getPathId("id")))));
        router.add("POST", "admin/users/{id}/client", this::setClient);

        router.add("GET", "admin/devices", this::adminDevices);
        router.add("GET", "admin/device/{device}", this::adminDevice);
        router.add("POST", "admin/device/{device}/expiration", this::deviceExpiration);
        router.add("POST", "admin/device/{device}/status", this::deviceStatus);
        router.add("POST", "admin/device/{device}/user", request -> deviceUser(request, true));
        router.add("DELETE", "admin/device/{device}/user", request -> deviceUser(request, false));
        router.add("GET", "admin/device/{device}/users", this::deviceUsers);

        router.add("POST", "admin/broadcast_messages", this::sendBroadcast);
        router.add("DELETE", "admin/broadcast_messages", this::deleteBroadcasts);
        router.add("GET", "admin/broadcast_messages", this::broadcasts);
        router.add("GET", "admin/broadcast_messages/form_data", this::broadcastFormData);
        router.add("POST", "admin/broadcast_messages/receivers_count", this::receiversCount);
        router.add("GET", "admin/broadcast_messages/{id}", request -> ok("data", broadcastItem(request,
                requireBroadcast(request))));
        router.add("DELETE", "admin/broadcast_messages/{id}", request -> recordApi.deleteRecord(request,
                requireBroadcast(request)));
        router.add("POST", "admin/broadcast_messages/{id}/resend", this::resendBroadcast);
    }

    // Clients

    private User currentManager(GpswoxRequest request) throws StorageException {
        User user = user(request);
        if (!user.getAdministrator() && !user.getManager()) {
            throw GpswoxException.forbidden("Manager access required");
        }
        return user;
    }

    private List<User> managedUsers(GpswoxRequest request) throws StorageException {
        User current = currentManager(request);
        List<User> users = new ArrayList<>();
        if (current.getAdministrator()) {
            users.addAll(storage.getObjects(User.class, new Request(new Columns.All(), new Order("id"))));
        } else {
            users.addAll(storage.getObjects(User.class, new Request(new Columns.All(),
                    new Condition.Permission(User.class, current.getId(), ManagedUser.class).excludeGroups(),
                    new Order("id"))));
        }
        users.removeIf(User::getTemporary);
        return users;
    }

    private User requireClient(GpswoxRequest request, Long id) throws StorageException {
        if (id == null || id <= 0) {
            throw GpswoxException.required("id");
        }
        currentManager(request);
        User user = getObject(User.class, id);
        if (user == null || user.getTemporary()) {
            throw GpswoxException.notFound("Client not found");
        }
        permissionsService().checkUser(request.getUserId(), id);
        return user;
    }

    private Map<String, Object> clientItem(GpswoxRequest request, User user) throws StorageException {
        GpswoxFormat format = new GpswoxFormat(permissionsService().getServer(), user);
        GpswoxFormat viewer = format(request);
        int devices = storage.getObjects(Device.class, new Request(new Columns.Include("id"),
                new Condition.Permission(User.class, user.getId(), Device.class).excludeGroups())).size();
        Date expiration = user.getExpirationTime();
        return map(
                "id", user.getId(),
                "active", user.getDisabled() ? 0 : 1,
                "group_id", AccountApi.groupId(user),
                "manager_id", null,
                "billing_plan_id", null,
                "map_id", null,
                "devices_limit", user.getDeviceLimit() < 0 ? null : user.getDeviceLimit(),
                "users_limit", user.getUserLimit(),
                "email", user.getEmail(),
                "name", user.getName(),
                "phone_number", text(user.getPhone()),
                "subscription_expiration", expiration != null ? viewer.dateTime(expiration) : "0000-00-00 00:00:00",
                "expiration_date", expiration != null ? viewer.date(expiration) : null,
                "loged_at", null,
                "api_hash_expire", null,
                "available_maps", List.of(),
                "ungrouped_open", map("geofence_group", 1, "device_group", 1, "poi_group", 1, "route_group", 1),
                "week_start_day", user.getInteger("weekStartDay", 1),
                "top_toolbar_open", 1,
                "map_controls", List.of(),
                "created_at", null,
                "updated_at", null,
                "unit_of_altitude", format.altitudeUnit(),
                "lang", user.getString("language", "en"),
                "unit_of_distance", format.distanceUnit(),
                "unit_of_capacity", format.capacityUnit(),
                "timezone", format.getZone().getId(),
                "readonly", user.getReadonly(),
                "devices_count", devices,
                "client", AccountApi.client(user));
    }

    private Object clients(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        String search = params.getString("search_phrase");
        String filter = params.getString("filter");
        String deviceSearch = params.getString("search_device");
        List<User> users = managedUsers(request);
        List<Map<String, Object>> items = new ArrayList<>();
        for (User user : users) {
            if (search != null && !search.isEmpty() && !user.getEmail().toLowerCase(Locale.ROOT)
                    .contains(search.toLowerCase(Locale.ROOT)) && (user.getName() == null || !user.getName()
                    .toLowerCase(Locale.ROOT).contains(search.toLowerCase(Locale.ROOT)))) {
                continue;
            }
            if ("active".equals(filter) && user.getDisabled() || "inactive".equals(filter) && !user.getDisabled()) {
                continue;
            }
            if (deviceSearch != null && !deviceSearch.isEmpty()) {
                boolean found = storage.getObjects(Device.class, new Request(new Columns.All(),
                        new Condition.Permission(User.class, user.getId(), Device.class))).stream()
                        .anyMatch(device -> device.getName().toLowerCase(Locale.ROOT)
                                .contains(deviceSearch.toLowerCase(Locale.ROOT))
                                || device.getUniqueId().contains(deviceSearch));
                if (!found) {
                    continue;
                }
            }
            items.add(clientItem(request, user));
        }
        String sortBy = params.getString("sort_by", "email");
        Comparator<Map<String, Object>> comparator = Comparator.comparing(
                item -> String.valueOf(item.get(item.containsKey(sortBy) ? sortBy : "email")).toLowerCase(Locale.ROOT));
        items.sort("desc".equalsIgnoreCase(params.getString("sort")) ? comparator.reversed() : comparator);
        Map<String, Object> result = paginated(items, params, 50, "/api/admin/clients");
        result.put("links", List.of());
        return result;
    }

    private static String randomPassword() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            result.append(alphabet.charAt(RANDOM.nextInt(alphabet.length())));
        }
        return result.toString();
    }

    private void applyRole(GpswoxRequest request, User user, GpswoxParams params) throws StorageException {
        if (!params.has("group_id")) {
            return;
        }
        long role = params.getLong("group_id", 2);
        boolean admin = isAdmin(request);
        boolean operator = "operator".equals(user.getString(FeaturePermissions.ATTRIBUTE_ROLE));
        user.setAdministrator(role == 1);
        user.setReadonly(role == 4);
        if (role == 5) {
            user.setDeviceReadonly(true);
        } else if (operator) {
            user.setDeviceReadonly(false);
        }
        String[] names = {null, "admin", "user", "manager", "demo", "operator"};
        user.getAttributes().put(
                FeaturePermissions.ATTRIBUTE_ROLE, role >= 1 && role <= 5 ? names[(int) role] : "user");
        if (role == 3) {
            if (user.getUserLimit() == 0) {
                user.setUserLimit(-1);
            }
        } else if (admin || user.getUserLimit() != 0) {
            user.setUserLimit(0);
        }
        if (role == 1 && !admin) {
            throw GpswoxException.forbidden("Only administrators can create administrators");
        }
    }

    private Object saveClient(GpswoxRequest request, User existing) throws Exception {
        User current = currentManager(request);
        GpswoxParams params = request.getParams();
        GpswoxFormat format = format(request);
        User user = existing != null ? getObject(User.class, existing.getId()) : new User();
        User before = existing != null ? existing : new User();
        String email = params.getString("email");
        if (email != null && !email.isEmpty()) {
            if (!email.matches("[^@\\s:]+@[^@\\s]+")) {
                throw GpswoxException.validation("email", "The email must be a valid email address.");
            }
            email = email.toLowerCase(Locale.ROOT);
            User duplicate = storage.getObject(User.class, new Request(
                    new Columns.Include("id"), new Condition.Equals("email", email)));
            if (duplicate != null && duplicate.getId() != user.getId()) {
                throw GpswoxException.validation("email", "The email has already been taken.");
            }
            user.setEmail(email);
            if (user.getName() == null || user.getName().isEmpty() || existing == null) {
                user.setName(params.getString("name", email.substring(0, email.indexOf('@'))));
            }
        } else if (existing == null) {
            throw GpswoxException.required("email");
        }
        if (params.has("name")) {
            user.setName(params.getString("name"));
        }
        if (params.contains("phone_number")) {
            user.setPhone(blankToNull(params.getString("phone_number")));
        }
        if (params.contains("active")) {
            user.setDisabled(!params.getBoolean("active", true));
        }
        applyRole(request, user, params);
        if (params.contains("enable_devices_limit") || params.contains("devices_limit")) {
            boolean limited = params.getBoolean("enable_devices_limit", params.has("devices_limit"));
            user.setDeviceLimit(limited ? params.getInteger("devices_limit", 0) : -1);
        } else if (existing == null) {
            user.setDeviceLimit(-1);
        }
        if (params.contains("enable_expiration_date") || params.contains("expiration_date")) {
            boolean limited = params.getBoolean("enable_expiration_date", params.has("expiration_date"));
            Date date = limited ? params.getStoredDate("expiration_date", format.getZone()) : null;
            user.setExpirationTime(date != null ? new Date(date.getTime() + TimeUnit.DAYS.toMillis(1) - 1000) : null);
        }
        String password = params.getString("password");
        String generated = null;
        if (password != null && !password.isEmpty()) {
            String confirmation = params.getString("password_confirmation");
            if (confirmation != null && !confirmation.equals(password)) {
                throw GpswoxException.validation("password", "The password confirmation does not match.");
            }
            if (password.length() < 6) {
                throw GpswoxException.validation("password", "The password must be at least 6 characters.");
            }
            user.setPassword(password);
        } else if (existing == null || params.getBoolean("password_generate", false)) {
            generated = randomPassword();
            user.setPassword(generated);
        }
        AccountApi.applyClient(user, params);
        if (existing == null) {
            permissionsService().checkUserUpdate(request.getUserId(), new User(), user);
            if (!current.getAdministrator() && current.getUserLimit() > 0) {
                int count = storage.getObjects(User.class, new Request(new Columns.Include("id"),
                        new Condition.Permission(User.class, current.getId(), ManagedUser.class).excludeGroups()))
                        .size();
                if (count >= current.getUserLimit()) {
                    throw GpswoxException.forbidden("Manager user limit reached");
                }
            }
            user.setId(storage.addObject(user, new Request(new Columns.Exclude("id"))));
            storage.updateObject(user, new Request(
                    new Columns.Include("hashedPassword", "salt"), new Condition.Equals("id", user.getId())));
            actionLogger.create(request.getServletRequest(), request.getUserId(), user);
            if (current.getUserLimit() != 0 || current.getAdministrator()) {
                storage.addPermission(new Permission(User.class, current.getId(), ManagedUser.class, user.getId()));
                broadcastService.invalidatePermission(
                        true, User.class, current.getId(), ManagedUser.class, user.getId(), true);
                actionLogger.link(request.getServletRequest(), request.getUserId(),
                        User.class, current.getId(), ManagedUser.class, user.getId());
            }
        } else {
            updateUser(request, before, user, user.getHashedPassword() != null && !user.getHashedPassword()
                    .equals(before.getHashedPassword()));
        }
        if (params.contains("objects")) {
            Set<Long> wanted = new LinkedHashSet<>(params.getIds("objects"));
            Set<Long> currentDevices = new HashSet<>(linkedIds(User.class, user.getId(), Device.class));
            for (long id : wanted) {
                if (!currentDevices.contains(id)) {
                    link(request, User.class, user.getId(), Device.class, id);
                }
            }
            for (long id : currentDevices) {
                if (!wanted.contains(id)) {
                    unlink(request, User.class, user.getId(), Device.class, id);
                }
            }
        }
        Map<String, Object> result = ok("id", user.getId(), "item", clientItem(request, user));
        if (generated != null) {
            result.put("password", generated);
        }
        return result;
    }

    private Object createData(GpswoxRequest request) throws Exception {
        User current = currentManager(request);
        List<Map<String, Object>> roles = new ArrayList<>();
        if (current.getAdministrator()) {
            roles.add(option(1, "Admin"));
        }
        roles.add(option(2, "User"));
        roles.add(option(3, "Manager"));
        roles.add(option(4, "Demo"));
        roles.add(option(5, "Operator"));
        List<Map<String, Object>> managers = new ArrayList<>();
        for (User user : managedUsers(request)) {
            if (user.getManager() || user.getAdministrator()) {
                managers.add(option(user.getId(), user.getEmail()));
            }
        }
        List<Map<String, Object>> devices = new ArrayList<>();
        for (Device device : devices(request)) {
            devices.add(option(device.getId(), device.getName()));
        }
        return ok("data", map("roles", roles, "groups", roles, "managers", managers, "billing_plans", List.of(),
                "maps", List.of(), "devices", devices, "permissions", AccountApi.permissions(
                        permissionsService().getServer(), new User())));
    }

    private Object editData(GpswoxRequest request) throws Exception {
        User user = requireClient(request, request.getPathId("id"));
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) ((Map<String, Object>) createData(request)).get("data");
        data.put("item", clientItem(request, user));
        data.put("objects", linkedIds(User.class, user.getId(), Device.class));
        return ok("data", data);
    }

    private Object clientStatus(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        User user;
        if (params.has("id")) {
            user = requireClient(request, params.getLong("id"));
        } else if (params.has("email")) {
            User found = storage.getObject(User.class, new Request(new Columns.All(),
                    new Condition.Equals("email", params.getString("email").toLowerCase(Locale.ROOT))));
            if (found == null) {
                throw GpswoxException.notFound("Client not found");
            }
            user = requireClient(request, found.getId());
        } else {
            throw GpswoxException.required("id");
        }
        User after = getObject(User.class, user.getId());
        after.setDisabled(!params.getBoolean("status", params.getBoolean("active", true)));
        updateUser(request, user, after, false);
        return ok();
    }

    private Object deleteClient(GpswoxRequest request, long id) throws Exception {
        User user = requireClient(request, id);
        if (user.getId() == request.getUserId()) {
            throw GpswoxException.forbidden("You can not delete yourself");
        }
        if (user.getAdministrator() && !isAdmin(request)) {
            throw GpswoxException.forbidden("Only administrators can delete administrators");
        }
        storage.removeObject(User.class, new Request(new Condition.Equals("id", id)));
        cacheManager.invalidateObject(true, User.class, id, ObjectOperation.DELETE);
        actionLogger.remove(request.getServletRequest(), request.getUserId(), User.class, id);
        return ok();
    }

    private Object deleteClients(GpswoxRequest request) throws Exception {
        List<Long> ids = request.getParams().getIds("ids");
        if (ids.isEmpty()) {
            ids = request.getParams().getIds("id");
        }
        if (ids.isEmpty()) {
            throw GpswoxException.required("ids");
        }
        for (long id : ids) {
            deleteClient(request, id);
        }
        return ok();
    }

    private Map<String, Object> deviceSummary(Device device, GpswoxFormat format) {
        return map(
                "id", device.getId(),
                "active", !device.getDisabled(),
                "name", device.getName(),
                "imei", device.getUniqueId(),
                "sim_number", device.getPhone(),
                "device_model", device.getModel(),
                "plate_number", device.getString("plateNumber"),
                "vin", device.getString("vin"),
                "registration_number", device.getString("registrationNumber"),
                "object_owner", device.getContact(),
                "additional_notes", device.getString("notes"),
                "status", device.getStatus(),
                "last_connection", format.dateTime(device.getLastUpdate()),
                "expiration_date", device.getExpirationTime() != null
                        ? format.dateTime(device.getExpirationTime()) : null);
    }

    private Object clientDevices(GpswoxRequest request) throws Exception {
        User user = requireClient(request, request.getPathId("id"));
        GpswoxFormat format = format(request);
        List<Map<String, Object>> items = new ArrayList<>();
        for (Device device : storage.getObjects(Device.class, new Request(new Columns.All(),
                new Condition.Permission(User.class, user.getId(), Device.class), new Order("name")))) {
            items.add(deviceSummary(device, format));
        }
        GpswoxParams params = request.getParams();
        int perPage = Math.max(1, Math.min(1000, params.getInteger("limit", 30)));
        int page = Math.max(1, params.getInteger("page", 1));
        return ok("data", page(items, perPage, page), "pagination", pagination(items.size(), perPage, page,
                "/api/admin/client/" + user.getId() + "/devices"));
    }

    private Object setClient(GpswoxRequest request) throws Exception {
        User user = requireClient(request, request.getPathId("id"));
        User after = getObject(User.class, user.getId());
        AccountApi.applyClient(after, request.getParams());
        updateUser(request, user, after, false);
        return map("data", AccountApi.client(after));
    }

    // Devices

    private List<Device> managedDevices(GpswoxRequest request) throws StorageException {
        User current = currentManager(request);
        if (current.getAdministrator()) {
            return storage.getObjects(Device.class, new Request(new Columns.All(), new Order("name")));
        }
        return devices(request);
    }

    private Device requireManagedDevice(GpswoxRequest request) throws StorageException {
        currentManager(request);
        return requireObject(request, Device.class, request.getPathId("device"), "device");
    }

    private Object adminDevices(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        GpswoxFormat format = format(request);
        String search = params.getString("s", params.getString("search_phrase"));
        List<Map<String, Object>> items = new ArrayList<>();
        for (Device device : managedDevices(request)) {
            if (search == null || search.isEmpty()
                    || device.getName().toLowerCase(Locale.ROOT).contains(search.toLowerCase(Locale.ROOT))
                    || device.getUniqueId().contains(search)) {
                Map<String, Object> item = deviceSummary(device, format);
                if (params.getStrings("includes").contains("users")) {
                    item.put("users", ownerIds(User.class, Device.class, device.getId()));
                }
                items.add(item);
            }
        }
        int perPage = Math.max(1, Math.min(1000, params.getInteger("limit", 30)));
        int page = Math.max(1, params.getInteger("page", 1));
        return ok("data", page(items, perPage, page), "pagination",
                pagination(items.size(), perPage, page, "/api/admin/devices"));
    }

    private Object adminDevice(GpswoxRequest request) throws Exception {
        Device device = requireManagedDevice(request);
        GpswoxFormat format = format(request);
        Map<String, Object> data = deviceApi.deviceData(device, format, true);
        data.put("users", ownerIds(User.class, Device.class, device.getId()));
        data.put("status", device.getStatus());
        return ok("data", data);
    }

    private Object deviceExpiration(GpswoxRequest request) throws Exception {
        Device device = requireManagedDevice(request);
        String value = request.getParams().getString("expiration_date");
        if (value == null) {
            throw GpswoxException.required("expiration_date");
        }
        Date date = GpswoxParams.parseStoredDate("expiration_date", value, format(request).getZone());
        device.setExpirationTime(date != null ? new Date(date.getTime() + TimeUnit.DAYS.toMillis(1) - 1000) : null);
        update(request, device);
        return ok();
    }

    private Object deviceStatus(GpswoxRequest request) throws Exception {
        Device device = requireManagedDevice(request);
        device.setDisabled(!request.getParams().getBoolean("active", true));
        update(request, device);
        return ok();
    }

    private User targetUser(GpswoxRequest request) throws StorageException {
        GpswoxParams params = request.getParams();
        if (params.has("user_id")) {
            return requireClient(request, params.getLong("user_id"));
        }
        String email = params.getString("email");
        if (email == null || email.isEmpty()) {
            throw GpswoxException.required("user_id");
        }
        User user = storage.getObject(User.class, new Request(new Columns.All(),
                new Condition.Equals("email", email.toLowerCase(Locale.ROOT))));
        if (user == null) {
            throw GpswoxException.notFound("User not found");
        }
        return requireClient(request, user.getId());
    }

    private Object deviceUser(GpswoxRequest request, boolean assign) throws Exception {
        Device device = requireManagedDevice(request);
        User user = targetUser(request);
        if (assign) {
            link(request, User.class, user.getId(), Device.class, device.getId());
        } else {
            unlink(request, User.class, user.getId(), Device.class, device.getId());
        }
        return ok();
    }

    private Object deviceUsers(GpswoxRequest request) throws Exception {
        Device device = requireManagedDevice(request);
        List<Map<String, Object>> items = new ArrayList<>();
        for (long id : ownerIds(User.class, Device.class, device.getId())) {
            User user = getObject(User.class, id);
            if (user != null && !user.getTemporary()) {
                items.add(map("id", user.getId(), "email", user.getEmail(), "active", user.getDisabled() ? 0 : 1));
            }
        }
        GpswoxParams params = request.getParams();
        int perPage = Math.max(1, Math.min(1000, params.getInteger("limit", 30)));
        int page = Math.max(1, params.getInteger("page", 1));
        return ok("data", page(items, perPage, page), "pagination", pagination(items.size(), perPage, page,
                "/api/admin/device/" + device.getId() + "/users"));
    }

    // Broadcast messages

    private Set<String> availableChannels() {
        Set<String> available = new HashSet<>();
        notificatorManager.getAllNotificatorTypes().forEach(typed -> available.add(typed.type()));
        Set<String> result = new LinkedHashSet<>();
        if (available.contains("mail")) {
            result.add("email");
        }
        if (available.contains("firebase") || available.contains("traccar")) {
            result.add("apps");
        }
        if (available.contains("web")) {
            result.add("socket");
        }
        if (available.contains("sms")) {
            result.add("sms");
        }
        return result;
    }

    private String notificator(String channel) {
        Set<String> available = new HashSet<>();
        notificatorManager.getAllNotificatorTypes().forEach(typed -> available.add(typed.type()));
        return switch (channel) {
            case "email" -> "mail";
            case "apps" -> available.contains("firebase") ? "firebase" : "traccar";
            case "socket" -> "web";
            default -> "sms";
        };
    }

    private List<User> receivers(GpswoxRequest request, GpswoxParams filters) throws StorageException {
        List<Long> groups = filters.getIds("user_groups");
        List<Long> userIds = filters.getIds("users");
        List<Long> deviceIds = filters.getIds("devices");
        boolean expired = filters.getBoolean("expired", false);
        Long expiringDays = filters.getLong("expiring_days");
        Set<Long> deviceUsers = new HashSet<>();
        for (long deviceId : deviceIds) {
            deviceUsers.addAll(ownerIds(User.class, Device.class, deviceId));
        }
        long now = System.currentTimeMillis();
        List<User> result = new ArrayList<>();
        for (User user : managedUsers(request)) {
            Date expiration = user.getExpirationTime();
            if (!groups.isEmpty() && !groups.contains((long) AccountApi.groupId(user))
                    || !userIds.isEmpty() && !userIds.contains(user.getId())
                    || !deviceIds.isEmpty() && !deviceUsers.contains(user.getId())
                    || expired && (expiration == null || expiration.getTime() > now)
                    || expiringDays != null && (expiration == null || expiration.getTime() < now
                    || expiration.getTime() > now + TimeUnit.DAYS.toMillis(expiringDays))) {
                continue;
            }
            result.add(user);
        }
        return result;
    }

    private Map<String, Object> broadcastItem(GpswoxRequest request, ApiRecord record) throws StorageException {
        GpswoxFormat format = format(request);
        String channel = record.getString("channel", "");
        int status = record.getInteger("status", 0);
        return map(
                "id", record.getId(),
                "user_id", record.getUserId(),
                "channel", channel,
                "channel_title", CHANNEL_TITLES.getOrDefault(channel, channel),
                "title", record.getString("title"),
                "content", record.getString("content", ""),
                "status", status,
                "status_title", status >= 10 ? "Completed" : status == 0 ? "Pending" : "Sending",
                "total", record.getInteger("total", 0),
                "success", record.getInteger("success", 0),
                "fail", record.getInteger("fail", 0),
                "progress", record.getInteger("progress", 0),
                "filters", record.getAttributes().get("filters"),
                "created_at", format.dateTime(record.getCreated()),
                "updated_at", format.dateTime(record.getUpdated()));
    }

    private ApiRecord requireBroadcast(GpswoxRequest request) throws StorageException {
        permissionsService().checkAdmin(request.getUserId());
        ApiRecord record = recordApi.requireOwnRecord(request, ApiRecord.TYPE_BROADCAST, request.getPathId("id"));
        if (record.getUserId() != request.getUserId()) {
            throw GpswoxException.notFound("Not found");
        }
        return record;
    }

    private ApiRecord deliver(GpswoxRequest request, String channel, String title, String content,
            Map<String, Object> filters) throws Exception {
        GpswoxParams filterParams = new GpswoxParams(filters, objectMapper);
        List<User> users = receivers(request, filterParams);
        ApiRecord record = new ApiRecord();
        record.getAttributes().put("channel", channel);
        if (title != null) {
            record.getAttributes().put("title", title);
        }
        record.getAttributes().put("content", content);
        record.getAttributes().put("filters", filters);
        record.getAttributes().put("total", users.size());
        record.getAttributes().put("status", 0);
        recordApi.saveRecord(request, ApiRecord.TYPE_BROADCAST, record, true);
        int success = 0;
        int fail = 0;
        if (availableChannels().contains(channel)) {
            String type = notificator(channel);
            NotificationMessage message = new NotificationMessage(
                    title != null ? title : "Message", content, content, false);
            for (User user : users) {
                try {
                    notificatorManager.getNotificator(type).sendAsync(user, message, null, null).get();
                    success++;
                } catch (Exception e) {
                    fail++;
                }
            }
        } else {
            fail = users.size();
        }
        record.getAttributes().put("success", success);
        record.getAttributes().put("fail", fail);
        record.getAttributes().put("progress", 100);
        record.getAttributes().put("status", 10);
        recordApi.saveRecord(request, ApiRecord.TYPE_BROADCAST, record, false);
        return record;
    }

    private Object sendBroadcast(GpswoxRequest request) throws Exception {
        permissionsService().checkAdmin(request.getUserId());
        GpswoxParams params = request.getParams();
        List<String> channels = params.getStrings("channels");
        if (channels.isEmpty()) {
            throw GpswoxException.required("channels");
        }
        String title = params.getString("title");
        String content = params.getString("content");
        if (content == null || content.isEmpty()) {
            throw GpswoxException.required("content");
        }
        int limit = Integer.MAX_VALUE;
        for (String channel : channels) {
            if (!CHANNEL_LIMITS.containsKey(channel)) {
                throw GpswoxException.validation("channels", "The selected channel " + channel + " is invalid.");
            }
            if (("email".equals(channel) || "apps".equals(channel)) && (title == null || title.isEmpty())) {
                throw GpswoxException.required("title");
            }
            limit = Math.min(limit, CHANNEL_LIMITS.get(channel));
        }
        if (content.length() > limit) {
            throw GpswoxException.validation("content", "The content may not be greater than " + limit
                    + " characters.");
        }
        Map<String, Object> filters = params.getMap("receivers").getValues();
        List<Map<String, Object>> data = new ArrayList<>();
        for (String channel : new LinkedHashSet<>(channels)) {
            data.add(broadcastItem(request, deliver(request, channel, title, content, filters)));
        }
        return ok("data", data);
    }

    private Object deleteBroadcasts(GpswoxRequest request) throws Exception {
        permissionsService().checkAdmin(request.getUserId());
        for (long id : request.getParams().getIds("id")) {
            ApiRecord record = getObject(ApiRecord.class, id);
            if (record != null && ApiRecord.TYPE_BROADCAST.equals(record.getType())
                    && record.getUserId() == request.getUserId()) {
                recordApi.deleteRecord(request, record);
            }
        }
        return ok();
    }

    private Object broadcasts(GpswoxRequest request) throws Exception {
        permissionsService().checkAdmin(request.getUserId());
        GpswoxParams params = request.getParams();
        String search = params.getString("search_phrase");
        List<Map<String, Object>> items = new ArrayList<>();
        for (ApiRecord record : recordApi.records(ApiRecord.TYPE_BROADCAST, request.getUserId())) {
            Map<String, Object> item = broadcastItem(request, record);
            if (search == null || search.isEmpty() || String.valueOf(item.get("content")).toLowerCase(Locale.ROOT)
                    .contains(search.toLowerCase(Locale.ROOT)) || String.valueOf(item.get("title"))
                    .toLowerCase(Locale.ROOT).contains(search.toLowerCase(Locale.ROOT))) {
                items.add(item);
            }
        }
        boolean ascending = "asc".equalsIgnoreCase(params.getString("sort_dir"));
        items.sort(Comparator.comparing(item -> (Long) item.get("id")));
        if (!ascending) {
            Collections.reverse(items);
        }
        int perPage = Math.max(1, Math.min(1000, params.getInteger("limit", 25)));
        int page = Math.max(1, params.getInteger("page", 1));
        return ok("data", page(items, perPage, page), "pagination",
                pagination(items.size(), perPage, page, "/api/admin/broadcast_messages"));
    }

    private Object broadcastFormData(GpswoxRequest request) throws Exception {
        permissionsService().checkAdmin(request.getUserId());
        List<Map<String, Object>> channels = new ArrayList<>();
        for (String channel : availableChannels()) {
            channels.add(map("id", channel, "title", CHANNEL_TITLES.get(channel)));
        }
        return ok(
                "channels", channels,
                "user_groups", List.of(map("id", 1, "title", "Admin"), map("id", 3, "title", "Manager"),
                        map("id", 2, "title", "User"), map("id", 4, "title", "Demo")),
                "billing_plans", List.of(),
                "receivers_count", managedUsers(request).size());
    }

    private Object receiversCount(GpswoxRequest request) throws Exception {
        permissionsService().checkAdmin(request.getUserId());
        return ok("count", receivers(request, request.getParams().getMap("receivers")).size());
    }

    @SuppressWarnings("unchecked")
    private Object resendBroadcast(GpswoxRequest request) throws Exception {
        ApiRecord original = requireBroadcast(request);
        Object filters = original.getAttributes().get("filters");
        ApiRecord record = deliver(request, original.getString("channel"), original.getString("title"),
                original.getString("content", ""), filters instanceof Map<?, ?> map
                        ? (Map<String, Object>) map : new LinkedHashMap<>());
        return ok("data", broadcastItem(request, record));
    }

}
