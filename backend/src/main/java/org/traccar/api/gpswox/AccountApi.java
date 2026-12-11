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

import org.traccar.api.security.CodeRequiredException;
import org.traccar.api.security.FeaturePermissions;
import org.traccar.api.security.LoginResult;
import org.traccar.api.security.LoginService;
import org.traccar.api.signature.TokenManager;
import org.traccar.api.signature.TokenPurpose;
import org.traccar.config.Keys;
import org.traccar.helper.model.UserUtil;
import org.traccar.mail.MailManager;
import org.traccar.model.Group;
import org.traccar.model.Server;
import org.traccar.model.User;
import org.traccar.notification.TextTemplateFormatter;
import org.traccar.storage.StorageException;
import org.traccar.storage.query.Columns;
import org.traccar.storage.query.Condition;
import org.traccar.storage.query.Request;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.security.SecureRandom;
import java.time.DayOfWeek;
import java.time.Month;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Authentication, account setup, push tokens and client details.
 */
@Singleton
public class AccountApi extends GpswoxModule {

    private static final long TOKEN_DAYS = 365;
    private static final long ONE_TIME_TOKEN_MINUTES = 5;
    private static final String[] PERMISSION_GROUPS = {
        "devices", "alerts", "geofences", "routes", "poi", "reports", "drivers", "custom_events",
        "user_gprs_templates", "user_sms_templates", "sms_gateway", "send_command", "history", "maintenance",
        "camera", "tasks", "chat", "sharing", "events", "sensors", "services", "task_sets", "device_expenses"};

    private static final String[] CLIENT_FIELDS = {
        "first_name", "last_name", "birth_date", "personal_code", "address", "comment"};

    private static final List<String> TIMEZONES = ZoneId.getAvailableZoneIds().stream()
            .filter(zone -> zone.contains("/") && !zone.startsWith("Etc/") && !zone.startsWith("SystemV/"))
            .sorted().toList();

    @Inject
    private LoginService loginService;

    @Inject
    private TokenManager tokenManager;

    @Inject
    private MailManager mailManager;

    @Inject
    private TextTemplateFormatter textTemplateFormatter;

    @Override
    public void register(GpswoxRouter router) {
        router.open("POST", "login", this::login);
        router.add("POST", "one_time_token", this::oneTimeToken);
        router.open("GET", "password_reminder", this::passwordReminder);
        router.open("POST", "password_reminder", this::passwordChange);
        router.open("POST", "register", this::register);
        router.open("GET", "registration_status", this::registrationStatus);
        router.add("POST", "change_password", this::changePassword);
        router.add("POST", "edit_setup", this::editSetup);
        router.add("GET", "edit_setup_data", this::editSetupData);
        router.add("GET", "get_user_data", this::getUserData);
        router.add("GET", "services_keys", this::servicesKeys);
        router.add("POST", "fcm_token", this::fcmToken);
        router.add("GET", "user_client", this::getClient);
        router.add("POST", "user_client", this::setClient);
    }

    /**
     * GPSWOX user group: 1 admin, 2 user, 3 manager, 4 demo, 5 operator.
     */
    public static int groupId(User user) {
        if (user.getAdministrator()) {
            return 1;
        } else if (user.getManager()) {
            return 3;
        } else if ("operator".equals(user.getString(FeaturePermissions.ATTRIBUTE_ROLE))) {
            return 5;
        } else if (user.getReadonly()) {
            return 4;
        }
        return 2;
    }

    /**
     * Permissions of the user: the matrix of the client dialog combined with the Traccar restrictions.
     */
    public static Map<String, Object> permissions(Server server, User user) {
        boolean admin = user.getAdministrator();
        boolean readonly = !admin && (user.getReadonly() || server.getReadonly());
        Map<String, Object> result = map();
        for (String group : PERMISSION_GROUPS) {
            String feature = switch (group) {
                case "services" -> FeaturePermissions.MAINTENANCE;
                case "sensors", "sms_gateway" -> null;
                default -> group;
            };
            boolean view = FeaturePermissions.allowed(user, feature, FeaturePermissions.VIEW);
            boolean edit = !readonly && FeaturePermissions.allowed(user, feature, FeaturePermissions.EDIT);
            boolean remove = !readonly && FeaturePermissions.allowed(user, feature, FeaturePermissions.REMOVE);
            switch (group) {
                case "devices" -> {
                    boolean deviceReadonly = !admin && (user.getDeviceReadonly() || server.getDeviceReadonly());
                    edit = edit && !deviceReadonly;
                    remove = remove && !deviceReadonly;
                }
                case "send_command" -> {
                    view = view && (admin || !user.getLimitCommands() && !server.getLimitCommands());
                    edit = view;
                    remove = false;
                }
                case "reports" -> view = view && (admin || !user.getDisableReports() && !server.getDisableReports());
                case "sensors" -> {
                    edit = admin;
                    remove = admin;
                }
                case "sms_gateway" -> {
                    view = false;
                    edit = false;
                    remove = false;
                }
                default -> {
                }
            }
            result.put(group, map(
                    "view", view ? 1 : 0, "edit", edit && view ? 1 : 0, "remove", remove && view ? 1 : 0));
        }
        return result;
    }

