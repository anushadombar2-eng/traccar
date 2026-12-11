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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.traccar.helper.DistanceCalculator;
import org.traccar.model.ApiRecord;
import org.traccar.model.Device;
import org.traccar.model.Event;
import org.traccar.model.Notification;
import org.traccar.model.Permission;
import org.traccar.model.Point;
import org.traccar.model.Position;
import org.traccar.model.User;
import org.traccar.storage.Storage;
import org.traccar.storage.StorageException;
import org.traccar.storage.query.Columns;
import org.traccar.storage.query.Condition;
import org.traccar.storage.query.Order;
import org.traccar.storage.query.Request;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Evaluates rule based alerts (durations, overspeed, distance, expiration and similar) for each position and on a
 * schedule. Episode state is kept in memory; after a restart running episodes continue from the stored motion
 * state of the device.
 */
@Singleton
public class AlertEngine {

    private static final Logger LOGGER = LoggerFactory.getLogger(AlertEngine.class);

    private static final double KNOTS_TO_KMH = 1.852;
    private static final long MINUTE = TimeUnit.MINUTES.toMillis(1);
    private static final long DAY = TimeUnit.DAYS.toMillis(1);
    private static final long POINTS_CACHE_TIME = TimeUnit.MINUTES.toMillis(5);
    private static final long DISTANCE_CHECK_PERIOD = TimeUnit.MINUTES.toMillis(10);
    private static final double DEFAULT_TOLERANCE = 100;
    private static final long CUSTOM_EVENTS_CACHE_TIME = TimeUnit.MINUTES.toMillis(1);

    private static final class RuleState {
        private Date start;
        private Date lastActive;
        private boolean alerted;
        private boolean initialized;
        private long lastDistanceCheck;
    }

    private final Storage storage;

    private final Map<String, RuleState> states = new ConcurrentHashMap<>();
    private final Map<Long, Point> points = new ConcurrentHashMap<>();
    private long pointsTime;
    private final Map<Long, ApiRecord> customEvents = new ConcurrentHashMap<>();
    private final Map<String, Boolean> customStates = new ConcurrentHashMap<>();
    private volatile long customEventsTime;
    private long lastCheck;

    @Inject
    public AlertEngine(Storage storage) {
        this.storage = storage;
    }

    private static String key(long deviceId, long notificationId) {
        return deviceId + ":" + notificationId;
    }

    private static long threshold(Notification notification) {
        double duration = AlertRules.getNumber(notification, "duration");
        if (Event.TYPE_ALERT_OVERSPEED.equals(notification.getType())) {
            return (long) (duration * 1000);
        }
        return (long) (duration * MINUTE);
    }

    private static long tolerance(Notification notification) {
        String type = notification.getType();
        if (Event.TYPE_ALERT_MOVE_DURATION.equals(type) || Event.TYPE_ALERT_IDLE_DURATION.equals(type)) {
            return (long) (AlertRules.getNumber(notification, "minParking") * MINUTE);
        }
        return 0;
    }

    private synchronized void refreshPoints(long now) {
        if (now - pointsTime > POINTS_CACHE_TIME) {
            try {
                points.clear();
                for (Point point : storage.getObjects(Point.class, new Request(new Columns.All()))) {
                    points.put(point.getId(), point);
                }
                pointsTime = now;
            } catch (StorageException e) {
                LOGGER.warn("Alert points loading error", e);
            }
        }
    }

    private synchronized void refreshCustomEvents(long now) {
        if (now - customEventsTime > CUSTOM_EVENTS_CACHE_TIME) {
            try {
                customEvents.clear();
                for (ApiRecord record : storage.getObjects(ApiRecord.class, new Request(
                        new Columns.All(), new Condition.Equals("type", ApiRecord.TYPE_CUSTOM_EVENT)))) {
                    customEvents.put(record.getId(), record);
                }
                customEventsTime = now;
            } catch (StorageException e) {
                LOGGER.warn("Custom events loading error", e);
            }
        }
    }

