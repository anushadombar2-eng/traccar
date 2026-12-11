/*
 * Copyright 2022 - 2026 Anton Tananaev (anton@traccar.org)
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
package org.traccar.api.security;

import com.google.inject.servlet.RequestScoped;
import org.traccar.config.Keys;
import org.traccar.model.BaseModel;
import org.traccar.model.Calendar;
import org.traccar.model.Command;
import org.traccar.model.Device;
import org.traccar.model.ExtendedModel;
import org.traccar.model.Geofence;
import org.traccar.model.Group;
import org.traccar.model.GroupedModel;
import org.traccar.model.LinkedDevice;
import org.traccar.model.ManagedUser;
import org.traccar.model.Notification;
import org.traccar.model.Permission;
import org.traccar.model.Schedulable;
import org.traccar.model.Server;
import org.traccar.model.User;
import org.traccar.model.UserRestrictions;
import org.traccar.storage.Storage;
import org.traccar.storage.StorageException;
import org.traccar.storage.query.Columns;
import org.traccar.storage.query.Condition;
import org.traccar.storage.query.Request;

import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

@RequestScoped
public class PermissionsService {

    private static final List<String> FORWARDING_ATTRIBUTES = List.of(
            Keys.DEVICE_FORWARD_SERVERS.getKey(), Keys.DEVICE_FORWARD_PROTOCOL.getKey());

    private final Storage storage;

    private Server server;
    private User user;

    @Inject
    public PermissionsService(Storage storage) {
        this.storage = storage;
    }

    public Server getServer() throws StorageException {
        if (server == null) {
            server = storage.getObject(
                    Server.class, new Request(new Columns.All()));
        }
        return server;
    }

    public User getUser(long userId) throws StorageException {
        if (user == null && userId > 0) {
            if (userId == ServiceAccountUser.ID) {
                user = new ServiceAccountUser();
            } else {
                user = storage.getObject(
                        User.class, new Request(new Columns.All(), new Condition.Equals("id", userId)));
            }
        }
        return user;
    }

    public boolean notAdmin(long userId) throws StorageException {
        return !getUser(userId).getAdministrator();
    }

    public void checkAdmin(long userId) throws StorageException, SecurityException {
        if (!getUser(userId).getAdministrator()) {
            throw new SecurityException("Administrator access required");
        }
    }

    public void checkManager(long userId) throws StorageException, SecurityException {
        if (!getUser(userId).getAdministrator() && getUser(userId).getUserLimit() == 0) {
            throw new SecurityException("Manager access required");
        }
    }

    public interface CheckRestrictionCallback {
        boolean denied(UserRestrictions userRestrictions);
    }

    public void checkRestriction(
            long userId, CheckRestrictionCallback callback) throws StorageException, SecurityException {
        if (!getUser(userId).getAdministrator()
                && (callback.denied(getServer()) || callback.denied(getUser(userId)))) {
            throw new SecurityException("Operation restricted");
        }
    }

    private void checkWriteRules(
            long userId, Class<?> clazz, boolean addition, boolean skipReadonly)
            throws StorageException, SecurityException {
        if (!getUser(userId).getAdministrator()) {
            boolean denied = false;
            if (!skipReadonly && (getServer().getReadonly() || getUser(userId).getReadonly())) {
                denied = true;
            } else if (clazz.equals(Device.class)) {
                denied = getServer().getDeviceReadonly() || getUser(userId).getDeviceReadonly()
                        || addition && getUser(userId).getDeviceLimit() == 0;
                if (!denied && addition && getUser(userId).getDeviceLimit() > 0) {
                    int deviceCount = storage.getObjects(Device.class, new Request(
                            new Columns.Include("id"),
                            new Condition.Permission(User.class, userId, Device.class))).size();
                    denied = deviceCount >= getUser(userId).getDeviceLimit();
                }
            } else if (clazz.equals(Command.class)) {
                denied = getServer().getLimitCommands() || getUser(userId).getLimitCommands();
            }
            if (denied) {
                throw new SecurityException("Write access denied");
            }
        }
    }

    /**
     * Checks one action of the per-feature permission matrix of the user.
     */
    public void checkFeature(long userId, String feature, char action) throws StorageException, SecurityException {
        if (!FeaturePermissions.allowed(getUser(userId), feature, action)) {
            throw new SecurityException("Permission denied: " + feature);
        }
    }

    public boolean allowsFeature(long userId, String feature, char action) throws StorageException {
        return FeaturePermissions.allowed(getUser(userId), feature, action);
    }

    public void checkEdit(
            long userId, Class<?> clazz, boolean addition, boolean skipReadonly)
            throws StorageException, SecurityException {
        checkWriteRules(userId, clazz, addition, skipReadonly);
        checkFeature(userId, FeaturePermissions.feature(clazz), FeaturePermissions.EDIT);
    }

    /**
     * Same rules as an edit, but the matrix needs the remove permission instead of the edit permission.
     */
    public void checkRemove(long userId, Class<?> clazz) throws StorageException, SecurityException {
        checkWriteRules(userId, clazz, false, false);
        checkFeature(userId, FeaturePermissions.feature(clazz), FeaturePermissions.REMOVE);
    }

    /**
     * Remove check for one object, so that routes and SMS templates use their own permission rows.
     */
    public void checkRemove(long userId, Class<? extends BaseModel> clazz, long id)
            throws StorageException, SecurityException {
        checkWriteRules(userId, clazz, false, false);
        String feature = FeaturePermissions.feature(clazz);
        if (FeaturePermissions.restricted(getUser(userId))
                && (clazz.equals(Geofence.class) || clazz.equals(Command.class))) {
            BaseModel object = storage.getObject(clazz, new Request(
                    new Columns.All(), new Condition.Equals("id", id)));
            if (object != null) {
                feature = FeaturePermissions.feature(object);
            }
        }
        checkFeature(userId, feature, FeaturePermissions.REMOVE);
    }

    /**
     * Throws when the matrix hides the class. Geofences and commands pass when either of their rows is visible, the
     * list is filtered with {@link #viewFilter}.
     */
    public void checkView(long userId, Class<?> clazz) throws StorageException, SecurityException {
        if (!allowsView(userId, clazz)) {
            throw new SecurityException("Permission denied: " + FeaturePermissions.feature(clazz));
        }
    }

    public boolean allowsView(long userId, Class<?> clazz) throws StorageException {
        User user = getUser(userId);
        if (clazz.equals(Geofence.class)) {
            return FeaturePermissions.allowed(user, FeaturePermissions.GEOFENCES, FeaturePermissions.VIEW)
                    || FeaturePermissions.allowed(user, FeaturePermissions.ROUTES, FeaturePermissions.VIEW);
        } else if (clazz.equals(Command.class)) {
            return FeaturePermissions.allowed(user, FeaturePermissions.GPRS_TEMPLATES, FeaturePermissions.VIEW)
                    || FeaturePermissions.allowed(user, FeaturePermissions.SMS_TEMPLATES, FeaturePermissions.VIEW);
        }
        return FeaturePermissions.allowed(user, FeaturePermissions.feature(clazz), FeaturePermissions.VIEW);
    }

    /**
     * Objects of a visible class that the matrix still hides, for example routes when only geofences are visible.
     */
    public Predicate<Object> viewFilter(long userId) throws StorageException {
        User user = getUser(userId);
        if (!FeaturePermissions.restricted(user)) {
            return object -> true;
        }
        Map<String, String> matrix = FeaturePermissions.parse(user.getString(FeaturePermissions.ATTRIBUTE));
        return object -> {
            String flags = matrix.get(FeaturePermissions.feature(object));
            return flags == null || flags.indexOf(FeaturePermissions.VIEW) >= 0;
        };
    }

    public void checkEdit(
            long userId, BaseModel object, boolean addition, boolean skipReadonly)
            throws StorageException, SecurityException {
        if (!getUser(userId).getAdministrator()) {
            checkWriteRules(userId, object.getClass(), addition, skipReadonly);
            checkFeature(userId, FeaturePermissions.feature(object), FeaturePermissions.EDIT);
            if (object instanceof Device after && !addition && FeaturePermissions.restricted(getUser(userId))) {
                Device before = storage.getObject(Device.class, new Request(
                        new Columns.All(), new Condition.Equals("id", after.getId())));
                String field = FeaturePermissions.deniedDeviceField(getUser(userId), before, after);
                if (field != null) {
                    throw new SecurityException("Permission denied: device " + field);
                }
            }
            if (object instanceof GroupedModel after) {
                if (after.getGroupId() > 0) {
                    GroupedModel before = null;
                    if (!addition) {
                        before = storage.getObject(after.getClass(), new Request(
                                new Columns.Include("groupId"), new Condition.Equals("id", after.getId())));
                    }
                    if (before == null || before.getGroupId() != after.getGroupId()) {
                        checkPermission(Group.class, userId, after.getGroupId());
                    }
                }
            }
            if (object instanceof Schedulable after) {
                if (after.getCalendarId() > 0) {
                    Schedulable before = null;
                    if (!addition) {
                        before = storage.getObject(after.getClass(), new Request(
                                new Columns.Include("calendarId"), new Condition.Equals("id", object.getId())));
                    }
                    if (before == null || before.getCalendarId() != after.getCalendarId()) {
                        checkPermission(Calendar.class, userId, after.getCalendarId());
                    }
                }
            }
            if (object instanceof Notification after) {
                if (after.getCommandId() > 0) {
                    Notification before = null;
                    if (!addition) {
                        before = storage.getObject(after.getClass(), new Request(
                                new Columns.Include("commandId"), new Condition.Equals("id", object.getId())));
                    }
                    if (before == null || before.getCommandId() != after.getCommandId()) {
                        checkPermission(Command.class, userId, after.getCommandId());
                    }
                }
            }
            if (object instanceof Device || object instanceof Group) {
                checkForwardingAttributes((ExtendedModel) object, addition);
            }
        }
    }

    private void checkForwardingAttributes(
            ExtendedModel after, boolean addition) throws StorageException, SecurityException {
        Map<String, Object> afterAttributes = after.getAttributes() != null ? after.getAttributes() : Map.of();
        Map<String, Object> beforeAttributes = Map.of();
        if (!addition) {
            ExtendedModel before = storage.getObject(after.getClass(), new Request(
                    new Columns.Include("attributes"), new Condition.Equals("id", after.getId())));
            if (before != null && before.getAttributes() != null) {
                beforeAttributes = before.getAttributes();
            }
        }
        for (String key : FORWARDING_ATTRIBUTES) {
            if (!Objects.equals(beforeAttributes.get(key), afterAttributes.get(key))) {
                throw new SecurityException("Only administrators can change data forwarding");
            }
        }
    }

    public void checkUser(long userId, long managedUserId) throws StorageException, SecurityException {
        if (userId != managedUserId && !getUser(userId).getAdministrator()) {
            if (!getUser(userId).getManager()
                    || storage.getPermissions(List.of(new Permission(
                            User.class, userId, ManagedUser.class, managedUserId))).isEmpty()) {
                throw new SecurityException("User access denied");
            }
        }
    }

    public void checkUserUpdate(long userId, User before, User after) throws StorageException, SecurityException {
        if (before.getAdministrator() != after.getAdministrator()
                || before.getTemporary() != after.getTemporary()
                || before.getDeviceLimit() != after.getDeviceLimit()
                || before.getUserLimit() != after.getUserLimit()
                || !Objects.equals(before.getLogin(), after.getLogin())) {
            checkAdmin(userId);
        }
        User user = userId > 0 ? getUser(userId) : null;
        if (!after.getTemporary() && after.getEmail().contains(":")) {
            throw new IllegalArgumentException();
        }
        if (user != null && user.getExpirationTime() != null
                && (before.getId() == 0 || !Objects.equals(before.getExpirationTime(), after.getExpirationTime()))
                && (after.getExpirationTime() == null
                || user.getExpirationTime().compareTo(after.getExpirationTime()) < 0)) {
            checkAdmin(userId);
        }
        boolean protectedAttributesChanged = FeaturePermissions.PROTECTED_ATTRIBUTES.stream().anyMatch(
                key -> !Objects.equals(attributeText(before, key), attributeText(after, key)));
        if (before.getReadonly() != after.getReadonly()
                || before.getDeviceReadonly() != after.getDeviceReadonly()
                || before.getDisabled() != after.getDisabled()
                || before.getLimitCommands() != after.getLimitCommands()
                || before.getDisableReports() != after.getDisableReports()
                || before.getFixedEmail() != after.getFixedEmail()
                || protectedAttributesChanged) {
            if (userId == after.getId()) {
                checkAdmin(userId);
            } else if (after.getId() > 0) {
                checkUser(userId, after.getId());
            } else {
                checkManager(userId);
            }
        }
        if (user != null && !user.getAdministrator() && (after.getId() == 0 || !Objects.equals(
                attributeText(before, FeaturePermissions.ATTRIBUTE),
                attributeText(after, FeaturePermissions.ATTRIBUTE)))) {
            checkGrantedFeatures(user, after);
        }
        if (before.getFixedEmail() && !before.getEmail().equals(after.getEmail())) {
            checkAdmin(userId);
        }
    }

    private static String attributeText(User user, String key) {
        Object value = user.getAttributes().get(key);
        return value != null && !String.valueOf(value).isEmpty() ? String.valueOf(value) : null;
    }

    /**
     * A manager can only pass on the actions of the permission matrix that the manager has.
     */
    private static void checkGrantedFeatures(User manager, User after) {
        Map<String, String> own = FeaturePermissions.parse(attributeText(manager, FeaturePermissions.ATTRIBUTE));
        Map<String, String> granted = FeaturePermissions.parse(attributeText(after, FeaturePermissions.ATTRIBUTE));
        for (Map.Entry<String, String> entry : own.entrySet()) {
            String flags = granted.get(entry.getKey());
            if (flags == null) {
                throw new SecurityException("Permission can not be granted: " + entry.getKey());
            }
            for (char action : flags.toCharArray()) {
                if (entry.getValue().indexOf(action) < 0) {
                    throw new SecurityException("Permission can not be granted: " + entry.getKey());
                }
            }
        }
    }

    public <T extends BaseModel> void checkPermission(
            Class<T> clazz, long userId, long objectId) throws StorageException, SecurityException {
        Class<? extends BaseModel> queryClass = clazz.equals(LinkedDevice.class) ? Device.class : clazz;
        if (!getUser(userId).getAdministrator() && !(queryClass.equals(User.class) && userId == objectId)) {
            var object = storage.getObject(queryClass, new Request(
                    new Columns.Include("id"),
                    new Condition.And(
                            new Condition.Equals("id", objectId),
                            new Condition.Permission(
                                    User.class, userId,
                                    queryClass.equals(User.class) ? ManagedUser.class : queryClass))));
            if (object == null) {
                throw new SecurityException(queryClass.getSimpleName() + " access denied");
            }
        }
    }

}