    private String issueToken(User user, long duration, TimeUnit unit) throws Exception {
        Date expiration = new Date(System.currentTimeMillis() + unit.toMillis(duration));
        if (user.getExpirationTime() != null && user.getExpirationTime().before(expiration)) {
            expiration = user.getExpirationTime();
        }
        return tokenManager.generateToken(user.getId(), expiration, TokenPurpose.ACCESS);
    }

    private Object login(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        String email = params.getString("email");
        String password = params.getString("password");
        if (email == null || email.isEmpty()) {
            throw GpswoxException.required("email");
        }
        if (password == null || password.isEmpty()) {
            throw GpswoxException.required("password");
        }
        LoginResult result;
        try {
            Long code = params.getLong("code");
            result = loginService.login(email, password, code != null ? code.intValue() : null);
        } catch (CodeRequiredException e) {
            throw new GpswoxException(401, "Two-factor authentication code is required.");
        } catch (SecurityException e) {
            throw new GpswoxException(401, e.getMessage());
        }
        if (result == null || result.getUser() == null) {
            actionLogger.failedLogin(request.getServletRequest());
            throw new GpswoxException(401, "Wrong email or password.");
        }
        User user = result.getUser();
        String as = params.getString("as");
        if (as != null && !as.isEmpty() && !as.equalsIgnoreCase(user.getEmail())) {
            User target = storage.getObject(User.class, new Request(
                    new Columns.All(), new Condition.Equals("email", as.toLowerCase(Locale.ROOT))));
            if (target == null) {
                throw GpswoxException.notFound("User not found");
            }
            permissionsService().checkUser(user.getId(), target.getId());
            user = target;
        }
        actionLogger.login(request.getServletRequest(), user.getId());
        return ok(
                "user_api_hash", issueToken(user, TOKEN_DAYS, TimeUnit.DAYS),
                "permissions", permissions(permissionsService().getServer(), user));
    }

    private Object oneTimeToken(GpswoxRequest request) throws Exception {
        String email = request.getParams().getString("email");
        if (email == null || email.isEmpty()) {
            throw GpswoxException.required("email");
        }
        User target = storage.getObject(User.class, new Request(
                new Columns.All(), new Condition.Equals("email", email.toLowerCase(Locale.ROOT))));
        if (target == null) {
            throw GpswoxException.notFound("User not found");
        }
        permissionsService().checkUser(request.getUserId(), target.getId());
        return ok("token", issueToken(target, ONE_TIME_TOKEN_MINUTES, TimeUnit.MINUTES));
    }

    private Object passwordReminder(GpswoxRequest request) throws Exception {
        String email = request.getParams().getString("email");
        if (email == null || email.isEmpty()) {
            throw GpswoxException.required("email");
        }
        if (!mailManager.getEmailEnabled()) {
            return map("success", 0, "message", "Email is not configured on this server.");
        }
        User user = storage.getObject(User.class, new Request(
                new Columns.All(), new Condition.Equals("email", email.toLowerCase(Locale.ROOT))));
        if (user != null) {
            var context = textTemplateFormatter.prepareContext(
                    permissionsService().getServer(), user, TokenPurpose.PASSWORD);
            var message = textTemplateFormatter.formatMessage(context, "passwordReset", false);
            mailManager.sendMessage(user, true, message.subject(), message.body()).get();
        }
        // Same answer for unknown addresses, so accounts cannot be discovered
        return map("success", 1);
    }

