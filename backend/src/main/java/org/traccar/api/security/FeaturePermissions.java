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
package org.traccar.api.security;

import org.traccar.model.ApiRecord;
import org.traccar.model.ChatMessage;
import org.traccar.model.Command;
import org.traccar.model.Device;
import org.traccar.model.Driver;
import org.traccar.model.Event;
import org.traccar.model.Expense;
import org.traccar.model.Geofence;
import org.traccar.model.Maintenance;
import org.traccar.model.Notification;
import org.traccar.model.Point;
import org.traccar.model.Report;
import org.traccar.model.Task;
import org.traccar.model.User;

import java.time.DayOfWeek;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Per-feature permissions of a user, set by an administrator or manager in the client dialog.
 * <p>
 * The {@code permissions} user attribute holds comma separated entries {@code feature:flags}, where the flags are
 * {@code v} (view), {@code e} (edit) and {@code r} (remove). A feature without an entry keeps all its actions, so
 * users without the attribute are not restricted. Device fields use the {@code device.} prefix, for example
 * {@code device.imei:v} lets the user see but not change the IMEI.
 */
public final class FeaturePermissions {

    public static final String ATTRIBUTE = "permissions";
    public static final String ATTRIBUTE_LOGIN_PERIODS = "loginPeriods";
    public static final String ATTRIBUTE_ROLE = "role";

    /**
     * Attributes that only administrators and managers of the user may change.
     */
    public static final List<String> PROTECTED_ATTRIBUTES = List.of(ATTRIBUTE, ATTRIBUTE_LOGIN_PERIODS, ATTRIBUTE_ROLE);

    public static final char VIEW = 'v';
    public static final char EDIT = 'e';
    public static final char REMOVE = 'r';

    public static final String DEVICES = "devices";
    public static final String ALERTS = "alerts";
    public static final String EVENTS = "events";
    public static final String GEOFENCES = "geofences";
    public static final String ROUTES = "routes";
    public static final String POI = "poi";
    public static final String REPORTS = "reports";
    public static final String DRIVERS = "drivers";
    public static final String CUSTOM_EVENTS = "custom_events";
    public static final String GPRS_TEMPLATES = "user_gprs_templates";
    public static final String SMS_TEMPLATES = "user_sms_templates";
    public static final String SEND_COMMAND = "send_command";
    public static final String HISTORY = "history";
    public static final String MAINTENANCE = "maintenance";
    public static final String CAMERA = "camera";
    public static final String TASKS = "tasks";
    public static final String TASK_SETS = "task_sets";
    public static final String CHAT = "chat";
    public static final String SHARING = "sharing";
    public static final String DEVICE_EXPENSES = "device_expenses";

    public static final String DEVICE_FIELD_PREFIX = "device.";

    private FeaturePermissions() {
    }

    public static Map<String, String> parse(String value) {
        Map<String, String> result = new HashMap<>();
        if (value != null) {
            for (String entry : value.split(",")) {
                int index = entry.indexOf(':');
                if (index > 0) {
                    result.put(entry.substring(0, index).trim(), entry.substring(index + 1).trim());
                }
            }
        }
        return result;
    }

    private static String flags(User user, String feature) {
        String value = user.getString(ATTRIBUTE);
        if (value == null || value.isEmpty()) {
            return null;
        }
        return parse(value).get(feature);
    }

    /**
     * Whether the matrix allows the action. Administrators and features without an entry are always allowed.
     */
    public static boolean allowed(User user, String feature, char action) {
        if (user == null || feature == null || user.getAdministrator()) {
            return true;
        }
        String flags = flags(user, feature);
        return flags == null || flags.indexOf(action) >= 0;
    }

    public static boolean restricted(User user) {
        if (user == null || user.getAdministrator()) {
            return false;
        }
        String value = user.getString(ATTRIBUTE);
        return value != null && !value.isEmpty();
    }

    /**
     * Feature that controls a class of objects, or null when the class has no permission row.
     */
    public static String feature(Class<?> clazz) {
        if (clazz.equals(Device.class)) {
            return DEVICES;
        } else if (clazz.equals(Notification.class)) {
            return ALERTS;
        } else if (clazz.equals(Geofence.class)) {
            return GEOFENCES;
        } else if (clazz.equals(Point.class)) {
            return POI;
        } else if (clazz.equals(Report.class)) {
            return REPORTS;
        } else if (clazz.equals(Driver.class)) {
            return DRIVERS;
        } else if (clazz.equals(Command.class)) {
            return GPRS_TEMPLATES;
        } else if (clazz.equals(Maintenance.class)) {
            return MAINTENANCE;
        } else if (clazz.equals(Task.class)) {
            return TASKS;
        } else if (clazz.equals(ChatMessage.class)) {
            return CHAT;
        } else if (clazz.equals(Expense.class)) {
            return DEVICE_EXPENSES;
        } else if (clazz.equals(Event.class)) {
            return EVENTS;
        }
        return null;
    }

