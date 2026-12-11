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

import org.traccar.alert.AlertRules;
import org.traccar.model.BaseModel;
import org.traccar.model.Command;
import org.traccar.model.Device;
import org.traccar.model.Driver;
import org.traccar.model.Event;
import org.traccar.model.Geofence;
import org.traccar.model.Notification;
import org.traccar.model.Point;
import org.traccar.model.User;
import org.traccar.notification.NotificatorManager;
import org.traccar.storage.StorageException;
import org.traccar.storage.query.Columns;
import org.traccar.storage.query.Condition;
import org.traccar.storage.query.Order;
import org.traccar.storage.query.Request;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Alerts. They are stored as Traccar notifications with the same attributes as the alert dialog of the web
 * interface, so alerts made in either place show up in both.
 */
@Singleton
public class AlertApi extends GpswoxModule {

    private record Field(String name, String kind, String title, String attribute, Map<String, String> options) {
    }

    private record Type(String key, String title, String dialogType, String notificationType, List<Field> fields) {
    }

    private static final Map<String, String> STATE_OPTIONS = options("0", "All", "1", "On", "2", "Off");
    private static final Map<String, String> FUEL_OPTIONS = options("0", "Fill/Theft", "1", "Fill", "2", "Theft");
    private static final Map<String, String> TASK_STATUSES = options(
            "1", "Pending", "2", "In progress", "3", "Completed", "4", "Failed");
    private static final String[] SCHEDULE_DAYS = {
        "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"};

    private static final List<Type> TYPES = List.of(
            new Type("overspeed", "Overspeed", "overspeed", Event.TYPE_ALERT_OVERSPEED, List.of(
                    field("overspeed", "number", "Overspeed (kph)", "speedLimit"),
                    field("continuous_duration", "number", "Continuous duration (s)", "duration"))),
            new Type("stop_duration", "Stop duration", "stopDuration", Event.TYPE_ALERT_STOP_DURATION, List.of(
                    field("stop_duration", "number", "Stop duration longer than (minutes)", "duration"))),
            new Type("offline_duration", "Offline duration", "offlineDuration", Event.TYPE_ALERT_OFFLINE_DURATION,
                    List.of(field("offline_duration", "number", "Offline duration longer than (minutes)",
                            "duration"))),
            new Type("move_duration", "Move duration", "moveDuration", Event.TYPE_ALERT_MOVE_DURATION, List.of(
                    field("move_duration", "number", "Move duration longer than (minutes)", "duration"),
                    field("min_parking_duration", "number", "Minimal parking duration (minutes)", "minParking"))),
            new Type("ignition_duration", "Ignition duration", "ignitionDuration",
                    Event.TYPE_ALERT_IGNITION_DURATION, List.of(
                    field("ignition_duration", "number", "Ignition duration longer than (minutes)", "duration"))),
            new Type("idle_duration", "Idle duration", "idleDuration", Event.TYPE_ALERT_IDLE_DURATION, List.of(
                    field("idle_duration", "number", "Idle duration longer than (minutes)", "duration"),
                    field("min_parking_duration", "number", "Minimal parking duration (minutes)", "minParking"))),
            new Type("ignition", "Ignition ON/OFF", "ignition", AlertRules.TYPE_IGNITION_ON_OFF, List.of(
                    new Field("state", "select", "State", "state", STATE_OPTIONS))),
            new Type("start_of_movement", "Start of movement", "startMoving", Event.TYPE_ALERT_START_MOVING,
                    List.of(field("stop_duration", "number", "Stop duration longer than (minutes)", "duration"))),
            new Type("driver", "Driver change", "driverChange", Event.TYPE_DRIVER_CHANGED, List.of()),
            new Type("driver_unauthorized", "Driver change authorization", "driverAuthorization",
                    AlertRules.TYPE_DRIVER_AUTHORIZATION, List.of(new Field(
                            "authorized", "select", "Authorized", "authorized", options("0", "No", "1", "Yes")))),
            new Type("fuel_change", "Fuel (Fill/Theft)", "fuel", AlertRules.TYPE_FUEL_FILL_THEFT, List.of(
                    new Field("state", "select", "State", "state", FUEL_OPTIONS))),
            new Type("geofence_in", "Geofence In", "geofenceIn", Event.TYPE_GEOFENCE_ENTER, List.of()),
            new Type("geofence_out", "Geofence Out", "geofenceOut", Event.TYPE_GEOFENCE_EXIT, List.of()),
            new Type("geofence_inout", "Geofence In/Out", "geofenceInOut", AlertRules.TYPE_GEOFENCE_IN_OUT,
                    List.of()),
            new Type("custom", "Custom events", "customEvents", Event.TYPE_ALERT_CUSTOM, List.of()),
            new Type("sos", "SOS", "sos", Event.TYPE_ALARM, List.of()),
            new Type("distance", "Distance", "distance", Event.TYPE_ALERT_DISTANCE, List.of(
                    field("distance", "number", "Distance limit (km)", "distanceLimit"),
                    field("period", "number", "Period (days)", "period"))),
            new Type("poi_stop_duration", "POI - Stop duration", "poiStop", Event.TYPE_ALERT_POI_STOP, List.of(
                    field("stop_duration", "number", "Stop duration longer than (minutes)", "duration"),
                    field("distance_tolerance", "number", "Distance tolerance (m)", "tolerance"))),
            new Type("poi_idle_duration", "POI - Idle duration", "poiIdle", Event.TYPE_ALERT_POI_IDLE, List.of(
                    field("idle_duration", "number", "Idle duration longer than (minutes)", "duration"),
                    field("distance_tolerance", "number", "Distance tolerance (m)", "tolerance"))),
            new Type("task_status", "Task status", "taskStatus", Event.TYPE_ALERT_TASK_STATUS, List.of(
                    new Field("statuses", "multiselect", "Statuses", "taskStatuses", TASK_STATUSES))),
            new Type("expired_device", "Device expired", "expiration", Event.TYPE_ALERT_EXPIRATION, List.of()),
            new Type("expiring_device", "Device expiring", "expiration", Event.TYPE_ALERT_EXPIRATION, List.of(
                    field("days", "number", "Days before expiration", "days"))),
            new Type("expired_sim", "SIM expired", "expiration", Event.TYPE_ALERT_EXPIRATION, List.of()),
            new Type("expiring_sim", "SIM expiring", "expiration", Event.TYPE_ALERT_EXPIRATION, List.of(
                    field("days", "number", "Days before expiration", "days"))),
            new Type("online", "Object online", "deviceOnline", Event.TYPE_DEVICE_ONLINE, List.of()),
            new Type("offline", "Object offline", "deviceOffline", Event.TYPE_DEVICE_OFFLINE, List.of()),
            new Type("moving", "Object moving", "deviceMoving", Event.TYPE_DEVICE_MOVING, List.of()),
            new Type("stopped", "Object stopped", "deviceStopped", Event.TYPE_DEVICE_STOPPED, List.of()),
            new Type("service", "Service due", "maintenance", Event.TYPE_MAINTENANCE, List.of()));