    /**
     * Reload custom event definitions on the next position, after they were changed.
     */
    public void invalidateCustomEvents() {
        customEventsTime = 0;
    }

    /**
     * Custom events of an alert fire when their conditions become true, or on every matching position when the
     * custom event is marked as always.
     */
    private List<Event> evaluateCustom(Device device, Notification notification, Position position) {
        refreshCustomEvents(System.currentTimeMillis());
        List<Event> result = new ArrayList<>();
        for (long id : AlertRules.splitIds(notification.getString("customEventIds"))) {
            ApiRecord record = customEvents.get(id);
            if (record == null) {
                continue;
            }
            boolean matched = CustomEventRules.matches(record, position);
            Boolean previous = customStates.put(device.getId() + ":" + notification.getId() + ":" + id, matched);
            if (matched && (record.getBoolean("always") || Boolean.FALSE.equals(previous))) {
                Event event = new Event(Event.TYPE_ALERT_CUSTOM, position);
                event.set(AlertRules.ATTRIBUTE_ALERT_ID, notification.getId());
                event.set("customEventId", id);
                event.set("message", record.getString("message"));
                result.add(event);
            }
        }
        return result;
    }

    private Point nearPoint(Notification notification, Position position) {
        refreshPoints(System.currentTimeMillis());
        double tolerance = AlertRules.getNumber(notification, "tolerance");
        if (tolerance <= 0) {
            tolerance = DEFAULT_TOLERANCE;
        }
        for (long pointId : AlertRules.splitIds(notification.getString("pointIds"))) {
            Point point = points.get(pointId);
            if (point != null && DistanceCalculator.distance(
                    position.getLatitude(), position.getLongitude(),
                    point.getLatitude(), point.getLongitude()) <= tolerance) {
                return point;
            }
        }
        return null;
    }

    private boolean isActive(Notification notification, Position position) {
        boolean moving = position.getBoolean(Position.KEY_MOTION);
        boolean ignition = position.getBoolean(Position.KEY_IGNITION);
        return switch (notification.getType()) {
            case Event.TYPE_ALERT_OVERSPEED -> {
                double limit = AlertRules.getNumber(notification, "speedLimit");
                yield limit > 0 && position.getSpeed() * KNOTS_TO_KMH > limit;
            }
            case Event.TYPE_ALERT_STOP_DURATION, Event.TYPE_ALERT_START_MOVING -> !moving;
            case Event.TYPE_ALERT_MOVE_DURATION -> moving;
            case Event.TYPE_ALERT_IGNITION_DURATION -> ignition;
            case Event.TYPE_ALERT_IDLE_DURATION -> ignition && !moving;
            case Event.TYPE_ALERT_POI_STOP -> !moving && nearPoint(notification, position) != null;
            case Event.TYPE_ALERT_POI_IDLE -> ignition && !moving && nearPoint(notification, position) != null;
            default -> false;
        };
    }

    private RuleState createState(Device device, Notification notification, Position position) {
        RuleState state = new RuleState();
        String type = notification.getType();
        boolean stopRule = Event.TYPE_ALERT_STOP_DURATION.equals(type)
                || Event.TYPE_ALERT_START_MOVING.equals(type) || Event.TYPE_ALERT_POI_STOP.equals(type);
        boolean moveRule = Event.TYPE_ALERT_MOVE_DURATION.equals(type);
        Date motionTime = device.getMotionTime();
        if (motionTime != null && position != null && isActive(notification, position)
                && (stopRule && !device.getMotionStreak() || moveRule && device.getMotionStreak())) {
            // continue the episode that started before the server restart, without repeating its alert
            state.start = motionTime;
            state.lastActive = position.getFixTime();
            long current = position.getFixTime().getTime();
            state.alerted = !Event.TYPE_ALERT_START_MOVING.equals(type)
                    && current - motionTime.getTime() >= threshold(notification);
        }
        return state;
    }

