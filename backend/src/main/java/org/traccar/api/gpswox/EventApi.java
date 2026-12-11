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
import org.traccar.api.security.FeaturePermissions;
import org.traccar.model.Device;
import org.traccar.model.Event;
import org.traccar.model.Geofence;
import org.traccar.model.Notification;
import org.traccar.model.Position;
import org.traccar.storage.query.Columns;
import org.traccar.storage.query.Condition;
import org.traccar.storage.query.Order;
import org.traccar.storage.query.Request;

import jakarta.inject.Singleton;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Events list and deletion.
 */
@Singleton
public class EventApi extends GpswoxModule {

    private static final long DEFAULT_PERIOD = TimeUnit.DAYS.toMillis(30);
    private static final int MAX_EVENTS = 5000;

    /**
     * GPSWOX event type keys and titles for the Traccar event types.
     */
    static final Map<String, String[]> TYPES = new LinkedHashMap<>();

    static {
        TYPES.put(Event.TYPE_GEOFENCE_ENTER, new String[] {"zone_in", "Zone in"});
        TYPES.put(Event.TYPE_GEOFENCE_EXIT, new String[] {"zone_out", "Zone out"});
        TYPES.put(Event.TYPE_DEVICE_OVERSPEED, new String[] {"overspeed", "Overspeed"});
        TYPES.put(Event.TYPE_ALERT_OVERSPEED, new String[] {"overspeed", "Overspeed"});
        TYPES.put(Event.TYPE_ALERT_STOP_DURATION, new String[] {"stop_duration", "Stop duration"});
        TYPES.put(Event.TYPE_ALERT_OFFLINE_DURATION, new String[] {"offline_duration", "Offline duration"});
        TYPES.put(Event.TYPE_ALERT_MOVE_DURATION, new String[] {"move_duration", "Move duration"});
        TYPES.put(Event.TYPE_ALERT_IGNITION_DURATION, new String[] {"ignition_duration", "Ignition duration"});
        TYPES.put(Event.TYPE_ALERT_IDLE_DURATION, new String[] {"idle_duration", "Idle duration"});
        TYPES.put(Event.TYPE_ALERT_START_MOVING, new String[] {"start_of_movement", "Start of movement"});
        TYPES.put(Event.TYPE_ALERT_DISTANCE, new String[] {"distance", "Distance"});
        TYPES.put(Event.TYPE_ALERT_POI_STOP, new String[] {"poi_stop_duration", "POI stop duration"});
        TYPES.put(Event.TYPE_ALERT_POI_IDLE, new String[] {"poi_idle_duration", "POI idle duration"});
        TYPES.put(Event.TYPE_ALERT_TASK_STATUS, new String[] {"task_status", "Task status"});
        TYPES.put(Event.TYPE_ALERT_EXPIRATION, new String[] {"expiration", "Expiration"});
        TYPES.put(Event.TYPE_IGNITION_ON, new String[] {"ignition_on", "Ignition on"});
        TYPES.put(Event.TYPE_IGNITION_OFF, new String[] {"ignition_off", "Ignition off"});
        TYPES.put(Event.TYPE_DRIVER_CHANGED, new String[] {"driver", "Driver change"});
        TYPES.put(Event.TYPE_DEVICE_FUEL_INCREASE, new String[] {"fuel_fill", "Fuel fill"});
        TYPES.put(Event.TYPE_DEVICE_FUEL_DROP, new String[] {"fuel_theft", "Fuel theft"});
        TYPES.put(Event.TYPE_DEVICE_ONLINE, new String[] {"online", "Online"});
        TYPES.put(Event.TYPE_DEVICE_OFFLINE, new String[] {"offline", "Offline"});
        TYPES.put(Event.TYPE_DEVICE_UNKNOWN, new String[] {"unknown", "Status unknown"});
        TYPES.put(Event.TYPE_DEVICE_MOVING, new String[] {"move", "Moving"});
        TYPES.put(Event.TYPE_DEVICE_STOPPED, new String[] {"stop", "Stopped"});
        TYPES.put(Event.TYPE_MAINTENANCE, new String[] {"service", "Service"});
        TYPES.put(Event.TYPE_COMMAND_RESULT, new String[] {"command", "Command result"});
        TYPES.put(Event.TYPE_ALARM, new String[] {"custom", "Alarm"});
        TYPES.put(Event.TYPE_ALERT_CUSTOM, new String[] {"custom", "Custom event"});
        TYPES.put(Event.TYPE_GEOFENCE_CROSSED, new String[] {"zone_cross", "Zone crossed"});
        TYPES.put(Event.TYPE_DEVICE_INACTIVE, new String[] {"inactive", "Inactive"});
        TYPES.put(Event.TYPE_MEDIA, new String[] {"media", "Media"});
    }