    private static final Map<String, String> EXPIRATION_CASES = Map.of(
            "expired_device", "expired", "expiring_device", "expiring",
            "expired_sim", "simExpired", "expiring_sim", "simExpiring");

    @Inject
    private NotificatorManager notificatorManager;

    @Inject
    private CommandApi commandApi;

    @Inject
    private RecordApi recordApi;

    private static Field field(String name, String kind, String title, String attribute) {
        return new Field(name, kind, title, attribute, null);
    }

    private static Map<String, String> options(String... values) {
        Map<String, String> result = new LinkedHashMap<>();
        for (int i = 0; i + 1 < values.length; i += 2) {
            result.put(values[i], values[i + 1]);
        }
        return result;
    }

    @Override
    public void register(GpswoxRouter router) {
        router.add("GET", "get_alerts", this::getAlerts);
        router.add("GET", "add_alert_data", request -> formData(request, null));
        router.add("POST", "add_alert", request -> saveAlert(request, null));
        router.add("GET", "edit_alert_data", this::editAlertData);
        router.add("POST,PUT", "edit_alert", this::editAlert);
        router.add("GET,POST", "change_active_alert", this::changeActive);
        router.add("GET,POST,DELETE", "destroy_alert", this::destroyAlert);
        router.add("GET", "devices/{device_id}/alerts", this::deviceAlerts);
        router.add("POST", "devices/{device_id}/alerts/{alert_id}/time_period", this::timePeriod);
        router.add("GET", "get_alerts_attributes", this::attributes);
        router.add("GET,POST", "get_alerts_commands", this::commands);
        router.add("GET", "get_alerts_summary", this::summary);
        router.add("GET,POST", "get_custom_events_by_device", this::customEventsByDevice);
        router.add("GET", "get_events_by_protocol", this::eventsByProtocol);
        router.add("GET", "get_protocols", this::protocols);
        router.add("GET,POST", "set_alert_devices", this::setDevices);
    }

    private static Type findType(String key) {
        return TYPES.stream().filter(type -> type.key().equals(key)).findFirst().orElse(null);
    }

    /**
     * GPSWOX type of a stored notification, including notifications made in the web interface.
     */
    static Type detectType(Notification notification) {
        String dialogType = notification.getString("alertType");
        String type = notification.getType();
        if ("expiration".equals(dialogType)) {
            String expirationCase = notification.getString("expirationCase", "expired");
            for (Map.Entry<String, String> entry : EXPIRATION_CASES.entrySet()) {
                if (entry.getValue().equals(expirationCase)) {
                    return findType(entry.getKey());
                }
            }
        }
        if (Event.TYPE_ALARM.equals(type)) {
            return findType("sos".equals(notification.getString("alarms")) ? "sos" : "custom");
        }
        if (Event.TYPE_IGNITION_ON.equals(type) || Event.TYPE_IGNITION_OFF.equals(type)) {
            return findType("ignition");
        }
        if (Event.TYPE_DEVICE_FUEL_INCREASE.equals(type) || Event.TYPE_DEVICE_FUEL_DROP.equals(type)) {
            return findType("fuel_change");
        }
        for (Type item : TYPES) {
            if (item.dialogType().equals(dialogType) && !"expiration".equals(dialogType)) {
                return item;
            }
        }
        for (Type item : TYPES) {
            if (item.notificationType().equals(type)) {
                return item;
            }
        }
        return null;
    }