    private Event createEvent(Device device, Notification notification, Position position, long duration) {
        Event event = position != null && position.getId() > 0
                ? new Event(notification.getType(), position) : new Event(notification.getType(), device.getId());
        if (position == null || position.getId() <= 0) {
            event.setEventTime(new Date());
        }
        event.set(AlertRules.ATTRIBUTE_ALERT_ID, notification.getId());
        if (Event.TYPE_ALERT_OVERSPEED.equals(notification.getType())) {
            event.set("speed", Math.round(position.getSpeed() * KNOTS_TO_KMH * 10) / 10.0);
            event.set("speedLimit", AlertRules.getNumber(notification, "speedLimit"));
            event.set("duration", duration / 1000);
        } else {
            event.set("duration", duration / MINUTE);
        }
        if (position != null && (Event.TYPE_ALERT_POI_STOP.equals(notification.getType())
                || Event.TYPE_ALERT_POI_IDLE.equals(notification.getType()))) {
            Point point = nearPoint(notification, position);
            if (point != null) {
                event.set("pointName", point.getName());
            }
        }
        return event;
    }

    private Event evaluate(
            Device device, Notification notification, RuleState state, Position position, Date time, boolean live) {

        if (state.lastActive != null && time.before(state.lastActive)) {
            return null; // older data, the episode already covers it
        }

        boolean active = live ? isActive(notification, position) : state.start != null;
        long threshold = threshold(notification);

        if (Event.TYPE_ALERT_START_MOVING.equals(notification.getType())) {
            if (active) {
                if (state.start == null) {
                    state.start = time;
                }
                state.lastActive = time;
                return null;
            }
            Event event = null;
            if (state.start != null && time.getTime() - state.start.getTime() >= threshold) {
                event = createEvent(device, notification, position, time.getTime() - state.start.getTime());
                event.set("stopDuration", (time.getTime() - state.start.getTime()) / MINUTE);
            }
            state.start = null;
            return event;
        }

        if (live) {
            if (active) {
                if (state.start == null) {
                    state.start = time;
                    state.alerted = false;
                }
                state.lastActive = time;
            } else if (state.start != null
                    && time.getTime() - state.lastActive.getTime() >= tolerance(notification)) {
                state.start = null;
                state.alerted = false;
            }
        }

        if (state.start != null && !state.alerted && time.getTime() - state.start.getTime() >= threshold) {
            state.alerted = true;
            return createEvent(device, notification, position, time.getTime() - state.start.getTime());
        }
        return null;
    }

    /**
     * Evaluate position based rules of the device.
     */
    public List<Event> onPosition(Device device, Position position, Collection<Notification> notifications) {
        List<Event> events = new ArrayList<>();
        if (position.getOutdated()) {
            return events;
        }
        for (Notification notification : notifications) {
            if (notification.getBoolean("disabled")) {
                continue;
            }
            if (Event.TYPE_ALERT_CUSTOM.equals(notification.getType())) {
                events.addAll(evaluateCustom(device, notification, position));
                continue;
            }
            if (!AlertRules.POSITION_RULES.contains(notification.getType())) {
                continue;
            }
            RuleState state = states.computeIfAbsent(
                    key(device.getId(), notification.getId()), k -> createState(device, notification, position));
            synchronized (state) {
                Event event = evaluate(device, notification, state, position, position.getFixTime(), true);
                if (event != null) {
                    events.add(event);
                }
            }
        }
        return events;
    }

    private static boolean crossed(long threshold, long from, long to) {
        return threshold > from && threshold <= to;
    }