    @Override
    public void register(GpswoxRouter router) {
        router.add("GET,POST", "get_events",
                requires(FeaturePermissions.EVENTS, FeaturePermissions.VIEW, this::getEvents));
        router.add("GET,POST,DELETE", "destroy_events",
                requires(FeaturePermissions.EVENTS, FeaturePermissions.REMOVE, this::destroyEvents));
    }

    public static String typeKey(Event event) {
        if (Event.TYPE_ALARM.equals(event.getType()) && "sos".equals(event.getString(Position.KEY_ALARM))) {
            return "sos";
        }
        String[] type = TYPES.get(event.getType());
        return type != null ? type[0] : event.getType();
    }

    public static String typeTitle(Event event) {
        String alertName = event.getString("alertName");
        if (alertName != null && !alertName.isEmpty()) {
            return alertName;
        }
        if (Event.TYPE_ALARM.equals(event.getType())) {
            String alarm = event.getString(Position.KEY_ALARM);
            if ("sos".equals(alarm)) {
                return "SOS";
            }
            return alarm != null ? alarm.substring(0, 1).toUpperCase(Locale.ROOT) + alarm.substring(1) : "Alarm";
        }
        String message = event.getString("message");
        if (Event.TYPE_ALERT_CUSTOM.equals(event.getType()) && message != null) {
            return message;
        }
        String[] type = TYPES.get(event.getType());
        return type != null ? type[1] : event.getType();
    }

    /**
     * Event in the GPSWOX format, with the position fields of the event.
     */
    public static Map<String, Object> eventItem(
            Event event, Position position, Device device, GpswoxFormat format, long userId) {
        Object alertId = event.getAttributes().get(AlertRules.ATTRIBUTE_ALERT_ID);
        return map(
                "id", event.getId(),
                "user_id", userId,
                "device_id", event.getDeviceId(),
                "device_name", device != null ? device.getName() : null,
                "geofence_id", event.getGeofenceId() > 0 ? event.getGeofenceId() : null,
                "position_id", event.getPositionId() > 0 ? event.getPositionId() : null,
                "alert_id", alertId instanceof Number number ? number.longValue() : null,
                "type", typeKey(event),
                "traccar_type", event.getType(),
                "message", typeTitle(event),
                "created_at", format.dateTime(event.getEventTime()),
                "updated_at", format.dateTime(event.getEventTime()),
                "address", position != null && position.getAddress() != null ? position.getAddress() : "-",
                "altitude", position != null ? format.altitude(position.getAltitude()) : 0,
                "course", position != null ? position.getCourse() : null,
                "latitude", position != null ? position.getLatitude() : 0,
                "longitude", position != null ? position.getLongitude() : 0,
                "power", position != null && position.hasAttribute(Position.KEY_POWER)
                        ? position.getDouble(Position.KEY_POWER) : null,
                "speed", position != null ? format.speed(position.getSpeed()) : 0,
                "time", format.dateTime(position != null ? position.getFixTime() : event.getEventTime()),
                "deleted", 0,
                "additional", event.getAttributes());
    }

    private boolean matchesAlert(Event event, Notification alert) {
        Object alertId = event.getAttributes().get(AlertRules.ATTRIBUTE_ALERT_ID);
        if (alertId instanceof Number number) {
            return number.longValue() == alert.getId();
        }
        return AlertRules.matchesType(alert, event);
    }

