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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.inject.Provider;
import org.traccar.api.security.PermissionsService;
import org.traccar.api.security.ServiceAccountUser;
import org.traccar.broadcast.BroadcastService;
import org.traccar.config.Config;
import org.traccar.helper.LogAction;
import org.traccar.model.BaseModel;
import org.traccar.model.Device;
import org.traccar.model.ObjectOperation;
import org.traccar.model.Permission;
import org.traccar.model.Position;
import org.traccar.model.User;
import org.traccar.model.UserRestrictions;
import org.traccar.session.cache.CacheManager;
import org.traccar.storage.Storage;
import org.traccar.storage.StorageException;
import org.traccar.storage.query.Columns;
import org.traccar.storage.query.Condition;
import org.traccar.storage.query.Order;
import org.traccar.storage.query.Request;

import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Group of GPSWOX API endpoints. Writes go through the same permission checks, cache invalidation and audit
 * logging as the Traccar API resources.
 */
public abstract class GpswoxModule {

    @Inject
    protected Storage storage;

    @Inject
    private Provider<PermissionsService> permissionsServiceProvider;

    @Inject
    protected CacheManager cacheManager;

    @Inject
    protected BroadcastService broadcastService;

    @Inject
    protected LogAction actionLogger;

    @Inject
    protected Config config;

    @Inject
    protected ObjectMapper objectMapper;

    public abstract void register(GpswoxRouter router);

    /**
     * Permission checks are request scoped, so modules (singletons) look the service up for each call.
     */
    protected PermissionsService permissionsService() {
        return permissionsServiceProvider.get();
    }