    private static List<Map<String, Object>> fieldsOf(Type type) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Field field : type.fields()) {
            Map<String, Object> item = map("name", field.name(), "type", field.kind(), "title", field.title());
            if (field.options() != null) {
                item.put("options", field.options());
            }
            result.add(item);
        }
        return result;
    }

    private static Object number(Notification notification, String key) {
        if (!notification.hasAttribute(key)) {
            return null;
        }
        double value = AlertRules.getNumber(notification, key);
        return value == Math.rint(value) ? (Object) (long) value : (Object) value;
    }

    private static List<Long> ids(String value) {
        return new ArrayList<>(AlertRules.splitIds(value));
    }

    private Map<String, Object> schedules(Notification notification) {
        Map<String, Object> result = new LinkedHashMap<>();
        String schedule = notification.getString("schedule");
        String[] days = schedule != null ? schedule.split(",") : new String[0];
        for (int day = 0; day < SCHEDULE_DAYS.length; day++) {
            List<String> hours = new ArrayList<>();
            int mask = 0xFFFFFF;
            if (days.length == 7) {
                try {
                    mask = Integer.parseInt(days[day].trim(), 16);
                } catch (NumberFormatException e) {
                    mask = 0xFFFFFF;
                }
            }
            for (int hour = 0; hour < 24; hour++) {
                if ((mask & 1 << hour) != 0) {
                    hours.add(String.format(Locale.ROOT, "%02d:00", hour));
                }
            }
            result.put(SCHEDULE_DAYS[day], hours);
        }
        return result;
    }

    private Map<String, Object> notifications(Notification notification) {
        Set<String> channels = new HashSet<>(List.of(
                notification.getNotificators() != null ? notification.getNotificators().split(",") : new String[0]));
        String popup = notification.getString("popup");
        boolean web = channels.contains("web");
        return map(
                "popup", map("active", web && !"none".equals(popup) ? 1 : 0,
                        "input", popup == null || "none".equals(popup) ? "10" : "sticky".equals(popup) ? "0" : popup),
                "sound", map("active", web && notification.hasAttribute("sound") ? 1 : 0,
                        "input", notification.getString("sound", "hint")),
                "push", map("active", channels.contains("firebase") || channels.contains("traccar") ? 1 : 0),
                "email", map("active", notification.hasAttribute("emails") ? 1 : 0,
                        "input", notification.getString("emails", "")),
                "sms", map("active", channels.contains("sms") ? 1 : 0, "input", ""),
                "webhook", map("active", notification.hasAttribute("webhookUrl") ? 1 : 0,
                        "input", notification.getString("webhookUrl", "")),
                "color", map("active", notification.hasAttribute("color") ? 1 : 0,
                        "input", notification.getString("color", "")));
    }

    private Map<String, Object> commandOf(Notification notification) throws StorageException {
        if (notification.getCommandId() <= 0) {
            return null;
        }
        Command command = getObject(Command.class, notification.getCommandId());
        if (command == null) {
            return null;
        }
        return map("active", 1, "type", command.getType(), "data", command.getString(Command.KEY_DATA),
                "attributes", command.getAttributes());
    }

    private List<Long> driverIds(GpswoxRequest request, Notification notification) throws StorageException {
        Set<String> uniqueIds = AlertRules.splitList(notification.getString("driverIds"));
        List<Long> result = new ArrayList<>();
        if (!uniqueIds.isEmpty()) {
            for (Driver driver : userObjects(request.getUserId(), Driver.class)) {
                if (uniqueIds.contains(driver.getUniqueId())) {
                    result.add(driver.getId());
                }
            }
        }
        return result;
    }

    Map<String, Object> alertItem(GpswoxRequest request, Notification notification) throws StorageException {
        Type type = detectType(notification);
        Map<String, Object> item = map(
                "id", notification.getId(),
                "user_id", request.getUserId(),
                "active", notification.getBoolean("disabled") ? 0 : 1,
                "name", notification.getDescription() != null ? notification.getDescription()
                        : type != null ? type.title() : notification.getType(),
                "type", type != null ? type.key() : notification.getType(),
                "traccar_type", notification.getType());
        if (type != null) {
            for (Field field : type.fields()) {
                if ("state".equals(field.name()) && "ignition".equals(type.key())) {
                    item.put("state", switch (notification.getType()) {
                        case Event.TYPE_IGNITION_ON -> 1;
                        case Event.TYPE_IGNITION_OFF -> 2;
                        default -> 0;
                    });
                } else if ("state".equals(field.name())) {
                    item.put("state", switch (notification.getType()) {
                        case Event.TYPE_DEVICE_FUEL_INCREASE -> 1;
                        case Event.TYPE_DEVICE_FUEL_DROP -> 2;
                        default -> 0;
                    });
                } else if ("authorized".equals(field.name())) {
                    item.put("authorized", "yes".equals(notification.getString("authorized")));
                } else if ("statuses".equals(field.name())) {
                    List<Integer> statuses = new ArrayList<>();
                    for (String status : notification.getString("taskStatuses", "").split(",")) {
                        TASK_STATUSES.forEach((key, value) -> {
                            if (value.equalsIgnoreCase(status.trim())) {
                                statuses.add(Integer.parseInt(key));
                            }
                        });
                    }
                    item.put("statuses", statuses);
                } else {
                    item.put(field.name(), number(notification, field.attribute()));
                }
            }
        }
        boolean zoneIn = notification.getBoolean("zoneIn");
        boolean zoneOut = notification.getBoolean("zoneOut");
        item.put("devices", ownerIds(Device.class, Notification.class, notification.getId()));
        item.put("all_devices", notification.getAlways());
        item.put("drivers", driverIds(request, notification));
        item.put("geofences", ids(notification.getString("geofenceIds")));
        item.put("pois", ids(notification.getString("pointIds")));
        item.put("events_custom", ids(notification.getString("customEventIds")));
        item.put("alarms", notification.getString("alarms"));
        item.put("zone", zoneIn && !zoneOut ? 1 : zoneOut && !zoneIn ? 2 : 0);
        item.put("zones", ids(notification.getString("zoneIds")));
        item.put("schedule", notification.getBoolean("scheduleEnabled"));
        item.put("schedules", schedules(notification));
        item.put("timezone", notification.getString("timezone"));
        item.put("notifications", notifications(notification));
        item.put("command", commandOf(notification));
        item.put("created_at", null);
        item.put("updated_at", null);
        return item;
    }

    private List<Notification> alerts(GpswoxRequest request) throws StorageException {
        return storage.getObjects(Notification.class, new Request(
                new Columns.All(), new Condition.Permission(
                        User.class, request.getUserId(), Notification.class), new Order("id")));
    }

    private Object getAlerts(GpswoxRequest request) throws Exception {
        List<Map<String, Object>> items = new ArrayList<>();
        for (Notification notification : alerts(request)) {
            items.add(alertItem(request, notification));
        }
        return ok("items", map("alerts", items));
    }

    private List<Map<String, Object>> typeList() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Type type : TYPES) {
            result.add(map("type", type.key(), "title", type.title(), "attributes", fieldsOf(type)));
        }
        return result;
    }

    private Object formData(GpswoxRequest request, Notification notification) throws Exception {
        List<Map<String, Object>> devices = new ArrayList<>();
        for (Device device : devices(request)) {
            devices.add(option(device.getId(), device.getName()));
        }
        List<Map<String, Object>> geofences = new ArrayList<>();
        for (Geofence geofence : userObjects(request.getUserId(), Geofence.class)) {
            geofences.add(option(geofence.getId(), geofence.getName()));
        }
        List<Map<String, Object>> drivers = new ArrayList<>();
        for (Driver driver : userObjects(request.getUserId(), Driver.class)) {
            drivers.add(option(driver.getId(), driver.getName()));
        }
        List<Map<String, Object>> pois = new ArrayList<>();
        for (Point point : userObjects(request.getUserId(), Point.class)) {
            pois.add(option(point.getId(), point.getName()));
        }
        Set<String> available = new HashSet<>();
        notificatorManager.getAllNotificatorTypes().forEach(typed -> available.add(typed.type()));
        List<Map<String, Object>> channels = new ArrayList<>();
        channels.add(map("name", "popup", "active", 1, "title", "Popup", "input", "10",
                "description", "Seconds before the popup hides, 0 keeps it open"));
        channels.add(map("name", "sound", "active", 1, "title", "Sound", "input", "hint", "description", null));
        channels.add(map("name", "push", "active",
                available.contains("firebase") || available.contains("traccar") ? 1 : 0, "title", "Push",
                "input", null, "description", null));
        channels.add(map("name", "email", "active", available.contains("mail") ? 1 : 0, "title", "Email",
                "input", "", "description", "Comma separated addresses"));
        channels.add(map("name", "sms", "active", available.contains("sms") ? 1 : 0, "title", "SMS",
                "input", null, "description", "Sent to the phone number of the user"));
        channels.add(map("name", "webhook", "active", 1, "title", "Webhook", "input", "",
                "description", "HTTP POST with the event as JSON"));
        channels.add(map("name", "color", "active", 1, "title", "Color", "input", "", "description", null));
        Map<String, Object> result = map(
                "devices", devices,
                "geofences", geofences,
                "drivers", drivers,
                "pois", pois,
                "custom_events", recordApi.customEventOptions(request),
                "alert_zones", List.of(option(1, "Zone in"), option(2, "Zone out")),
                "commands", commandApi.commandTypes(request, null),
                "types", typeList(),
                "notifications", channels,
                "schedules", List.of(),
                "task_statuses", List.of(option(1, "Pending"), option(2, "In progress"), option(3, "Completed"),
                        option(4, "Failed")));
        if (notification != null) {
            Map<String, Object> withItem = map("item", alertItem(request, notification));
            withItem.putAll(result);
            result = withItem;
        }
        result.put("status", 1);
        return result;
    }

    private Notification requestAlert(GpswoxRequest request) throws StorageException {
        GpswoxParams params = request.getParams();
        Long id = params.getLong("alert_id");
        if (id == null) {
            id = params.getLong("id");
        }
        return requireObject(request, Notification.class, id, "alert_id");
    }

    private Object editAlertData(GpswoxRequest request) throws Exception {
        return formData(request, requestAlert(request));
    }

    private Object editAlert(GpswoxRequest request) throws Exception {
        return saveAlert(request, requestAlert(request));
    }

    private static void putNumber(Map<String, Object> attributes, String key, Double value) {
        if (value != null) {
            attributes.put(key, value == Math.rint(value) ? (Object) value.longValue() : (Object) value);
        }
    }

    private static String joinIds(Collection<Long> ids) {
        List<String> values = new ArrayList<>();
        ids.forEach(id -> values.add(String.valueOf(id)));
        return String.join(",", values);
    }

    private String schedule(GpswoxParams schedules) {
        List<String> masks = new ArrayList<>();
        for (String day : SCHEDULE_DAYS) {
            int mask = 0;
            List<String> slots = schedules.getStrings(day);
            if (slots.isEmpty()) {
                int index = DayOfWeek.valueOf(day.toUpperCase(Locale.ROOT)).getValue();
                slots = schedules.getStrings(String.valueOf(index));
            }
            for (String slot : slots) {
                String[] parts = slot.split(":");
                try {
                    int hour = Integer.parseInt(parts[0].trim());
                    if (hour >= 0 && hour < 24) {
                        mask |= 1 << hour;
                    }
                } catch (NumberFormatException e) {
                    throw GpswoxException.validation("schedules", "Invalid schedule time " + slot);
                }
            }
            masks.add(String.format(Locale.ROOT, "%06x", mask));
        }
        return String.join(",", masks);
    }

    private Object saveAlert(GpswoxRequest request, Notification existing) throws Exception {
        GpswoxParams params = request.getParams();
        Notification notification = existing != null ? existing : new Notification();
        Type type = params.has("type") ? findType(params.getString("type")) : existing != null
                ? detectType(existing) : null;
        if (type == null) {
            throw GpswoxException.validation("type", "The selected type is invalid.");
        }
        String name = params.getString("name");
        if (name != null && !name.isEmpty()) {
            notification.setDescription(name);
        } else if (existing == null) {
            throw GpswoxException.required("name");
        }
        Map<String, Object> attributes = notification.getAttributes();
        if (existing == null || params.has("type")) {
            for (String key : List.of("speedLimit", "duration", "minParking", "state", "authorized", "distanceLimit",
                    "period", "tolerance", "taskStatuses", "expirationCase", "days", "alarms", "geofenceIds",
                    "pointIds", "driverIds", "customEventIds")) {
                attributes.remove(key);
            }
        }
        attributes.put("alertType", type.dialogType());
        String notificationType = type.notificationType();
        for (Field field : type.fields()) {
            if (!params.contains(field.name())) {
                continue;
            }
            switch (field.name()) {
                case "state" -> {
                    long state = params.getLong("state", 0);
                    if ("ignition".equals(type.key())) {
                        notificationType = state == 1 ? Event.TYPE_IGNITION_ON
                                : state == 2 ? Event.TYPE_IGNITION_OFF : AlertRules.TYPE_IGNITION_ON_OFF;
                        attributes.put("state", state == 1 ? "on" : state == 2 ? "off" : "all");
                    } else {
                        notificationType = state == 1 ? Event.TYPE_DEVICE_FUEL_INCREASE
                                : state == 2 ? Event.TYPE_DEVICE_FUEL_DROP : AlertRules.TYPE_FUEL_FILL_THEFT;
                        attributes.put("state", state == 1 ? "fill" : state == 2 ? "theft" : "all");
                    }
                }
                case "authorized" -> attributes.put(
                        "authorized", params.getBoolean("authorized", false) ? "yes" : "no");
                case "statuses" -> {
                    List<String> statuses = new ArrayList<>();
                    for (String status : params.getStrings("statuses")) {
                        statuses.add(TASK_STATUSES.getOrDefault(status, status));
                    }
                    attributes.put("taskStatuses", String.join(",", statuses));
                }
                default -> putNumber(attributes, field.attribute(), params.getDouble(field.name()));
            }
        }
        if (existing != null && !params.has("type") && !params.contains("state")) {
            notificationType = existing.getType();
        }
        if (EXPIRATION_CASES.containsKey(type.key())) {
            attributes.put("expirationCase", EXPIRATION_CASES.get(type.key()));
            if (type.key().startsWith("expiring") && !attributes.containsKey("days")) {
                attributes.put("days", 7);
            }
        }
        if ("sos".equals(type.key())) {
            attributes.put("alarms", "sos");
        }
        if ("custom".equals(type.key())) {
            List<String> alarms = params.getStrings("alarms");
            if (!alarms.isEmpty()) {
                notificationType = Event.TYPE_ALARM;
                attributes.put("alarms", String.join(",", alarms));
                attributes.put("alertType", "customEvents");
            } else if (existing != null && Event.TYPE_ALARM.equals(existing.getType()) && !params.has("type")) {
                attributes.put("alertType", "customEvents");
            } else {
                notificationType = Event.TYPE_ALERT_CUSTOM;
                attributes.put("alertType", "gpswoxCustom");
            }
        }
        if ("overspeed".equals(type.key()) && AlertRules.getNumber(notification, "speedLimit") <= 0) {
            throw GpswoxException.required("overspeed");
        }
        if (params.contains("geofences")) {
            setIds(attributes, "geofenceIds", validIds(request, Geofence.class, params.getIds("geofences")));
        }
        if (params.contains("pois")) {
            setIds(attributes, "pointIds", validIds(request, Point.class, params.getIds("pois")));
        }
        if (params.contains("events_custom")) {
            setIds(attributes, "customEventIds",
                    recordApi.validCustomEventIds(request, params.getIds("events_custom")));
        }
        if (params.contains("drivers")) {
            List<String> uniqueIds = new ArrayList<>();
            for (long id : params.getIds("drivers")) {
                uniqueIds.add(requireObject(request, Driver.class, id, "drivers").getUniqueId());
            }
            if (uniqueIds.isEmpty()) {
                attributes.remove("driverIds");
            } else {
                attributes.put("driverIds", String.join(",", uniqueIds));
            }
        }
        if (params.contains("zone") || params.contains("zones")) {
            long zone = params.getLong("zone", 0);
            List<Long> zones = validIds(request, Geofence.class, params.getIds("zones"));
            attributes.remove("zoneIn");
            attributes.remove("zoneOut");
            attributes.remove("zoneIds");
            if (zone > 0 && !zones.isEmpty()) {
                attributes.put(zone == 1 ? "zoneIn" : "zoneOut", true);
                attributes.put("zoneIds", joinIds(zones));
            }
        }
        if (params.contains("schedule") || params.contains("schedules")) {
            boolean enabled = params.getBoolean("schedule", params.contains("schedules"));
            if (enabled) {
                attributes.put("scheduleEnabled", true);
                attributes.put("schedule", schedule(params.getMap("schedules")));
                attributes.put("timezone", format(request).getZone().getId());
            } else {
                attributes.remove("scheduleEnabled");
                attributes.remove("schedule");
            }
        }
        if (params.contains("active")) {
            if (params.getBoolean("active", true)) {
                attributes.remove("disabled");
            } else {
                attributes.put("disabled", true);
            }
        }
        notification.setType(notificationType);
        applyChannels(request, notification, params);

        if ("custom".equals(type.key()) && !attributes.containsKey("customEventIds")
                && !attributes.containsKey("alarms")) {
            throw GpswoxException.required("events_custom");
        }
        if (params.contains("all_devices")) {
            notification.setAlways(params.getBoolean("all_devices", false));
        }
        if (existing == null) {
            create(request, notification);
        } else {
            update(request, notification);
        }
        if (params.contains("devices")) {
            syncOwners(request, Device.class, validIds(request, Device.class, params.getIds("devices")),
                    Notification.class, notification.getId());
        }
        return ok("id", notification.getId(), "item", alertItem(request, notification));
    }

    private static void setIds(Map<String, Object> attributes, String key, List<Long> ids) {
        if (ids.isEmpty()) {
            attributes.remove(key);
        } else {
            attributes.put(key, joinIds(ids));
        }
    }

    private <T extends BaseModel> List<Long> validIds(
            GpswoxRequest request, Class<T> clazz, List<Long> ids) throws StorageException {
        for (long id : ids) {
            requireObject(request, clazz, id, clazz.getSimpleName().toLowerCase(Locale.ROOT));
        }
        return ids;
    }

    private void applyChannels(GpswoxRequest request, Notification notification, GpswoxParams params)
            throws Exception {
        Map<String, Object> attributes = notification.getAttributes();
        Set<String> available = new HashSet<>();
        notificatorManager.getAllNotificatorTypes().forEach(typed -> available.add(typed.type()));
        Set<String> channels = new LinkedHashSet<>(List.of(notification.getNotificators() != null
                ? notification.getNotificators().split(",") : new String[0]));
        channels.remove("");
        GpswoxParams settings = params.getMap("notifications");
        if (params.contains("notifications")) {
            GpswoxParams popup = settings.getMap("popup");
            GpswoxParams sound = settings.getMap("sound");
            boolean popupActive = popup.getBoolean("active", false);
            boolean soundActive = sound.getBoolean("active", false);
            if (popupActive) {
                long seconds = popup.getLong("input", 10);
                attributes.put("popup", seconds <= 0 ? "sticky" : String.valueOf(seconds));
            } else {
                attributes.put("popup", "none");
            }
            if (soundActive) {
                attributes.put("sound", sound.getString("input", "hint"));
            } else {
                attributes.remove("sound");
            }
            if (popupActive || soundActive) {
                channels.add("web");
            } else {
                channels.remove("web");
            }
            channels.remove("firebase");
            channels.remove("traccar");
            if (settings.getMap("push").getBoolean("active", false)) {
                if (available.contains("firebase")) {
                    channels.add("firebase");
                } else if (available.contains("traccar")) {
                    channels.add("traccar");
                }
            }
            if (settings.getMap("sms").getBoolean("active", false) && available.contains("sms")) {
                channels.add("sms");
            } else {
                channels.remove("sms");
            }
            GpswoxParams email = settings.getMap("email");
            String emails = email.getString("input");
            if (email.getBoolean("active", false) && emails != null && !emails.isEmpty()) {
                for (String address : emails.split("[,;\\s]+")) {
                    if (!address.isEmpty() && !address.matches("[^@\\s]+@[^@\\s]+")) {
                        throw GpswoxException.validation("notifications.email.input", "Invalid email " + address);
                    }
                }
                attributes.put("emails", emails);
            } else {
                attributes.remove("emails");
            }
            GpswoxParams webhook = settings.getMap("webhook");
            String url = webhook.getString("input");
            if (webhook.getBoolean("active", false) && url != null && !url.isEmpty()) {
                if (!url.matches("(?i)https?://\\S+")) {
                    throw GpswoxException.validation("notifications.webhook.input",
                            "The webhook must be a http:// or https:// URL.");
                }
                attributes.put("webhookUrl", url);
            } else {
                attributes.remove("webhookUrl");
            }
            GpswoxParams color = settings.getMap("color");
            String colorValue = color.getString("input");
            if (color.getBoolean("active", false) && colorValue != null && colorValue.matches("#[0-9a-fA-F]{3,6}")) {
                attributes.put("color", colorValue.toUpperCase(Locale.ROOT));
            } else if (settings.contains("color")) {
                attributes.remove("color");
            }
        } else if (notification.getId() == 0) {
            channels.add("web");
            attributes.put("popup", "10");
            attributes.put("sound", "hint");
        }
        if (params.contains("command")) {
            GpswoxParams command = params.getMap("command");
            if (command.getBoolean("active", false) && command.has("type")) {
                Command saved = notification.getCommandId() > 0 ? getObject(Command.class, notification.getCommandId())
                        : null;
                Command value = commandApi.buildCommand(request, command, saved);
                value.setDescription("Alert: " + notification.getDescription());
                if (saved != null) {
                    value.setId(saved.getId());
                    update(request, value);
                } else {
                    create(request, value);
                }
                notification.setCommandId(value.getId());
                channels.add("command");
            } else {
                notification.setCommandId(0);
                channels.remove("command");
            }
        }
        notification.setNotificators(channels.isEmpty() ? null : String.join(",", channels));
    }

    private Object changeActive(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        boolean active = params.getBoolean("active", true);
        List<Long> ids = params.getIds("id");
        if (ids.isEmpty()) {
            ids = params.getIds("alert_id");
        }
        if (ids.isEmpty()) {
            throw GpswoxException.required("id");
        }
        for (long id : ids) {
            Notification notification = requireObject(request, Notification.class, id, "id");
            if (active) {
                notification.getAttributes().remove("disabled");
            } else {
                notification.getAttributes().put("disabled", true);
            }
            update(request, notification);
        }
        return ok("ids", ids, "active", active ? 1 : 0);
    }

    private Object destroyAlert(GpswoxRequest request) throws Exception {
        Notification notification = requestAlert(request);
        long commandId = notification.getCommandId();
        remove(request, Notification.class, notification.getId());
        if (commandId > 0) {
            Command command = getObject(Command.class, commandId);
            if (command != null && command.getDescription() != null
                    && command.getDescription().startsWith("Alert: ")) {
                remove(request, Command.class, commandId);
            }
        }
        return ok();
    }

    private static Map<Long, long[]> periods(Notification notification) {
        Map<Long, long[]> result = new HashMap<>();
        String value = notification.getString(AlertRules.ATTRIBUTE_DEVICE_PERIODS);
        if (value != null) {
            for (String item : value.split(";")) {
                String[] parts = item.split(":");
                if (parts.length == 3) {
                    try {
                        result.put(Long.parseLong(parts[0]),
                                new long[] {Long.parseLong(parts[1]), Long.parseLong(parts[2])});
                    } catch (NumberFormatException e) {
                        // skip broken entries
                    }
                }
            }
        }
        return result;
    }

    private Object deviceAlerts(GpswoxRequest request) throws Exception {
        Device device = requireObject(request, Device.class, request.getPathId("device_id"), "device_id");
        GpswoxFormat format = format(request);
        List<Long> linked = linkedIds(Device.class, device.getId(), Notification.class);
        List<Map<String, Object>> items = new ArrayList<>();
        for (Notification notification : alerts(request)) {
            if (linked.contains(notification.getId()) || notification.getAlways()) {
                long[] period = periods(notification).get(device.getId());
                items.add(map(
                        "id", notification.getId(),
                        "name", notification.getDescription(),
                        "active", !notification.getBoolean("disabled"),
                        "date_from", period != null && period[0] > 0 ? format.dateTime(new Date(period[0])) : null,
                        "date_to", period != null && period[1] > 0 ? format.dateTime(new Date(period[1])) : null));
            }
        }
        GpswoxParams params = request.getParams();
        int perPage = Math.max(1, Math.min(100, params.getInteger("limit", 15)));
        int page = Math.max(1, params.getInteger("page", 1));
        return map("data", page(items, perPage, page), "pagination",
                pagination(items.size(), perPage, page, "/api/devices/" + device.getId() + "/alerts"));
    }

    private Object timePeriod(GpswoxRequest request) throws Exception {
        Device device = requireObject(request, Device.class, request.getPathId("device_id"), "device_id");
        Notification notification = requireObject(
                request, Notification.class, request.getPathId("alert_id"), "alert_id");
        GpswoxFormat format = format(request);
        Date from = request.getParams().getDate("date_from", format.getZone());
        Date to = request.getParams().getDate("date_to", format.getZone());
        if (from != null && to != null && to.before(from)) {
            throw GpswoxException.validation("date_to", "The date to must be after the date from.");
        }
        Map<Long, long[]> periods = periods(notification);
        if (from == null && to == null) {
            periods.remove(device.getId());
        } else {
            periods.put(device.getId(), new long[] {from != null ? from.getTime() : 0, to != null ? to.getTime() : 0});
        }
        List<String> entries = new ArrayList<>();
        periods.forEach((id, period) -> entries.add(id + ":" + period[0] + ":" + period[1]));
        if (entries.isEmpty()) {
            notification.getAttributes().remove(AlertRules.ATTRIBUTE_DEVICE_PERIODS);
        } else {
            notification.getAttributes().put(AlertRules.ATTRIBUTE_DEVICE_PERIODS, String.join(";", entries));
        }
        update(request, notification);
        return ok();
    }

    private Object attributes(GpswoxRequest request) {
        Map<String, Object> types = new LinkedHashMap<>();
        for (Type type : TYPES) {
            types.put(type.key(), fieldsOf(type));
        }
        return ok("types", types);
    }

    private Object commands(GpswoxRequest request) throws Exception {
        List<Long> devices = request.getParams().getIds("devices");
        return ok("commands", commandApi.commandTypes(request, devices.isEmpty() ? null : devices));
    }

    private Object summary(GpswoxRequest request) throws Exception {
        GpswoxFormat format = format(request);
        GpswoxParams params = request.getParams();
        Date to = params.getDate("date_to", format.getZone());
        if (to == null) {
            to = new Date();
        }
        Date from = params.getDate("date_from", format.getZone());
        if (from == null) {
            from = new Date(to.getTime() - TimeUnit.DAYS.toMillis(1));
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Type type : TYPES) {
            counts.putIfAbsent(type.key(), 0);
        }
        for (Device device : devices(request)) {
            for (Event event : storage.getObjects(Event.class, new Request(
                    new Columns.Include("id", "type", "attributes"),
                    new Condition.And(
                            new Condition.Equals("deviceId", device.getId()),
                            new Condition.Between("eventTime", from, to))))) {
                String key = summaryKey(event);
                if (key != null) {
                    counts.merge(key, 1, Integer::sum);
                }
            }
        }
        List<Map<String, Object>> items = new ArrayList<>();
        counts.forEach((key, count) -> {
            Type type = findType(key);
            items.add(map("type", key, "title", type != null ? type.title() : key, "count", count));
        });
        return ok("items", items);
    }

    private static String summaryKey(Event event) {
        return switch (event.getType()) {
            case Event.TYPE_ALERT_OVERSPEED, Event.TYPE_DEVICE_OVERSPEED -> "overspeed";
            case Event.TYPE_GEOFENCE_ENTER -> "geofence_in";
            case Event.TYPE_GEOFENCE_EXIT -> "geofence_out";
            case Event.TYPE_IGNITION_ON, Event.TYPE_IGNITION_OFF -> "ignition";
            case Event.TYPE_DEVICE_FUEL_INCREASE, Event.TYPE_DEVICE_FUEL_DROP -> "fuel_change";
            case Event.TYPE_DRIVER_CHANGED -> "driver";
            case Event.TYPE_ALARM -> "sos".equals(event.getString("alarm")) ? "sos" : "custom";
            case Event.TYPE_ALERT_CUSTOM -> "custom";
            case Event.TYPE_DEVICE_ONLINE -> "online";
            case Event.TYPE_DEVICE_OFFLINE -> "offline";
            case Event.TYPE_DEVICE_MOVING -> "moving";
            case Event.TYPE_DEVICE_STOPPED -> "stopped";
            case Event.TYPE_MAINTENANCE -> "service";
            default -> {
                for (Type type : TYPES) {
                    if (type.notificationType().equals(event.getType())) {
                        yield type.key();
                    }
                }
                yield null;
            }
        };
    }

    private Object customEventsByDevice(GpswoxRequest request) throws Exception {
        List<Map<String, Object>> system = new ArrayList<>();
        for (String alarm : RecordApi.ALARMS) {
            system.add(option(alarm, alarm));
        }
        return List.of(
                map("key", "system", "name", "System events", "items", system),
                map("key", "custom", "name", "Custom events", "items", recordApi.customEventOptions(request)));
    }

    private Object eventsByProtocol(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        String protocol = params.getString("protocol");
        long type = params.getLong("type", 1);
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> items = new ArrayList<>();
        if (type == 2) {
            for (Map<String, Object> item : recordApi.customEventOptions(request)) {
                if (protocol == null || protocol.isEmpty() || protocol.equals(item.get("protocol"))
                        || item.get("protocol") == null) {
                    items.add(item);
                }
            }
        } else {
            for (String alarm : RecordApi.ALARMS) {
                items.add(option(alarm, alarm));
            }
        }
        for (int i = 0; i < items.size(); i++) {
            result.put(String.valueOf(i), items.get(i));
        }
        result.put("status", 1);
        return result;
    }

    private Object protocols(GpswoxRequest request) throws Exception {
        List<Map<String, Object>> items = new ArrayList<>();
        for (String protocol : commandApi.protocolNames()) {
            items.add(option(protocol, protocol));
        }
        Map<String, Object> system = map("type", 1, "items", items);
        Map<String, Object> custom = map("type", 2, "items", recordApi.customEventOptions(request));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("0", map("id", 0, "value", system, "title", system));
        result.put("1", map("id", 1, "value", custom, "title", custom));
        result.put("status", 1);
        return result;
    }

    private Object setDevices(GpswoxRequest request) throws Exception {
        Notification notification = requestAlert(request);
        List<Long> devices = validIds(request, Device.class, request.getParams().getIds("devices"));
        syncOwners(request, Device.class, devices, Notification.class, notification.getId());
        return ok();
    }

}
