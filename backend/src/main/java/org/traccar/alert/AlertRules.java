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
package org.traccar.alert;

import org.traccar.model.Event;
import org.traccar.model.ExtendedModel;
import org.traccar.model.Notification;
import org.traccar.model.Position;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Settings and filters of alerts created in the alert dialog. Alerts are stored as notifications, the rule
 * parameters are notification attributes.
 */
public final class AlertRules {

    public static final String ATTRIBUTE_ALERT_ID = "alertId";
    public static final String ATTRIBUTE_DEVICE_PERIODS = "devicePeriods";

    // Notification types that match more than one event type
    public static final String TYPE_IGNITION_ON_OFF = "ignitionOnOff";
    public static final String TYPE_FUEL_FILL_THEFT = "fuelFillTheft";
    public static final String TYPE_GEOFENCE_IN_OUT = "geofenceInOut";
    public static final String TYPE_DRIVER_AUTHORIZATION = "driverAuthorization";

    // Rules evaluated with positions
    public static final Set<String> POSITION_RULES = Set.of(
            Event.TYPE_ALERT_OVERSPEED,
            Event.TYPE_ALERT_STOP_DURATION,
            Event.TYPE_ALERT_MOVE_DURATION,
            Event.TYPE_ALERT_IGNITION_DURATION,
            Event.TYPE_ALERT_IDLE_DURATION,
            Event.TYPE_ALERT_START_MOVING,
            Event.TYPE_ALERT_POI_STOP,
            Event.TYPE_ALERT_POI_IDLE);

    // Rules evaluated by the scheduled check
    public static final Set<String> SCHEDULED_RULES = Set.of(
            Event.TYPE_ALERT_STOP_DURATION,
            Event.TYPE_ALERT_POI_STOP,
            Event.TYPE_ALERT_OFFLINE_DURATION,
            Event.TYPE_ALERT_DISTANCE,
            Event.TYPE_ALERT_EXPIRATION);

    private AlertRules() {
    }

    public static double getNumber(ExtendedModel model, String key) {
        try {
            return model.getDouble(key);
        } catch (NumberFormatException | ClassCastException e) {
            return 0;
        }
    }

    public static Set<String> splitList(String value) {
        if (value == null || value.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(value.split("[,;\\s]+"))
                .map(String::trim)
                .filter(item -> !item.isEmpty())
                .collect(Collectors.toSet());
    }

    public static Set<Long> splitIds(String value) {
        return splitList(value).stream()
                .filter(item -> item.matches("\\d+"))
                .map(Long::parseLong)
                .collect(Collectors.toSet());
    }

    public static boolean matchesType(Notification notification, Event event) {
        String type = notification.getType();
        String eventType = event.getType();
        if (type == null || eventType == null) {
            return false;
        }
        if (type.equals(eventType)) {
            return true;
        }
        return switch (type) {
            case TYPE_IGNITION_ON_OFF -> eventType.equals(Event.TYPE_IGNITION_ON)
                    || eventType.equals(Event.TYPE_IGNITION_OFF);
            case TYPE_FUEL_FILL_THEFT -> eventType.equals(Event.TYPE_DEVICE_FUEL_INCREASE)
                    || eventType.equals(Event.TYPE_DEVICE_FUEL_DROP);
            case TYPE_GEOFENCE_IN_OUT -> eventType.equals(Event.TYPE_GEOFENCE_ENTER)
                    || eventType.equals(Event.TYPE_GEOFENCE_EXIT);
            case TYPE_DRIVER_AUTHORIZATION -> eventType.equals(Event.TYPE_DRIVER_CHANGED);
            default -> false;
        };
    }

    /**
     * Rule based events carry the id of the alert that produced them, so other alerts of the same type with
     * different limits are not notified.
     */
    public static boolean matchesTarget(Notification notification, Event event) {
        Object alertId = event.getAttributes().get(ATTRIBUTE_ALERT_ID);
        if (alertId instanceof Number number) {
            return number.longValue() == notification.getId();
        }
        return true;
    }

    public static boolean matchesDrivers(Notification notification, Event event) {
        if (!Event.TYPE_DRIVER_CHANGED.equals(notification.getType())) {
            return true;
        }
        Set<String> drivers = splitList(notification.getString("driverIds"));
        return drivers.isEmpty() || drivers.contains(event.getString(Position.KEY_DRIVER_UNIQUE_ID));
    }

    public static boolean matchesTaskStatus(Notification notification, Event event) {
        if (!Event.TYPE_ALERT_TASK_STATUS.equals(event.getType())) {
            return true;
        }
        String statuses = notification.getString("taskStatuses");
        if (statuses == null || statuses.isBlank()) {
            return true;
        }
        String status = event.getString("status");
        return Arrays.stream(statuses.split(",")).map(String::trim).anyMatch(item -> item.equalsIgnoreCase(status));
    }

    /**
     * Geofencing tab: notify only while the object is inside (zone in) or outside (zone out) the selected zones.
     */
    public static boolean matchesZones(Notification notification, Position position) {
        boolean zoneIn = notification.getBoolean("zoneIn");
        boolean zoneOut = notification.getBoolean("zoneOut");
        Set<Long> zones = splitIds(notification.getString("zoneIds"));
        if (zoneIn == zoneOut || zones.isEmpty() || position == null) {
            return true;
        }
        List<Long> current = position.getGeofenceIds();
        boolean inside = current != null && current.stream().anyMatch(zones::contains);
        return zoneIn == inside;
    }

    /**
     * Active period of the alert for single objects, set with the GPSWOX API. The attribute lists
     * {@code deviceId:from:to} entries separated by semicolons, times in epoch milliseconds and 0 for no limit.
     */
    public static boolean matchesDevicePeriod(Notification notification, Event event) {
        String periods = notification.getString(ATTRIBUTE_DEVICE_PERIODS);
        if (periods == null || periods.isEmpty() || event.getEventTime() == null) {
            return true;
        }
        long time = event.getEventTime().getTime();
        for (String item : periods.split(";")) {
            String[] parts = item.split(":");
            if (parts.length == 3 && parts[0].equals(String.valueOf(event.getDeviceId()))) {
                try {
                    long from = Long.parseLong(parts[1]);
                    long to = Long.parseLong(parts[2]);
                    return (from == 0 || time >= from) && (to == 0 || time <= to);
                } catch (NumberFormatException e) {
                    return true;
                }
            }
        }
        return true;
    }

    public static ZoneId getZone(Notification notification) {
        String timezone = notification.getString("timezone");
        if (timezone != null) {
            try {
                return ZoneId.of(timezone);
            } catch (DateTimeException e) {
                return ZoneId.of("UTC");
            }
        }
        return ZoneId.of("UTC");
    }

    /**
     * Schedule tab: seven comma separated hex masks, Monday first, bit N is the hour N.
     */
    public static boolean matchesSchedule(Notification notification, Date time) {
        if (!notification.getBoolean("scheduleEnabled") || time == null) {
            return true;
        }
        String schedule = notification.getString("schedule");
        if (schedule == null) {
            return true;
        }
        String[] days = schedule.split(",");
        if (days.length != 7) {
            return true;
        }
        ZonedDateTime moment = time.toInstant().atZone(getZone(notification));
        try {
            int mask = Integer.parseInt(days[moment.getDayOfWeek().getValue() - 1].trim(), 16);
            return (mask & (1 << moment.getHour())) != 0;
        } catch (NumberFormatException e) {
            return true;
        }
    }

}