    private Object getEvents(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        GpswoxFormat format = format(request);
        Date now = new Date();
        Date from = params.getDate("date_from", format.getZone());
        if (from == null) {
            from = params.getDate("created_from", format.getZone());
        }
        Date to = params.getDate("date_to", format.getZone());
        if (to == null) {
            to = params.getDate("created_to", format.getZone());
        }
        if (to != null && params.getString("date_to", params.getString("created_to", "")).length() <= 10) {
            to = new Date(to.getTime() + TimeUnit.DAYS.toMillis(1) - 1);
        }
        if (to == null) {
            to = now;
        }
        if (from == null) {
            from = new Date(to.getTime() - DEFAULT_PERIOD);
        }
        Long deviceId = params.getLong("device_id");
        Long alertId = params.getLong("alert_id");
        String type = params.getString("type");
        String search = params.getString("search");
        Notification alert = alertId != null ? requireObject(request, Notification.class, alertId, "alert_id") : null;

        List<Device> devices = new ArrayList<>();
        if (deviceId != null) {
            devices.add(requireObject(request, Device.class, deviceId, "device_id"));
        } else {
            devices.addAll(devices(request));
        }
        Map<Long, Device> deviceMap = new HashMap<>();
        devices.forEach(device -> deviceMap.put(device.getId(), device));

        List<Event> events = new ArrayList<>();
        for (Device device : devices) {
            events.addAll(storage.getObjects(Event.class, new Request(
                    new Columns.All(),
                    new Condition.And(
                            new Condition.Equals("deviceId", device.getId()),
                            new Condition.Between("eventTime", from, to)),
                    new Order("eventTime", true, MAX_EVENTS))));
        }
        events.removeIf(event -> type != null && !type.isEmpty()
                && !type.equals(typeKey(event)) && !type.equals(event.getType())
                || alert != null && !matchesAlert(event, alert)
                || search != null && !search.isEmpty()
                && !typeTitle(event).toLowerCase(Locale.ROOT).contains(search.toLowerCase(Locale.ROOT))
                && !deviceMap.get(event.getDeviceId()).getName().toLowerCase(Locale.ROOT)
                        .contains(search.toLowerCase(Locale.ROOT)));
        events.sort(Comparator.comparing(Event::getEventTime).thenComparing(Event::getId).reversed());

        int perPage = Math.max(1, Math.min(200, params.getInteger("limit", 30)));
        int page = Math.max(1, params.getInteger("page", 1));
        String cursor = params.getString("cursor");
        if (cursor != null && cursor.matches("p\\d+")) {
            page = Integer.parseInt(cursor.substring(1));
        }
        List<Map<String, Object>> data = new ArrayList<>();
        for (Event event : page(events, perPage, page)) {
            Position position = event.getPositionId() > 0 ? storage.getObject(Position.class, new Request(
                    new Columns.All(), new Condition.Equals("id", event.getPositionId()))) : null;
            Map<String, Object> item = eventItem(event, position, deviceMap.get(event.getDeviceId()), format,
                    request.getUserId());
            if (event.getGeofenceId() > 0) {
                Geofence geofence = getObject(Geofence.class, event.getGeofenceId());
                item.put("geofence_name", geofence != null ? geofence.getName() : null);
            }
            data.add(item);
        }
        boolean more = events.size() > page * perPage;
        return ok("items", map(
                "data", data,
                "path", "/api/get_events",
                "per_page", perPage,
                "current_page", page,
                "total", events.size(),
                "next_cursor", more ? "p" + (page + 1) : null,
                "prev_cursor", page > 1 ? "p" + (page - 1) : null,
                "next_page_url", more ? "/api/get_events?cursor=p" + (page + 1) : null,
                "prev_page_url", page > 1 ? "/api/get_events?cursor=p" + (page - 1) : null));
    }

    private Object destroyEvents(GpswoxRequest request) throws Exception {
        List<Long> ids = request.getParams().getIds("id");
        if (ids.isEmpty()) {
            ids = request.getParams().getIds("ids");
        }
        if (ids.isEmpty()) {
            throw GpswoxException.validation("id", "Select the events to delete.");
        }
        permissionsService().checkEdit(request.getUserId(), Event.class, false, false);
        int count = 0;
        for (long id : ids) {
            Event event = getObject(Event.class, id);
            if (event == null) {
                continue;
            }
            permissionsService().checkPermission(Device.class, request.getUserId(), event.getDeviceId());
            storage.removeObject(Event.class, new Request(new Condition.Equals("id", id)));
            count++;
        }
        return ok("count", count);
    }

}