    private Object passwordChange(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        String email = params.getString("email");
        String code = params.getString("code");
        String password = params.getString("password");
        if (code == null || code.isEmpty()) {
            throw GpswoxException.required("code");
        }
        if (password == null || password.length() < 6) {
            throw GpswoxException.validation("password", "The password must be at least 6 characters.");
        }
        long userId;
        try {
            userId = tokenManager.verifyToken(code, TokenPurpose.PASSWORD).getUserId();
        } catch (Exception e) {
            throw GpswoxException.validation("code", "The code is invalid or has expired.");
        }
        User user = getObject(User.class, userId);
        if (user == null || email != null && !email.isEmpty() && !email.equalsIgnoreCase(user.getEmail())) {
            throw GpswoxException.validation("code", "The code is invalid or has expired.");
        }
        user.setPassword(password);
        storage.updateObject(user, new Request(
                new Columns.Include("hashedPassword", "salt"), new Condition.Equals("id", userId)));
        return map("success", 1);
    }

    private Object register(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        Server server = permissionsService().getServer();
        if (!server.getRegistration() && !UserUtil.isEmpty(storage)) {
            return map("status", 0, "message", "Registration is disabled.");
        }
        String email = params.getString("email");
        if (email == null || !email.matches("[^@\\s:]+@[^@\\s]+")) {
            throw GpswoxException.validation("email", "The email must be a valid email address.");
        }
        email = email.toLowerCase(Locale.ROOT);
        if (storage.getObject(User.class, new Request(
                new Columns.Include("id"), new Condition.Equals("email", email))) != null) {
            throw GpswoxException.validation("email", "The email has already been taken.");
        }
        String password = params.getString("password");
        boolean generated = password == null || password.isEmpty();
        if (generated && !mailManager.getEmailEnabled()) {
            throw GpswoxException.required("password");
        }
        if (generated) {
            password = randomPassword();
        } else if (password.length() < 6) {
            throw GpswoxException.validation("password", "The password must be at least 6 characters.");
        }
        if (server.getBoolean(Keys.WEB_TOTP_FORCE.getKey())) {
            return map("status", 0, "message", "Registration requires a one-time password key.");
        }
        User user = new User();
        user.setName(params.getString("name", email.substring(0, email.indexOf('@'))));
        user.setEmail(email);
        user.setPassword(password);
        if (UserUtil.isEmpty(storage)) {
            user.setAdministrator(true);
        }
        UserUtil.setUserDefaults(user, config);
        user.setId(storage.addObject(user, new Request(new Columns.Exclude("id"))));
        storage.updateObject(user, new Request(
                new Columns.Include("hashedPassword", "salt"), new Condition.Equals("id", user.getId())));
        actionLogger.create(request.getServletRequest(), 0, user);
        if (generated) {
            mailManager.sendMessage(user, true, "Your account",
                    "Your account has been created.<br>Email: " + email + "<br>Password: " + password).get();
            return ok("message", "Registration successful, check your email.");
        }
        return ok("message", "Registration successful.");
    }