    private Date simExpiration(Device device, Notification notification) {
        String value = device.getString("simExpirationDate");
        if (value == null) {
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(value.length() > 10 ? value.substring(0, 10) : value);
            return Date.from(date.atStartOfDay(AlertRules.getZone(notification)).toInstant());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private Event checkExpiration(Device device, Notification notification, long from, long to) {
        String expirationCase = notification.getString("expirationCase", "expired");
        long days = (long) (AlertRules.getNumber(notification, "days") * DAY);
        Date date = expirationCase.startsWith("sim") ? simExpiration(device, notification) : device.getExpirationTime();
        if (date == null) {
            return null;
        }
        long trigger = expirationCase.endsWith("xpiring") ? date.getTime() - days : date.getTime();
        if (crossed(trigger, from, to)) {
            Event event = createEvent(device, notification, null, 0);
            event.set("expirationCase", expirationCase);
            event.set("expirationTime", date.getTime());
            return event;
        }
        return null;
    }

    private Event checkDistance(Device device, Notification notification, RuleState state, long now)
            throws StorageException {
        if (now - state.lastDistanceCheck < DISTANCE_CHECK_PERIOD || device.getPositionId() <= 0) {
            return null;
        }
        state.lastDistanceCheck = now;
        double limit = AlertRules.getNumber(notification, "distanceLimit") * 1000;
        double period = AlertRules.getNumber(notification, "period");
        if (limit <= 0 || period <= 0) {
            return null;
        }
        Position latest = storage.getObject(Position.class, new Request(
                new Columns.All(), new Condition.And(
                        new Condition.Equals("deviceId", device.getId()),
                        new Condition.Equals("id", device.getPositionId()))));
        Position first = storage.getObject(Position.class, new Request(
                new Columns.Include("attributes", "fixTime"),
                new Condition.And(
                        new Condition.Equals("deviceId", device.getId()),
                        new Condition.Compare("fixTime", ">=", new Date(now - (long) (period * DAY)))),
                new Order("fixTime", false, 1)));
        if (latest == null || first == null) {
            return null;
        }
        double distance = latest.getDouble(Position.KEY_TOTAL_DISTANCE) - first.getDouble(Position.KEY_TOTAL_DISTANCE);
        boolean exceeded = distance >= limit;
        Event event = null;
        if (exceeded && !state.alerted && state.initialized) {
            event = createEvent(device, notification, latest, 0);
            event.set("distance", Math.round(distance / 100) / 10.0);
            event.set("distanceLimit", limit / 1000);
            event.set("period", period);
        }
        state.alerted = exceeded;
        state.initialized = true;
        return event;
    }

    /**
     * Alerts for all objects apply to the objects linked to the users of the alert.
     */
    private void addAlwaysLinks(Map<Long, Notification> notifications, List<Permission> links)
            throws StorageException {
        if (notifications.values().stream().noneMatch(Notification::getAlways)) {
            return;
        }
        Set<String> existing = links.stream()
                .map(link -> key(link.getOwnerId(), link.getPropertyId())).collect(Collectors.toSet());
        List<Permission> userNotifications = storage.getPermissions(
                List.of(new Permission(User.class, 0, Notification.class, 0)));
        List<Permission> userDevices = storage.getPermissions(List.of(new Permission(User.class, 0, Device.class, 0)));
        for (Permission userNotification : userNotifications) {
            Notification notification = notifications.get(userNotification.getPropertyId());
            if (notification == null || !notification.getAlways()) {
                continue;
            }
            for (Permission userDevice : userDevices) {
                if (userDevice.getOwnerId() == userNotification.getOwnerId()
                        && existing.add(key(userDevice.getPropertyId(), notification.getId()))) {
                    links.add(new Permission(Device.class, userDevice.getPropertyId(),
                            Notification.class, notification.getId()));
                }
            }
        }
    }

    /**
     * Scheduled evaluation for objects that do not report often: long stops, offline time, distance per period
     * and expiration dates. Alerts linked to objects and alerts for all objects of their users are checked.
     */
    public Map<Event, Position> check(long now) throws StorageException {
        long from = lastCheck > 0 ? lastCheck : now - MINUTE;
        lastCheck = now;

        Map<Long, Notification> notifications = new HashMap<>();
        for (Notification notification : storage.getObjects(Notification.class, new Request(new Columns.All()))) {
            if (!notification.getBoolean("disabled") && (AlertRules.SCHEDULED_RULES.contains(notification.getType())
                    || AlertRules.POSITION_RULES.contains(notification.getType()))) {
                notifications.put(notification.getId(), notification);
            }
        }

        List<Permission> links = new ArrayList<>(
                storage.getPermissions(List.of(new Permission(Device.class, 0, Notification.class, 0)))
                        .stream().filter(link -> notifications.containsKey(link.getPropertyId())).toList());
        addAlwaysLinks(notifications, links);
        Set<String> activeKeys = links.stream()
                .map(link -> key(link.getOwnerId(), link.getPropertyId())).collect(Collectors.toSet());
        states.keySet().removeIf(stateKey -> !activeKeys.contains(stateKey));

        Map<Event, Position> events = new LinkedHashMap<>();
        if (links.stream().noneMatch(link ->
                AlertRules.SCHEDULED_RULES.contains(notifications.get(link.getPropertyId()).getType()))) {
            return events;
        }

        Set<Long> deviceIds = new HashSet<>();
        links.forEach(link -> deviceIds.add(link.getOwnerId()));
        Map<Long, Device> devices = storage.getObjects(Device.class, new Request(new Columns.All())).stream()
                .filter(device -> deviceIds.contains(device.getId()))
                .collect(Collectors.toMap(Device::getId, device -> device));

        for (Permission link : links) {
            Device device = devices.get(link.getOwnerId());
            Notification notification = notifications.get(link.getPropertyId());
            if (device == null || device.getDisabled()
                    || !AlertRules.SCHEDULED_RULES.contains(notification.getType())) {
                continue;
            }
            Event event = null;
            switch (notification.getType()) {
                case Event.TYPE_ALERT_OFFLINE_DURATION -> {
                    if (device.getLastUpdate() != null) {
                        long trigger = device.getLastUpdate().getTime() + threshold(notification);
                        if (crossed(trigger, from, now)) {
                            event = createEvent(device, notification, null, now - device.getLastUpdate().getTime());
                            event.set("lastUpdate", device.getLastUpdate().getTime());
                        }
                    }
                }
                case Event.TYPE_ALERT_EXPIRATION -> event = checkExpiration(device, notification, from, now);
                case Event.TYPE_ALERT_DISTANCE -> {
                    RuleState state = states.computeIfAbsent(key(device.getId(), notification.getId()),
                            k -> new RuleState());
                    synchronized (state) {
                        event = checkDistance(device, notification, state, now);
                    }
                }
                default -> {
                    // long stops of objects that stopped reporting while parked
                    RuleState state = states.get(key(device.getId(), notification.getId()));
                    if (state == null && Event.TYPE_ALERT_STOP_DURATION.equals(notification.getType())
                            && device.getMotionTime() != null && !device.getMotionStreak()) {
                        RuleState parked = new RuleState();
                        parked.start = device.getMotionTime();
                        parked.lastActive = device.getMotionTime();
                        parked.alerted = now - parked.start.getTime() >= threshold(notification);
                        state = states.computeIfAbsent(key(device.getId(), notification.getId()), k -> parked);
                    }
                    if (state != null) {
                        synchronized (state) {
                            if (state.start != null) {
                                event = evaluate(device, notification, state, null, new Date(now), false);
                            }
                        }
                    }
                }
            }
            if (event != null) {
                Position position = null;
                if (device.getPositionId() > 0) {
                    position = storage.getObject(Position.class, new Request(
                            new Columns.All(), new Condition.And(
                                    new Condition.Equals("deviceId", device.getId()),
                                    new Condition.Equals("id", device.getPositionId()))));
                    if (position != null) {
                        event.setPositionId(position.getId());
                    }
                }
                events.put(event, position);
            }
        }
        return events;
    }

}