    protected static Map<String, Object> map(Object... values) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i + 1 < values.length; i += 2) {
            result.put((String) values[i], values[i + 1]);
        }
        return result;
    }

    protected static Map<String, Object> ok(Object... values) {
        Map<String, Object> result = map("status", 1);
        result.putAll(map(values));
        return result;
    }

    protected static Map<String, Object> option(Object id, String title) {
        return map("id", id, "value", title, "title", title);
    }

    protected static String text(String value) {
        return value != null ? value : "";
    }

    protected static List<Long> parseIds(String value) {
        List<Long> result = new ArrayList<>();
        if (value != null) {
            for (String item : value.split("[,;\\s]+")) {
                if (item.matches("\\d+")) {
                    result.add(Long.parseLong(item));
                }
            }
        }
        return result;
    }

    protected static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    protected User user(GpswoxRequest request) throws StorageException {
        return permissionsService().getUser(request.getUserId());
    }

    protected GpswoxFormat format(GpswoxRequest request) throws StorageException {
        return new GpswoxFormat(permissionsService().getServer(), user(request));
    }

    protected boolean isAdmin(GpswoxRequest request) throws StorageException {
        return user(request).getAdministrator();
    }

    protected <T extends BaseModel> T getObject(Class<T> clazz, long id) throws StorageException {
        return storage.getObject(clazz, new Request(new Columns.All(), new Condition.Equals("id", id)));
    }

    /**
     * Object the user has access to, or a 404 / 403 error.
     */
    protected <T extends BaseModel> T requireObject(
            GpswoxRequest request, Class<T> clazz, Long id, String field) throws StorageException {
        if (id == null || id <= 0) {
            throw GpswoxException.required(field);
        }
        T object = getObject(clazz, id);
        if (object == null) {
            throw GpswoxException.notFound(clazz.getSimpleName() + " not found");
        }
        permissionsService().checkPermission(clazz, request.getUserId(), id);
        return object;
    }

    protected <T extends BaseModel> List<T> userObjects(long userId, Class<T> clazz) throws StorageException {
        if (!permissionsService().allowsView(userId, clazz)) {
            return new ArrayList<>();
        }
        Predicate<Object> visible = permissionsService().viewFilter(userId);
        return storage.getObjects(clazz, new Request(
                new Columns.All(), new Condition.Permission(User.class, userId, clazz), new Order("id")))
                .stream().filter(visible).collect(Collectors.toCollection(ArrayList::new));
    }

    /**
     * Handler that first checks one action of the permission matrix of the user.
     */
    protected GpswoxRouter.Handler requires(String feature, char action, GpswoxRouter.Handler handler) {
        return request -> {
            permissionsService().checkFeature(request.getUserId(), feature, action);
            return handler.handle(request);
        };
    }

    protected List<Device> devices(GpswoxRequest request) throws StorageException {
        return storage.getObjects(Device.class, new Request(
                new Columns.All(), new Condition.Permission(User.class, request.getUserId(), Device.class),
                new Order("name")));
    }

    protected Map<Long, Position> latestPositions(long userId) throws StorageException {
        Map<Long, Position> result = new HashMap<>();
        for (Position position : storage.getObjects(Position.class, new Request(
                new Columns.All(),
                new Condition.LatestPositions(new Condition.Permission(User.class, userId, Device.class))))) {
            result.put(position.getDeviceId(), position);
        }
        return result;
    }

    protected Position latestPosition(Device device) throws StorageException {
        if (device.getPositionId() == 0) {
            return null;
        }
        return storage.getObject(Position.class, new Request(
                new Columns.All(), new Condition.And(
                        new Condition.Equals("deviceId", device.getId()),
                        new Condition.Equals("id", device.getPositionId()))));
    }

    protected <T extends BaseModel> T create(GpswoxRequest request, T entity) throws Exception {
        long userId = request.getUserId();
        permissionsService().checkEdit(userId, entity, true, false);
        entity.setId(storage.addObject(entity, new Request(new Columns.Exclude("id"))));
        if (entity instanceof Device) {
            cacheManager.invalidateObject(true, Device.class, entity.getId(), ObjectOperation.ADD);
        }
        actionLogger.create(request.getServletRequest(), userId, entity);
        if (userId != ServiceAccountUser.ID) {
            storage.addPermission(new Permission(User.class, userId, entity.getClass(), entity.getId()));
            broadcastService.invalidatePermission(true, User.class, userId, entity.getClass(), entity.getId(), true);
            actionLogger.link(
                    request.getServletRequest(), userId, User.class, userId, entity.getClass(), entity.getId());
        }
        return entity;
    }

    protected <T extends BaseModel> T update(GpswoxRequest request, T entity) throws Exception {
        long userId = request.getUserId();
        permissionsService().checkPermission(entity.getClass(), userId, entity.getId());
        permissionsService().checkEdit(userId, entity, false, false);
        storage.updateObject(entity, new Request(
                new Columns.Exclude("id"), new Condition.Equals("id", entity.getId())));
        cacheManager.invalidateObject(true, entity.getClass(), entity.getId(), ObjectOperation.UPDATE);
        actionLogger.edit(request.getServletRequest(), userId, entity);
        return entity;
    }

    protected void updateUser(GpswoxRequest request, User before, User after, boolean password) throws Exception {
        long userId = request.getUserId();
        permissionsService().checkUser(userId, after.getId());
        permissionsService().checkUserUpdate(userId, before, after);
        boolean skipReadonly = permissionsService().getUser(userId)
                .compare(after, "notificationTokens", "termsAccepted");
        permissionsService().checkEdit(userId, after, false, skipReadonly);
        storage.updateObject(after, new Request(new Columns.Exclude("id"), new Condition.Equals("id", after.getId())));
        if (password && after.getHashedPassword() != null) {
            storage.updateObject(after, new Request(
                    new Columns.Include("hashedPassword", "salt"), new Condition.Equals("id", after.getId())));
        }
        cacheManager.invalidateObject(true, User.class, after.getId(), ObjectOperation.UPDATE);
        actionLogger.edit(request.getServletRequest(), userId, after);
    }

    protected void remove(GpswoxRequest request, Class<? extends BaseModel> clazz, long id) throws Exception {
        long userId = request.getUserId();
        permissionsService().checkPermission(clazz, userId, id);
        permissionsService().checkRemove(userId, clazz, id);
        storage.removeObject(clazz, new Request(new Condition.Equals("id", id)));
        cacheManager.invalidateObject(true, clazz, id, ObjectOperation.DELETE);
        actionLogger.remove(request.getServletRequest(), userId, clazz, id);
    }

    protected void link(
            GpswoxRequest request, Class<? extends BaseModel> owner, long ownerId,
            Class<? extends BaseModel> property, long propertyId) throws Exception {
        long userId = request.getUserId();
        permissionsService().checkRestriction(userId, UserRestrictions::getReadonly);
        if (permissionsService().notAdmin(userId)) {
            permissionsService().checkPermission(owner, userId, ownerId);
            permissionsService().checkPermission(property, userId, propertyId);
        }
        Permission permission = new Permission(owner, ownerId, property, propertyId);
        if (!storage.getPermissions(List.of(permission)).isEmpty()) {
            return;
        }
        storage.addPermission(permission);
        broadcastService.invalidatePermission(true, owner, ownerId, property, propertyId, true);
        actionLogger.link(request.getServletRequest(), userId, owner, ownerId, property, propertyId);
    }

    protected void unlink(
            GpswoxRequest request, Class<? extends BaseModel> owner, long ownerId,
            Class<? extends BaseModel> property, long propertyId) throws Exception {
        long userId = request.getUserId();
        permissionsService().checkRestriction(userId, UserRestrictions::getReadonly);
        if (permissionsService().notAdmin(userId)) {
            permissionsService().checkPermission(owner, userId, ownerId);
            permissionsService().checkPermission(property, userId, propertyId);
        }
        storage.removePermission(new Permission(owner, ownerId, property, propertyId));
        broadcastService.invalidatePermission(true, owner, ownerId, property, propertyId, false);
        actionLogger.unlink(request.getServletRequest(), userId, owner, ownerId, property, propertyId);
    }

    /**
     * Ids of the objects linked to the owner, for example the geofences of a device.
     */
    protected List<Long> linkedIds(
            Class<? extends BaseModel> owner, long ownerId, Class<? extends BaseModel> property)
            throws StorageException {
        List<Long> result = new ArrayList<>();
        for (Permission permission : storage.getPermissions(List.of(new Permission(owner, ownerId, property, 0)))) {
            result.add(permission.getPropertyId());
        }
        return result;
    }

    /**
     * Ids of the owners linked to the object, for example the devices of an alert.
     */
    protected List<Long> ownerIds(
            Class<? extends BaseModel> owner, Class<? extends BaseModel> property, long propertyId)
            throws StorageException {
        List<Long> result = new ArrayList<>();
        for (Permission permission : storage.getPermissions(List.of(new Permission(owner, 0, property, propertyId)))) {
            result.add(permission.getOwnerId());
        }
        return result;
    }

    /**
     * Links exactly the given owners to the object, adding and removing links as needed.
     */
    protected void syncOwners(
            GpswoxRequest request, Class<? extends BaseModel> owner, Collection<Long> wanted,
            Class<? extends BaseModel> property, long propertyId) throws Exception {
        Set<Long> current = new HashSet<>(ownerIds(owner, property, propertyId));
        for (long id : wanted) {
            if (!current.contains(id)) {
                link(request, owner, id, property, propertyId);
            }
        }
        for (long id : current) {
            if (!wanted.contains(id)) {
                unlink(request, owner, id, property, propertyId);
            }
        }
    }

    /**
     * Pagination block of list endpoints.
     */
    protected static Map<String, Object> pagination(int total, int perPage, int page, String url) {
        int lastPage = Math.max(1, (total + perPage - 1) / perPage);
        return map(
                "total", total,
                "per_page", perPage,
                "current_page", page,
                "last_page", lastPage,
                "next_page_url", page < lastPage ? url + "?page=" + (page + 1) : null,
                "prev_page_url", page > 1 ? url + "?page=" + (page - 1) : null);
    }

    protected static <T> List<T> page(List<T> items, int perPage, int page) {
        int from = Math.min(items.size(), Math.max(0, (page - 1) * perPage));
        int to = Math.min(items.size(), from + perPage);
        return new ArrayList<>(items.subList(from, to));
    }

    /**
     * Laravel style paginated list: data plus total, per_page, current_page and page urls.
     */
    protected static Map<String, Object> paginated(List<?> items, GpswoxParams params, int defaultLimit, String url) {
        int perPage = Math.max(1, Math.min(1000, params.getInteger("limit", defaultLimit)));
        int page = Math.max(1, params.getInteger("page", 1));
        int lastPage = Math.max(1, (items.size() + perPage - 1) / perPage);
        List<?> data = page(items, perPage, page);
        int from = (page - 1) * perPage + 1;
        return map(
                "total", items.size(),
                "per_page", perPage,
                "current_page", page,
                "last_page", lastPage,
                "first_page_url", url + "?page=1",
                "last_page_url", url + "?page=" + lastPage,
                "next_page_url", page < lastPage ? url + "?page=" + (page + 1) : null,
                "prev_page_url", page > 1 ? url + "?page=" + (page - 1) : null,
                "path", url,
                "from", data.isEmpty() ? null : from,
                "to", data.isEmpty() ? null : from + data.size() - 1,
                "data", data,
                "url", url);
    }

}