    private static String randomPassword() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
        SecureRandom random = new SecureRandom();
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            result.append(alphabet.charAt(random.nextInt(alphabet.length())));
        }
        return result.toString();
    }

    private Object registrationStatus(GpswoxRequest request) throws StorageException {
        return map("status", permissionsService().getServer().getRegistration() ? 1 : 0);
    }

    private Object changePassword(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        String password = params.getString("password");
        if (password == null || password.length() < 6) {
            throw GpswoxException.validation("password", "The password must be at least 6 characters.");
        }
        String confirmation = params.getString("password_confirmation");
        if (confirmation != null && !confirmation.equals(password)) {
            throw GpswoxException.validation("password", "The password confirmation does not match.");
        }
        User before = user(request);
        User after = getObject(User.class, request.getUserId());
        after.setPassword(password);
        updateUser(request, before, after, true);
        return ok();
    }

    private static String distanceUnit(String gpswoxUnit) {
        return switch (gpswoxUnit) {
            case "mi" -> "mi";
            case "nm" -> "nmi";
            default -> "km";
        };
    }

    private Map<String, Object> setupItem(User user, GpswoxFormat format) {
        String zone = format.getZone().getId();
        int timezoneId = TIMEZONES.indexOf(zone) + 1;
        return map(
                "id", user.getId(),
                "email", user.getEmail(),
                "unit_of_distance", format.distanceUnit(),
                "unit_of_capacity", format.capacityUnit(),
                "unit_of_altitude", format.altitudeUnit(),
                "timezone_id", timezoneId > 0 ? timezoneId : null,
                "timezone", zone,
                "week_start_day", user.getInteger("weekStartDay", 1),
                "lang", user.getString("language", "en"),
                "sms_gateway", 0,
                "sms_gateway_url", "",
                "map_id", null);
    }

    private Object editSetup(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        User before = user(request);
        User after = getObject(User.class, request.getUserId());
        Map<String, Object> attributes = after.getAttributes();
        String distance = params.getString("unit_of_distance");
        if (distance != null && !distance.isEmpty()) {
            String unit = distanceUnit(distance);
            attributes.put("distanceUnit", unit);
            attributes.put("speedUnit", switch (unit) {
                case "mi" -> "mph";
                case "nmi" -> "kn";
                default -> "kmh";
            });
        }
        String capacity = params.getString("unit_of_capacity");
        if (capacity != null && !capacity.isEmpty()) {
            attributes.put("volumeUnit", capacity.equals("gl") ? "usGal" : "ltr");
        }
        String altitude = params.getString("unit_of_altitude");
        if (altitude != null && !altitude.isEmpty()) {
            attributes.put("altitudeUnit", altitude.equals("ft") ? "ft" : "m");
        }
        String timezone = params.getString("timezone_id");
        if (timezone != null && !timezone.isEmpty()) {
            attributes.put("timezone", resolveTimezone(timezone));
        }
        Long weekStart = params.getLong("week_start_day");
        if (weekStart != null) {
            attributes.put("weekStartDay", weekStart.intValue());
        }
        String language = params.getString("lang");
        if (language != null && language.matches("[a-zA-Z_-]{2,10}")) {
            attributes.put("language", language);
        }
        updateUser(request, before, after, false);
        return ok("id", after.getId());
    }

    static int timezoneId(String zone) {
        return TIMEZONES.indexOf(zone) + 1;
    }

    static String resolveTimezone(String value) {
        if (value.matches("\\d+")) {
            int index = Integer.parseInt(value) - 1;
            if (index >= 0 && index < TIMEZONES.size()) {
                return TIMEZONES.get(index);
            }
            throw GpswoxException.validation("timezone_id", "The selected timezone id is invalid.");
        }
        try {
            return ZoneId.of(value).getId();
        } catch (Exception e) {
            throw GpswoxException.validation("timezone_id", "The selected timezone id is invalid.");
        }
    }

    static List<Map<String, Object>> timezoneOptions() {
        List<Map<String, Object>> result = new ArrayList<>();
        ZonedDateTime now = ZonedDateTime.now();
        for (int i = 0; i < TIMEZONES.size(); i++) {
            String zone = TIMEZONES.get(i);
            String offset = now.withZoneSameInstant(ZoneId.of(zone)).getOffset().getId();
            String title = "(UTC" + (offset.equals("Z") ? "+00:00" : offset) + ") " + zone;
            Map<String, Object> item = option(i + 1, title);
            item.put("zone", zone);
            result.add(item);
        }
        return result;
    }

    private static List<Map<String, Object>> options(String... values) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (int i = 0; i + 1 < values.length; i += 2) {
            result.add(option(values[i], values[i + 1]));
        }
        return result;
    }

    private Object editSetupData(GpswoxRequest request) throws Exception {
        User user = user(request);
        GpswoxFormat format = format(request);
        List<Map<String, Object>> groups = new ArrayList<>();
        for (Group group : userObjects(request.getUserId(), Group.class)) {
            groups.add(map("id", group.getId(), "title", group.getName(), "open", true));
        }
        List<Map<String, Object>> weekdays = new ArrayList<>();
        for (DayOfWeek day : DayOfWeek.values()) {
            weekdays.add(option(day.getValue(), day.getDisplayName(TextStyle.FULL, Locale.ENGLISH)));
        }
        List<Map<String, Object>> months = new ArrayList<>();
        for (Month month : Month.values()) {
            months.add(option(month.getValue(), month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)));
        }
        return ok(
                "item", setupItem(user, format),
                "timezones", timezoneOptions(),
                "units_of_distance", options("km", "Kilometer", "mi", "Mile", "nm", "Nautical mile"),
                "units_of_capacity", options("lt", "Liter", "gl", "Gallon"),
                "units_of_altitude", options("mt", "Meter", "ft", "Feet"),
                "groups", groups,
                "sms_queue_count", 0,
                "request_method_select", options("get", "GET", "post", "POST", "app", "SMS gateway app"),
                "encoding_select", options("0", "None", "json", "JSON"),
                "authentication_select", options("0", "No", "1", "Yes"),
                "dst_types", options("none", "None", "exact", "Exact date", "other", "Other"),
                "user_dst", null,
                "months", months,
                "weekdays", weekdays,
                "week_pos", options("1", "First", "2", "Second", "3", "Third", "4", "Fourth", "last", "Last"),
                "dst_countries", List.of(),
                "week_start_days", options("1", "Monday", "7", "Sunday"));
    }

    private Object getUserData(GpswoxRequest request) throws Exception {
        User user = user(request);
        Server server = permissionsService().getServer();
        Date expiration = user.getExpirationTime();
        GpswoxFormat format = format(request);
        Long daysLeft = expiration != null
                ? Math.max(0, TimeUnit.MILLISECONDS.toDays(expiration.getTime() - System.currentTimeMillis())) : null;
        return map(
                "user_id", user.getId(),
                "manager_id", null,
                "email", user.getEmail(),
                "name", user.getName(),
                "phone_number", text(user.getPhone()),
                "subscription_expiration", expiration != null ? format.dateTime(expiration) : "0000-00-00 00:00:00",
                "expiration_date", expiration != null ? format.date(expiration) : null,
                "days_left", daysLeft,
                "plan", user.getAdministrator() ? "Admin" : "User",
                "devices_limit", user.getDeviceLimit() < 0 ? null : user.getDeviceLimit(),
                "group_id", groupId(user),
                "role_id", groupId(user),
                "lang", user.getString("language", "en"),
                "created_at", null,
                "unit_of_distance", format.distanceUnit(),
                "unit_of_capacity", format.capacityUnit(),
                "unit_of_altitude", format.altitudeUnit(),
                "timezone", format.getZone().getId(),
                "permissions", permissions(server, user),
                "client", client(user));
    }

    private Object servicesKeys(GpswoxRequest request) throws StorageException {
        Server server = permissionsService().getServer();
        User user = user(request);
        Map<String, Object> maps = map();
        String[][] keys = {
            {"google", "googleKey"}, {"bing", "bingKey"}, {"mapbox", "mapboxAccessToken"},
            {"maptiler", "mapTilerKey"}, {"locationiq", "locationIqKey"}, {"tomtom", "tomTomKey"},
            {"here", "hereKey"}};
        for (String[] key : keys) {
            String value = user.getString(key[1], server.getString(key[1]));
            if (value != null && !value.isEmpty()) {
                maps.put(key[0], map("key", value));
            }
        }
        return ok("items", map("maps", maps));
    }

    private Object fcmToken(GpswoxRequest request) throws Exception {
        String token = request.getParams().getString("token");
        if (token == null || token.isEmpty()) {
            throw GpswoxException.required("token");
        }
        if (!token.matches("[A-Za-z0-9:_\\-.]{10,4096}")) {
            throw GpswoxException.validation("token", "The token format is invalid.");
        }
        User before = user(request);
        User after = getObject(User.class, request.getUserId());
        Set<String> tokens = new LinkedHashSet<>();
        String current = after.getString("notificationTokens");
        if (current != null && !current.isEmpty()) {
            tokens.addAll(Arrays.asList(current.split("[, ]+")));
        }
        tokens.add(token);
        after.getAttributes().put("notificationTokens", String.join(",", tokens));
        updateUser(request, before, after, false);
        return ok();
    }

    public static Map<String, Object> client(User user) {
        Map<String, Object> result = map("id", user.getId());
        for (String field : CLIENT_FIELDS) {
            result.put(field, user.getString("client." + field, ""));
        }
        return result;
    }

    /**
     * Stores client details (first name, address and so on) as user attributes.
     */
    public static void applyClient(User user, GpswoxParams params) {
        for (String field : CLIENT_FIELDS) {
            if (params.contains(field)) {
                String value = params.getString(field);
                if (value == null || value.isEmpty()) {
                    user.getAttributes().remove("client." + field);
                } else {
                    user.getAttributes().put("client." + field, value);
                }
            }
        }
    }

    private Object getClient(GpswoxRequest request) throws StorageException {
        return map("data", client(user(request)));
    }

    private Object setClient(GpswoxRequest request) throws Exception {
        User before = user(request);
        User after = getObject(User.class, request.getUserId());
        applyClient(after, request.getParams());
        updateUser(request, before, after, false);
        return map("data", client(after));
    }

}