    /**
     * Feature of one object: routes are line geofences, SMS templates are commands sent over the text channel and
     * records of the GPSWOX API depend on their type.
     */
    public static String feature(Object object) {
        if (object instanceof Geofence geofence) {
            return isRoute(geofence) ? ROUTES : GEOFENCES;
        } else if (object instanceof Command command) {
            return command.getTextChannel() ? SMS_TEMPLATES : GPRS_TEMPLATES;
        } else if (object instanceof ApiRecord record) {
            return recordFeature(record.getType());
        }
        return object != null ? feature(object.getClass()) : null;
    }

    public static String recordFeature(String type) {
        if (ApiRecord.TYPE_CUSTOM_EVENT.equals(type)) {
            return CUSTOM_EVENTS;
        } else if (ApiRecord.TYPE_TASK_SET.equals(type)) {
            return TASK_SETS;
        } else if (ApiRecord.TYPE_REPORT.equals(type)) {
            return REPORTS;
        }
        return null;
    }

    public static boolean isRoute(Geofence geofence) {
        return geofence.getArea() != null && geofence.getArea().trim().startsWith("LINESTRING");
    }

    /**
     * Device fields with their own permission row, as GPSWOX field names.
     */
    public static Map<String, Object> deviceFields(Device device) {
        Map<String, Object> fields = new HashMap<>();
        fields.put("name", device.getName());
        fields.put("imei", device.getUniqueId());
        fields.put("sim_number", device.getPhone());
        fields.put("device_model", device.getModel());
        fields.put("object_owner", device.getContact());
        fields.put("expiration_date", device.getExpirationTime());
        fields.put("plate_number", device.getAttributes().get("plateNumber"));
        fields.put("registration_number", device.getAttributes().get("registrationNumber"));
        fields.put("vin", device.getAttributes().get("vin"));
        fields.put("additional_notes", device.getAttributes().get("notes"));
        fields.put("comment", device.getAttributes().get("comment"));
        fields.put("installation_date", device.getAttributes().get("installationDate"));
        fields.put("sim_activation_date", device.getAttributes().get("simActivationDate"));
        fields.put("sim_expiration_date", device.getAttributes().get("simExpirationDate"));
        fields.put("max_speed", device.getAttributes().get("filter.maxSpeed"));
        fields.put("forward", String.valueOf(device.getAttributes().get("forwardProtocol"))
                + String.valueOf(device.getAttributes().get("forwardServers")));
        return fields;
    }

    private static boolean same(Object first, Object second) {
        if (first instanceof Number a && second instanceof Number b) {
            return a.doubleValue() == b.doubleValue();
        }
        if (first instanceof Date || second instanceof Date) {
            return Objects.equals(first, second);
        }
        String a = first != null ? String.valueOf(first) : "";
        String b = second != null ? String.valueOf(second) : "";
        return a.trim().equals(b.trim());
    }

    /**
     * First device field that the user changed without the edit permission, or null.
     */
    public static String deniedDeviceField(User user, Device before, Device after) {
        if (!restricted(user) || before == null) {
            return null;
        }
        Map<String, Object> old = deviceFields(before);
        Map<String, Object> current = deviceFields(after);
        for (Map.Entry<String, Object> entry : old.entrySet()) {
            if (!allowed(user, DEVICE_FIELD_PREFIX + entry.getKey(), EDIT)
                    && !same(entry.getValue(), current.get(entry.getKey()))) {
                return entry.getKey();
            }
        }
        return null;
    }

    /**
     * Login periods: seven comma separated hex masks, Monday first, bit N allows the hour N.
     */
    public static boolean loginAllowed(User user, ZoneId zone, Date time) {
        if (user == null || user.getAdministrator()) {
            return true;
        }
        String value = user.getString(ATTRIBUTE_LOGIN_PERIODS);
        if (value == null || value.isEmpty()) {
            return true;
        }
        String[] days = value.split(",");
        if (days.length != 7) {
            return true;
        }
        ZonedDateTime moment = time.toInstant().atZone(zone);
        DayOfWeek day = moment.getDayOfWeek();
        try {
            int mask = Integer.parseInt(days[day.getValue() - 1].trim(), 16);
            return (mask & (1 << moment.getHour())) != 0;
        } catch (NumberFormatException e) {
            return true;
        }
    }

}
