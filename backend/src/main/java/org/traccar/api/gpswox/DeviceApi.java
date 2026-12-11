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

import org.traccar.config.Keys;
import org.traccar.model.Attribute;
import org.traccar.model.CompactPosition;
import org.traccar.model.Device;
import org.traccar.model.Driver;
import org.traccar.model.Event;
import org.traccar.model.Group;
import org.traccar.model.Maintenance;
import org.traccar.model.ManagedUser;
import org.traccar.model.ObjectOperation;
import org.traccar.model.Permission;
import org.traccar.model.Position;
import org.traccar.model.User;
import org.traccar.storage.StorageException;
import org.traccar.storage.query.Columns;
import org.traccar.storage.query.Condition;
import org.traccar.storage.query.Order;
import org.traccar.storage.query.Request;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import jakarta.ws.rs.core.Response;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Objects: lists with live data, create and edit, groups, visibility, media files and beacons.
 */
@Singleton
public class DeviceApi extends GpswoxModule {

    public static final List<String> ICONS = List.of(
            "default", "animal", "bicycle", "boat", "bus", "car", "camper", "crane", "helicopter", "motorcycle",
            "offroad", "person", "pickup", "plane", "scooter", "ship", "tractor", "train", "tram", "trolleybus",
            "truck", "van");

    public static final List<String> COLORS = List.of("green", "yellow", "red", "blue", "orange", "black");

    private static final double KNOTS_TO_KMH = 1.852;
    private static final String HIDDEN_ATTRIBUTE = "gpswox.hiddenDevices";
    private static final long OFFLINE_EVENTS_WINDOW = 3600 * 1000;

    private static final String[][] TEXT_ATTRIBUTES = {
        {"plate_number", "plateNumber"}, {"vin", "vin"}, {"registration_number", "registrationNumber"},
        {"additional_notes", "notes"}, {"comment", "comment"}, {"installation_date", "installationDate"},
        {"sim_activation_date", "simActivationDate"}, {"sim_expiration_date", "simExpirationDate"},
        {"fuel_type", "fuelType"}, {"fuel_measurement_id", "fuelMeasurement"}, {"engine_hours", "engineHoursSource"},
        {"detect_engine", "detectEngine"}, {"detect_speed", "detectSpeed"}, {"detect_distance", "detectDistance"}};

    private static final String[][] NUMBER_ATTRIBUTES = {
        {"fuel_quantity", "fuelRate"}, {"fuel_price", "fuelCost"}, {"fuel_emissions", "fuelEmissions"},
        {"min_fuel_fillings", "fuelIncreaseThreshold"}, {"min_fuel_thefts", "fuelDropThreshold"},
        {"fuel_detect_sec_after_stop", "fuelDetectDelay"}};

    private static final String[][] COLOR_ATTRIBUTES = {
        {"icon_moving", "iconColorMoving", "green"}, {"icon_stopped", "iconColorStopped", "yellow"},
        {"icon_offline", "iconColorOffline", "red"}, {"icon_engine", "iconColorIdle", "yellow"}};

    @Inject
    private RecordApi recordApi;

    @Override
    public void register(GpswoxRouter router) {
        router.add("GET,POST", "get_devices", this::getDevices);
        router.add("GET,POST", "get_devices_latest", this::getDevicesLatest);
        router.add("GET", "devices", this::lookup);
        router.add("GET", "add_device_data", this::addDeviceData);
        router.add("POST", "add_device", this::addDevice);
        router.add("GET", "edit_device_data", this::editDeviceData);
        router.add("POST,PUT", "edit_device", this::editDevice);
        router.add("GET,POST,DELETE", "destroy_device", this::destroyDevice);
        router.add("GET,POST", "change_active_device", this::changeActive);
        router.add("POST", "detach_device", this::detachDevice);
        router.add("POST", "disable_device", request -> setDisabled(request, true));
        router.add("POST", "enable_device", request -> setDisabled(request, false));
        router.add("GET", "device_stop_time", this::stopTime);
        router.add("GET", "devices_groups", this::groups);
        router.add("POST", "devices_groups/store", this::storeGroup);
        router.add("PUT,POST", "devices_groups/update/{id}", this::updateGroup);
        router.add("DELETE,POST", "devices_groups/destroy/{id}", this::destroyGroup);
        router.add("POST", "device/{device}/tags", request -> changeTags(request, true));
        router.add("DELETE", "device/{device}/tags", request -> changeTags(request, false));
        router.add("GET", "devices/{device_id}/media", this::media);
        router.add("GET", "devices/{device_id}/media/file/{filename}", this::mediaFile);
        router.add("DELETE", "devices/{device_id}/media/{filename}", this::deleteMedia);
        router.add("GET", "devices/{id}/image", this::image);
        router.add("POST", "beacons", this::addBeacon);
        router.add("GET", "beacons/create", this::beaconCreateData);
        router.add("PUT,POST", "beacons/{id}", this::updateBeacon);
        router.add("GET", "beacons/{id}/edit", this::beaconEditData);
    }

    /**
     * Data used to describe the objects of one request.
     */
    final class Lookup {
        private final GpswoxFormat format;
        private final Map<Long, Group> groups = new HashMap<>();
        private final Map<String, Driver> drivers = new HashMap<>();
        private final Map<Long, List<Attribute>> sensors = new HashMap<>();
        private final Map<Long, List<Maintenance>> services = new HashMap<>();
        private final Set<Long> hidden = new HashSet<>();

        Lookup(GpswoxRequest request, Collection<Device> devices) throws StorageException {
            format = format(request);
            long userId = request.getUserId();
            for (Group group : userObjects(userId, Group.class)) {
                groups.put(group.getId(), group);
            }
            for (Driver driver : userObjects(userId, Driver.class)) {
                drivers.put(driver.getUniqueId(), driver);
            }
            Set<Long> deviceIds = new HashSet<>();
            devices.forEach(device -> deviceIds.add(device.getId()));
            Map<Long, Attribute> attributes = new HashMap<>();
            for (Attribute attribute : userObjects(userId, Attribute.class)) {
                attributes.put(attribute.getId(), attribute);
            }
            for (Permission link : storage.getPermissions(
                    List.of(new Permission(Device.class, 0, Attribute.class, 0)))) {
                Attribute attribute = attributes.get(link.getPropertyId());
                if (attribute != null && deviceIds.contains(link.getOwnerId())) {
                    sensors.computeIfAbsent(link.getOwnerId(), key -> new ArrayList<>()).add(attribute);
                }
            }
            Map<Long, Maintenance> maintenances = new HashMap<>();
            for (Maintenance maintenance : userObjects(userId, Maintenance.class)) {
                maintenances.put(maintenance.getId(), maintenance);
            }
            for (Permission link : storage.getPermissions(
                    List.of(new Permission(Device.class, 0, Maintenance.class, 0)))) {
                Maintenance maintenance = maintenances.get(link.getPropertyId());
                if (maintenance != null && deviceIds.contains(link.getOwnerId())) {
                    services.computeIfAbsent(link.getOwnerId(), key -> new ArrayList<>()).add(maintenance);
                }
            }
            hidden.addAll(hiddenDevices(user(request)));
        }

        GpswoxFormat getFormat() {
            return format;
        }
    }

    static Set<Long> hiddenDevices(User user) {
        Set<Long> result = new HashSet<>();
        String value = user.getString(HIDDEN_ATTRIBUTE);
        if (value != null) {
            for (String item : value.split(",")) {
                if (item.matches("\\d+")) {
                    result.add(Long.parseLong(item));
                }
            }
        }
        return result;
    }

    Lookup lookup(GpswoxRequest request, Collection<Device> devices) throws StorageException {
        return new Lookup(request, devices);
    }

    /**
     * Motion state as GPSWOX names it: online (moving), engine (idle), ack (stopped) or offline.
     */
    public static String onlineState(Device device, Position position) {
        if (position == null || !Device.STATUS_ONLINE.equals(device.getStatus())) {
            return "offline";
        }
        boolean moving = position.hasAttribute(Position.KEY_MOTION)
                ? position.getBoolean(Position.KEY_MOTION) : position.getSpeed() > 0;
        if (moving) {
            return "online";
        }
        return position.getBoolean(Position.KEY_IGNITION) ? "engine" : "ack";
    }

    static Map<String, Object> iconColors(Device device) {
        Map<String, Object> colors = new LinkedHashMap<>();
        String[] names = {"moving", "stopped", "offline", "engine"};
        for (int i = 0; i < COLOR_ATTRIBUTES.length; i++) {
            String color = device.getString(COLOR_ATTRIBUTES[i][1], COLOR_ATTRIBUTES[i][2]);
            colors.put(names[i], COLORS.contains(color) ? color : COLOR_ATTRIBUTES[i][2]);
        }
        return colors;
    }

    static int iconId(Device device) {
        int index = ICONS.indexOf(device.getCategory() != null ? device.getCategory() : "default");
        return index >= 0 ? index + 1 : 1;
    }

    static Map<String, Object> icon(int id) {
        String name = ICONS.get(Math.max(0, Math.min(ICONS.size() - 1, id - 1)));
        return map("id", id, "user_id", null, "type", "icon", "order", id, "width", 32, "height", 32,
                "path", "images/icons/" + name + ".svg", "by_status", 1, "title", name);
    }

    private static String dateAttribute(Device device, String key) {
        String value = device.getString(key);
        return value != null && !value.isEmpty() ? value : "0000-00-00";
    }

    private static double speedAttribute(Device device, String key, double defaultValue) {
        return device.hasAttribute(key)
                ? GpswoxFormat.round(device.getDouble(key) * KNOTS_TO_KMH, 0) : defaultValue;
    }

    /**
     * Settings of the object, as {@code device_data} in object lists and {@code item} in edit forms.
     */
    public Map<String, Object> deviceData(Device device, GpswoxFormat format, boolean visible) {
        String timezone = device.getString("decoder.timezone");
        int timezoneId = timezone != null ? AccountApi.timezoneId(timezone) : 0;
        return map(
                "id", device.getId(),
                "user_id", null,
                "current_driver_id", null,
                "timezone_id", timezoneId > 0 ? timezoneId : null,
                "traccar_device_id", device.getId(),
                "icon_id", iconId(device),
                "icon_colors", iconColors(device),
                "active", device.getDisabled() ? 0 : 1,
                "deleted", 0,
                "kind", device.getBoolean("beacon") ? 1 : 0,
                "name", device.getName(),
                "imei", device.getUniqueId(),
                "fuel_measurement_id", device.getString("fuelMeasurement", "1"),
                "fuel_quantity", device.getDouble("fuelRate"),
                "fuel_price", device.getDouble("fuelCost"),
                "fuel_type", device.getString("fuelType"),
                "fuel_emissions", device.getDouble("fuelEmissions"),
                "sim_number", text(device.getPhone()),
                "msisdn", null,
                "device_model", text(device.getModel()),
                "plate_number", device.getString("plateNumber", ""),
                "vin", device.getString("vin", ""),
                "registration_number", device.getString("registrationNumber", ""),
                "object_owner", text(device.getContact()),
                "additional_notes", device.getString("notes", ""),
                "expiration_date", device.getExpirationTime() != null ? format.date(device.getExpirationTime()) : null,
                "sim_expiration_date", dateAttribute(device, "simExpirationDate"),
                "sim_activation_date", dateAttribute(device, "simActivationDate"),
                "installation_date", dateAttribute(device, "installationDate"),
                "tail_color", device.getString("web.reportColor", "#33cc33"),
                "tail_length", device.getInteger("tailLength", 5),
                "engine_hours", device.getString("engineHoursSource", "gps"),
                "detect_engine", device.getString("detectEngine", "gps"),
                "detect_speed", device.getString("detectSpeed", "gps"),
                "detect_distance", device.getString("detectDistance", "gps"),
                "min_moving_speed", speedAttribute(device, "event.motion.speedThreshold", 6),
                "max_speed", device.hasAttribute("filter.maxSpeed")
                        ? speedAttribute(device, "filter.maxSpeed", 0) : null,
                "min_fuel_fillings", device.getDouble("fuelIncreaseThreshold"),
                "min_fuel_thefts", device.getDouble("fuelDropThreshold"),
                "snap_to_road", 0,
                "gprs_templates_only", device.getBoolean("savedCommandsOnly") ? 1 : 0,
                "group_id", device.getGroupId() > 0 ? device.getGroupId() : null,
                "icon_type", device.getString("iconType", "icon"),
                "tags", recordApi.deviceTagIds(device),
                "created_at", null,
                "updated_at", format.dateTime(device.getLastUpdate()),
                "pivot", map("device_id", device.getId(),
                        "group_id", device.getGroupId() > 0 ? device.getGroupId() : null,
                        "active", visible ? 1 : 0, "timezone_id", null));
    }

    private List<Map<String, Object>> sensorValues(Lookup lookup, Device device, Position position) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Attribute sensor : lookup.sensors.getOrDefault(device.getId(), List.of())) {
            Object raw = position != null ? position.getAttributes().get(sensor.getAttribute()) : null;
            result.add(map(
                    "id", sensor.getId(),
                    "type", SensorApi.sensorType(sensor),
                    "name", SensorApi.sensorName(sensor),
                    "show_in_popup", 1,
                    "value", raw != null ? SensorApi.formatValue(sensor, raw) : "-",
                    "val", raw,
                    "scale_value", null,
                    "unit", SensorApi.sensorUnit(sensor)));
        }
        return result;
    }

    private List<Map<String, Object>> serviceValues(Lookup lookup, Device device, Position position) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Maintenance maintenance : lookup.services.getOrDefault(device.getId(), List.of())) {
            Map<String, Object> state = ServiceApi.state(maintenance, position, lookup.format);
            result.add(map(
                    "id", maintenance.getId(),
                    "name", maintenance.getName(),
                    "value", state.get("expires"),
                    "expiring", state.get("expiring"),
                    "expired", state.get("expired")));
        }
        return result;
    }

    private static List<Map<String, Object>> tail(Collection<CompactPosition> positions, int length) {
        List<CompactPosition> list = new ArrayList<>(positions);
        List<Map<String, Object>> result = new ArrayList<>();
        for (int i = Math.max(0, list.size() - length); i < list.size(); i++) {
            CompactPosition point = list.get(i);
            result.add(map("lat", String.valueOf(point.latitude()), "lng", String.valueOf(point.longitude())));
        }
        return result;
    }

    /**
     * One object of {@code get_devices}: live position, status, sensors, services and settings.
     */
    public Map<String, Object> deviceItem(Lookup lookup, Device device, Position position) {
        GpswoxFormat format = lookup.format;
        String state = onlineState(device, position);
        Map<String, Object> colors = iconColors(device);
        String color = switch (state) {
            case "online" -> (String) colors.get("moving");
            case "engine" -> (String) colors.get("engine");
            case "ack" -> (String) colors.get("stopped");
            default -> (String) colors.get("offline");
        };
        String driverName = "-";
        Map<String, Object> driverData = null;
        if (position != null && position.hasAttribute(Position.KEY_DRIVER_UNIQUE_ID)) {
            Driver driver = lookup.drivers.get(position.getString(Position.KEY_DRIVER_UNIQUE_ID));
            if (driver != null) {
                driverName = driver.getName();
                driverData = DriverApi.driverItem(driver, format);
            }
        }
        long stopSeconds = 0;
        if (!"online".equals(state) && device.getMotionTime() != null && !device.getMotionState()) {
            stopSeconds = Math.max(0, (System.currentTimeMillis() - device.getMotionTime().getTime()) / 1000);
        }
        boolean visible = !lookup.hidden.contains(device.getId());
        Object ignition = position != null && position.hasAttribute(Position.KEY_IGNITION)
                ? position.getBoolean(Position.KEY_IGNITION) : null;
        int tailLength = Math.max(0, Math.min(10, device.getInteger("tailLength", 5)));
        Map<String, Object> item = map(
                "id", device.getId(),
                "alarm", position != null && position.hasAttribute(Position.KEY_ALARM) ? 1 : 0,
                "name", device.getName(),
                "online", state,
                "time", position != null ? format.dateTime(position.getFixTime()) : "Not connected",
                "timestamp", position != null ? GpswoxFormat.timestamp(position.getFixTime()) : 0,
                "acktimestamp", position != null ? GpswoxFormat.timestamp(position.getServerTime()) : 0,
                "lat", position != null ? position.getLatitude() : 0,
                "lng", position != null ? position.getLongitude() : 0,
                "course", position != null ? Math.round(position.getCourse()) : 0,
                "speed", position != null ? format.speed(position.getSpeed()) : 0,
                "altitude", position != null ? format.altitude(position.getAltitude()) : 0,
                "icon_type", device.getString("iconType", "icon"),
                "icon_color", color,
                "icon_colors", colors,
                "icon", icon(iconId(device)),
                "power", position != null && position.hasAttribute(Position.KEY_POWER)
                        ? position.getDouble(Position.KEY_POWER) : "-",
                "address", position != null && position.getAddress() != null ? position.getAddress() : "-",
                "protocol", position != null ? position.getProtocol() : "-",
                "driver", driverName,
                "driver_data", driverData,
                "sensors", sensorValues(lookup, device, position),
                "services", serviceValues(lookup, device, position),
                "tail", tail(cacheManager.getPositions(device.getId()), tailLength),
                "distance_unit_hour", format.speedUnit(),
                "unit_of_distance", format.distanceUnit(),
                "unit_of_altitude", format.altitudeUnit(),
                "unit_of_capacity", format.capacityUnit(),
                "stop_duration", GpswoxFormat.duration(stopSeconds),
                "stop_duration_sec", stopSeconds,
                "moved_timestamp", device.getMotionTime() != null ? GpswoxFormat.timestamp(device.getMotionTime()) : 0,
                "engine_status", ignition,
                "detect_engine", device.getString("detectEngine", "gps"),
                "engine_hours", device.getString("engineHoursSource", "gps"),
                "total_distance", position != null
                        ? format.distance(position.getDouble(Position.KEY_TOTAL_DISTANCE)) : 0,
                "inaccuracy", position != null && position.getAccuracy() > 0 ? position.getAccuracy() : null,
                "sim_number", text(device.getPhone()),
                "status", device.getStatus(),
                "group_id", device.getGroupId() > 0 ? device.getGroupId() : 0,
                "visible", visible);
        item.put("device_data", deviceData(device, format, visible));
        return item;
    }

    private static boolean matches(String value, String filter) {
        return filter == null || filter.isEmpty()
                || value != null && value.toLowerCase(Locale.ROOT).contains(filter.toLowerCase(Locale.ROOT));
    }

    private static String filterValue(GpswoxParams params, String key) {
        String value = params.getString(key);
        if (value == null || value.isEmpty()) {
            value = params.getMap("filters").getString(key);
        }
        return value;
    }

    private List<Device> filteredDevices(GpswoxRequest request, Map<Long, Position> positions)
            throws StorageException {
        GpswoxParams params = request.getParams();
        String search = params.getString("s", params.getString("search"));
        List<Long> ids = params.getIds("id");
        if (ids.isEmpty()) {
            ids = params.getMap("filters").getIds("id");
        }
        String imei = filterValue(params, "imei");
        String sim = filterValue(params, "sim_number");
        String vin = filterValue(params, "vin");
        String plate = filterValue(params, "plate_number");
        String registration = filterValue(params, "registration_number");
        String owner = filterValue(params, "object_owner");
        String model = filterValue(params, "device_model");
        String group = filterValue(params, "group_id");
        String status = filterValue(params, "status");
        boolean onlineOnly = params.getBoolean("online", false) || params.getMap("filters").getBoolean("online", false);
        boolean offlineOnly = params.getBoolean("offline", false)
                || params.getMap("filters").getBoolean("offline", false);
        List<Device> result = new ArrayList<>();
        for (Device device : devices(request)) {
            if (!ids.isEmpty() && !ids.contains(device.getId())) {
                continue;
            }
            Position position = positions.get(device.getId());
            String state = onlineState(device, position);
            boolean keep = (search == null || search.isEmpty() || matches(device.getName(), search)
                    || matches(device.getUniqueId(), search) || matches(device.getString("plateNumber"), search))
                    && matches(device.getUniqueId(), imei) && matches(device.getPhone(), sim)
                    && matches(device.getString("vin"), vin) && matches(device.getString("plateNumber"), plate)
                    && matches(device.getString("registrationNumber"), registration)
                    && matches(device.getContact(), owner) && matches(device.getModel(), model)
                    && (group == null || group.isEmpty() || group.equals(String.valueOf(device.getGroupId())))
                    && (status == null || status.isEmpty() || status.equals(state)
                    || status.equals(device.getStatus()))
                    && (!onlineOnly || !"offline".equals(state)) && (!offlineOnly || "offline".equals(state));
            if (keep) {
                result.add(device);
            }
        }
        return result;
    }

    private Object getDevices(GpswoxRequest request) throws Exception {
        Map<Long, Position> positions = latestPositions(request.getUserId());
        List<Device> devices = filteredDevices(request, positions);
        GpswoxParams params = request.getParams();
        if (params.has("limit") || params.has("page")) {
            Map<String, Object> page = paginated(devices, params, 50, "/api/get_devices");
            @SuppressWarnings("unchecked")
            List<Device> pageDevices = (List<Device>) page.get("data");
            Lookup lookup = lookup(request, pageDevices);
            List<Map<String, Object>> items = new ArrayList<>();
            for (Device device : pageDevices) {
                items.add(deviceItem(lookup, device, positions.get(device.getId())));
            }
            page.put("data", items);
            return page;
        }
        Lookup lookup = lookup(request, devices);
        Map<Long, List<Map<String, Object>>> grouped = new LinkedHashMap<>();
        for (Device device : devices) {
            long groupId = lookup.groups.containsKey(device.getGroupId()) ? device.getGroupId() : 0;
            grouped.computeIfAbsent(groupId, key -> new ArrayList<>())
                    .add(deviceItem(lookup, device, positions.get(device.getId())));
        }
        List<Map<String, Object>> result = new ArrayList<>();
        List<Long> groupIds = new ArrayList<>(grouped.keySet());
        groupIds.sort(Comparator.comparing(id -> id == 0 ? "" : lookup.groups.get(id).getName()));
        for (long groupId : groupIds) {
            Group group = lookup.groups.get(groupId);
            result.add(map(
                    "id", groupId,
                    "title", group != null ? group.getName() : "Ungrouped",
                    "open", group == null || group.getBoolean("open") || !group.hasAttribute("open") ? 1 : 0,
                    "items", grouped.get(groupId)));
        }
        return result;
    }

    private Object getDevicesLatest(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        long since = params.getLong("time", 0);
        long now = System.currentTimeMillis() / 1000;
        Map<Long, Position> positions = latestPositions(request.getUserId());
        List<Device> changed = new ArrayList<>();
        for (Device device : filteredDevices(request, positions)) {
            Position position = positions.get(device.getId());
            long updated = Math.max(
                    position != null ? GpswoxFormat.timestamp(position.getServerTime()) : 0,
                    GpswoxFormat.timestamp(device.getLastUpdate()));
            if (since <= 0 || updated >= since) {
                changed.add(device);
            }
        }
        Lookup lookup = lookup(request, changed);
        List<Map<String, Object>> items = new ArrayList<>();
        for (Device device : changed) {
            items.add(deviceItem(lookup, device, positions.get(device.getId())));
        }
        List<Map<String, Object>> events = new ArrayList<>();
        if (since > 0 && !changed.isEmpty()) {
            Date from = new Date(Math.max(since * 1000, System.currentTimeMillis() - OFFLINE_EVENTS_WINDOW));
            for (Device device : changed) {
                for (Event event : storage.getObjects(Event.class, new Request(
                        new Columns.All(),
                        new Condition.And(
                                new Condition.Equals("deviceId", device.getId()),
                                new Condition.Compare("eventTime", ">=", from)),
                        new Order("eventTime")))) {
                    events.add(EventApi.eventItem(event, null, device, lookup.format, request.getUserId()));
                }
            }
        }
        return map("items", items, "events", events, "time", now, "version", 3);
    }

    private Object lookup(GpswoxRequest request) throws Exception {
        Map<Long, Position> positions = latestPositions(request.getUserId());
        List<Device> devices = filteredDevices(request, positions);
        GpswoxParams params = request.getParams();
        int perPage = Math.max(1, Math.min(1000, params.getInteger("limit", 25)));
        int page = Math.max(1, params.getInteger("page", 1));
        List<Map<String, Object>> data = new ArrayList<>();
        Set<Long> hidden = hiddenDevices(user(request));
        for (Device device : page(devices, perPage, page)) {
            data.add(map(
                    "id", device.getId(),
                    "active", !device.getDisabled(),
                    "visible", !hidden.contains(device.getId()),
                    "name", device.getName(),
                    "imei", device.getUniqueId(),
                    "sim_number", device.getPhone(),
                    "device_model", device.getModel(),
                    "plate_number", device.getString("plateNumber"),
                    "vin", device.getString("vin"),
                    "registration_number", device.getString("registrationNumber"),
                    "object_owner", device.getContact(),
                    "additional_notes", device.getString("notes"),
                    "protocol", positions.containsKey(device.getId())
                            ? positions.get(device.getId()).getProtocol() : null,
                    "expiration_date", device.getExpirationTime() != null
                            ? format(request).dateTime(device.getExpirationTime()) : null));
        }
        return ok("data", data, "pagination", pagination(devices.size(), perPage, page, "/api/devices"));
    }

    private List<Map<String, Object>> groupOptions(GpswoxRequest request) throws StorageException {
        List<Map<String, Object>> result = new ArrayList<>();
        result.add(option(0, "Ungrouped"));
        for (Group group : userObjects(request.getUserId(), Group.class)) {
            result.add(option(group.getId(), group.getName()));
        }
        return result;
    }

    private List<Map<String, Object>> userOptions(GpswoxRequest request) throws StorageException {
        List<Map<String, Object>> result = new ArrayList<>();
        User current = user(request);
        if (current.getAdministrator()) {
            for (User user : storage.getObjects(User.class, new Request(new Columns.All(), new Order("email")))) {
                if (!user.getTemporary()) {
                    result.add(map("id", user.getId(), "value", user.getEmail(), "title", user.getEmail()));
                }
            }
        } else if (current.getManager()) {
            result.add(map("id", current.getId(), "value", current.getEmail(), "title", current.getEmail()));
            for (User user : storage.getObjects(User.class, new Request(new Columns.All(),
                    new Condition.Permission(User.class, current.getId(), ManagedUser.class)
                            .excludeGroups()))) {
                result.add(map("id", user.getId(), "value", user.getEmail(), "title", user.getEmail()));
            }
        } else {
            result.add(map("id", current.getId(), "value", current.getEmail(), "title", current.getEmail()));
        }
        return result;
    }

    private Map<String, Object> formData(GpswoxRequest request) throws StorageException {
        List<Map<String, Object>> icons = new ArrayList<>();
        for (int i = 1; i <= ICONS.size(); i++) {
            icons.add(icon(i));
        }
        List<Map<String, Object>> colors = new ArrayList<>();
        for (String color : COLORS) {
            colors.add(option(color, color.substring(0, 1).toUpperCase(Locale.ROOT) + color.substring(1)));
        }
        List<Map<String, Object>> fuelMeasurements = List.of(
                option(1, "l/100km"), option(2, "MPG"), option(3, "kWh/100km"), option(4, "l/h"));
        return map(
                "device_groups", groupOptions(request),
                "sensor_groups", List.of(),
                "device_fuel_measurements", fuelMeasurements,
                "device_fuel_measurements_select", fuelMeasurements,
                "device_icons", icons,
                "device_icons_grouped", map("icon", icons),
                "icons_type", List.of(option("arrow", "Arrow"), option("rotating", "Rotating icon"),
                        option("icon", "Icon")),
                "device_icon_colors", colors,
                "users", userOptions(request),
                "timezones", AccountApi.timezoneOptions(),
                "expiration_date_select", List.of(option(0, "No"), option(1, "Yes")),
                "fuel_types", List.of(option("petrol", "Petrol"), option("diesel", "Diesel"), option("gas", "Gas"),
                        option("electric", "Electric")),
                "fuel_detect_sec_after_stop_options", List.of(option(0, "0"), option(60, "60"), option(120, "120"),
                        option(300, "300")),
                "device_configs", List.of(),
                "apn_configs", List.of(),
                "device_types", List.of(),
                "models", List.of(),
                "departments", List.of());
    }

    private Object addDeviceData(GpswoxRequest request) throws Exception {
        Map<String, Object> result = formData(request);
        Device defaults = new Device();
        defaults.setName("");
        defaults.setUniqueId("");
        result.put("item", deviceData(defaults, format(request), true));
        result.put("status", 1);
        return result;
    }

    private void setText(Device device, GpswoxParams params, String field, String attribute) {
        if (params.contains(field)) {
            String value = params.getString(field);
            if (value == null || value.isEmpty() || value.startsWith("0000-00-00")) {
                device.getAttributes().remove(attribute);
            } else {
                device.getAttributes().put(attribute, value);
            }
        }
    }

    private void setNumber(Device device, GpswoxParams params, String field, String attribute) {
        if (params.contains(field)) {
            Double value = params.getDouble(field);
            if (value == null) {
                device.getAttributes().remove(attribute);
            } else {
                device.getAttributes().put(attribute, value);
            }
        }
    }

    /**
     * Applies the GPSWOX object fields to the Traccar device and its attributes.
     */
    void applyFields(GpswoxRequest request, Device device, GpswoxParams params) throws StorageException {
        User user = user(request);
        GpswoxFormat format = format(request);
        if (params.contains("name")) {
            device.setName(params.getString("name"));
        }
        if (params.contains("imei")) {
            device.setUniqueId(params.getString("imei"));
        }
        if (params.contains("sim_number") || params.contains("msisdn")) {
            device.setPhone(blankToNull(params.getString("sim_number", params.getString("msisdn"))));
        }
        if (params.contains("device_model")) {
            device.setModel(blankToNull(params.getString("device_model")));
        }
        if (params.contains("object_owner")) {
            device.setContact(blankToNull(params.getString("object_owner")));
        }
        if (params.contains("group_id")) {
            device.setGroupId(params.getLong("group_id", 0));
        }
        if (params.contains("icon_id")) {
            int iconId = params.getInteger("icon_id", 1);
            device.setCategory(iconId > 1 && iconId <= ICONS.size() ? ICONS.get(iconId - 1) : null);
        }
        String iconType = params.getString("device_icons_type", params.getString("icon_type"));
        if (iconType != null && List.of("arrow", "rotating", "icon").contains(iconType)) {
            device.getAttributes().put("iconType", iconType);
        }
        for (String[] color : COLOR_ATTRIBUTES) {
            String value = params.getString(color[0]);
            if (value != null && COLORS.contains(value)) {
                device.getAttributes().put(color[1], value);
            }
        }
        for (String[] field : TEXT_ATTRIBUTES) {
            setText(device, params, field[0], field[1]);
        }
        for (String[] field : NUMBER_ATTRIBUTES) {
            setNumber(device, params, field[0], field[1]);
        }
        if (params.contains("tail_color")) {
            String color = params.getString("tail_color");
            if (color != null && color.matches("#[0-9a-fA-F]{6}")) {
                device.getAttributes().put("web.reportColor", color.toUpperCase(Locale.ROOT));
            } else {
                device.getAttributes().remove("web.reportColor");
            }
        }
        if (params.contains("tail_length")) {
            Long length = params.getLong("tail_length");
            if (length != null) {
                device.getAttributes().put("tailLength", Math.max(0, Math.min(10, length)));
            }
        }
        if (params.contains("max_speed")) {
            Double speed = params.getDouble("max_speed");
            if (speed != null && speed > 0) {
                device.getAttributes().put("filter.maxSpeed", Math.max(1, Math.round(format.speedToKnots(speed))));
            } else {
                device.getAttributes().remove("filter.maxSpeed");
            }
        }
        if (params.contains("min_moving_speed")) {
            Double speed = params.getDouble("min_moving_speed");
            if (speed != null && speed >= 0) {
                device.getAttributes().put("event.motion.speedThreshold",
                        Math.round(format.speedToKnots(speed) * 10000) / 10000.0);
            } else {
                device.getAttributes().remove("event.motion.speedThreshold");
            }
        }
        if (params.contains("timezone_id")) {
            String timezone = params.getString("timezone_id");
            if (timezone == null || timezone.isEmpty() || timezone.equals("0")) {
                device.getAttributes().remove("decoder.timezone");
            } else {
                device.getAttributes().put("decoder.timezone", AccountApi.resolveTimezone(timezone));
            }
        }
        if (params.contains("gprs_templates_only")) {
            if (params.getBoolean("gprs_templates_only", false)) {
                device.getAttributes().put("savedCommandsOnly", true);
            } else {
                device.getAttributes().remove("savedCommandsOnly");
            }
        }
        boolean expirationChange = params.contains("expiration_date")
                && (!params.contains("enable_expiration_date") || params.getBoolean("enable_expiration_date", true));
        if (params.contains("enable_expiration_date") && !params.getBoolean("enable_expiration_date", false)) {
            requireManager(user);
            device.setExpirationTime(null);
        } else if (expirationChange) {
            requireManager(user);
            Date date = params.getStoredDate("expiration_date", format.getZone());
            device.setExpirationTime(date != null ? new Date(date.getTime() + 86399000L) : null);
        }
        if (params.contains("tags")) {
            device.getAttributes().put("tags", recordApi.validTagIds(request, params.getIds("tags")));
        }
    }

    private static void requireManager(User user) {
        if (!user.getAdministrator() && !user.getManager()) {
            throw GpswoxException.forbidden("Only managers can change the expiration date.");
        }
    }

    private void validate(Device device, long id) throws StorageException {
        if (device.getName() == null || device.getName().isEmpty()) {
            throw GpswoxException.required("name");
        }
        if (device.getUniqueId() == null || device.getUniqueId().isEmpty()) {
            throw GpswoxException.required("imei");
        }
        Device existing = storage.getObject(Device.class, new Request(
                new Columns.Include("id"), new Condition.Equals("uniqueId", device.getUniqueId())));
        if (existing != null && existing.getId() != id) {
            throw GpswoxException.validation("imei", "The imei has already been taken.");
        }
    }

    private void assignUser(GpswoxRequest request, Device device) throws Exception {
        long userId = request.getParams().getLong("user_id", 0);
        if (userId > 0 && userId != request.getUserId()) {
            permissionsService().checkUser(request.getUserId(), userId);
            link(request, User.class, userId, Device.class, device.getId());
        }
    }

    Device createDevice(GpswoxRequest request, GpswoxParams params, boolean beacon) throws Exception {
        Device device = new Device();
        device.setName("");
        applyFields(request, device, params);
        if (beacon) {
            device.getAttributes().put("beacon", true);
        }
        if (!params.contains("min_moving_speed")) {
            device.getAttributes().put("event.motion.speedThreshold",
                    Math.round(format(request).speedToKnots(6) * 10000) / 10000.0);
        }
        validate(device, 0);
        if (params.contains("active") && !params.getBoolean("active", true)) {
            requireManager(user(request));
            device.setDisabled(true);
        }
        create(request, device);
        assignUser(request, device);
        return device;
    }

    private Object addDevice(GpswoxRequest request) throws Exception {
        Device device = createDevice(request, request.getParams(), false);
        return ok("id", device.getId(), "device_id", device.getId());
    }

    private Device requestDevice(GpswoxRequest request) throws StorageException {
        GpswoxParams params = request.getParams();
        Long id = params.getLong("device_id");
        if (id == null) {
            id = params.getLong("id");
        }
        return requireObject(request, Device.class, id, "device_id");
    }

    private Object editDeviceData(GpswoxRequest request) throws Exception {
        Device device = requestDevice(request);
        GpswoxFormat format = format(request);
        Map<String, Object> result = formData(request);
        Position position = latestPosition(device);
        Lookup lookup = lookup(request, List.of(device));
        result.put("device_id", device.getId());
        result.put("item", deviceData(device, format, !lookup.hidden.contains(device.getId())));
        result.put("sensors", sensorValues(lookup, device, position));
        result.put("services", serviceValues(lookup, device, position));
        result.put("device_cameras", List.of());
        result.put("engine_hours", device.getString("engineHoursSource", "gps"));
        result.put("detect_engine", device.getString("detectEngine", "gps"));
        result.put("detect_distance", device.getString("detectDistance", "gps"));
        result.put("detect_speed", device.getString("detectSpeed", "gps"));
        result.put("timezone_id", deviceData(device, format, true).get("timezone_id"));
        result.put("group_id", device.getGroupId() > 0 ? device.getGroupId() : null);
        List<Long> users = ownerIds(User.class, Device.class, device.getId());
        result.put("sel_users", users);
        result.put("status", 1);
        return result;
    }

    private Object editDevice(GpswoxRequest request) throws Exception {
        Device device = requestDevice(request);
        GpswoxParams params = request.getParams();
        applyFields(request, device, params);
        validate(device, device.getId());
        if (params.contains("active")) {
            boolean disabled = !params.getBoolean("active", true);
            if (disabled != device.getDisabled()) {
                requireManager(user(request));
                device.setDisabled(disabled);
            }
        }
        update(request, device);
        assignUser(request, device);
        return ok();
    }

    private Object destroyDevice(GpswoxRequest request) throws Exception {
        Device device = requestDevice(request);
        remove(request, Device.class, device.getId());
        return ok();
    }

    private Object changeActive(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        boolean active = params.getBoolean("active", true);
        Set<Long> ids = new HashSet<>(params.getIds("id"));
        List<Long> groups = params.getIds("group_id");
        boolean groupZero = "0".equals(params.getString("group_id"));
        List<Device> devices = devices(request);
        if (!groups.isEmpty() || groupZero) {
            for (Device device : devices) {
                if (groups.contains(device.getGroupId()) || groupZero && device.getGroupId() == 0) {
                    ids.add(device.getId());
                }
            }
        }
        if (ids.isEmpty() && params.getString("id") == null && groups.isEmpty() && !groupZero) {
            devices.forEach(device -> ids.add(device.getId()));
        }
        Set<Long> accessible = new HashSet<>();
        devices.forEach(device -> accessible.add(device.getId()));
        User after = getObject(User.class, request.getUserId());
        Set<Long> hidden = hiddenDevices(after);
        for (long id : ids) {
            if (!accessible.contains(id)) {
                throw GpswoxException.forbidden("Device access denied");
            }
            if (active) {
                hidden.remove(id);
            } else {
                hidden.add(id);
            }
        }
        hidden.retainAll(accessible);
        if (hidden.isEmpty()) {
            after.getAttributes().remove(HIDDEN_ATTRIBUTE);
        } else {
            List<String> values = new ArrayList<>();
            hidden.stream().sorted().forEach(id -> values.add(String.valueOf(id)));
            after.getAttributes().put(HIDDEN_ATTRIBUTE, String.join(",", values));
        }
        // Map visibility is a personal preference, allowed for read-only users as well
        storage.updateObject(after, new Request(
                new Columns.Include("attributes"), new Condition.Equals("id", after.getId())));
        cacheManager.invalidateObject(true, User.class, after.getId(), ObjectOperation.UPDATE);
        return ok("ids", ids, "active", active ? 1 : 0);
    }

    private Object detachDevice(GpswoxRequest request) throws Exception {
        Device device = requestDevice(request);
        if (ownerIds(User.class, Device.class, device.getId()).contains(request.getUserId())) {
            unlink(request, User.class, request.getUserId(), Device.class, device.getId());
        } else {
            throw GpswoxException.badRequest("The object is not linked to this user directly.");
        }
        return ok();
    }

    private Object setDisabled(GpswoxRequest request, boolean disabled) throws Exception {
        Device device = requestDevice(request);
        requireManager(user(request));
        device.setDisabled(disabled);
        update(request, device);
        return ok();
    }

    private Object stopTime(GpswoxRequest request) throws Exception {
        Device device = requestDevice(request);
        Position position = latestPosition(device);
        long seconds = 0;
        if (position != null && !"online".equals(onlineState(device, position))
                && device.getMotionTime() != null && !device.getMotionState()) {
            seconds = Math.max(0, (System.currentTimeMillis() - device.getMotionTime().getTime()) / 1000);
        }
        return map("status", 1, "time", seconds, "duration", GpswoxFormat.duration(seconds));
    }

    static Map<String, Object> groupItem(long userId, long id, String title, boolean open) {
        return map("id", id, "user_id", userId, "title", title, "open", open);
    }

    private Object groups(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        String search = params.getString("search_phrase");
        List<Map<String, Object>> items = new ArrayList<>();
        for (Group group : userObjects(request.getUserId(), Group.class)) {
            if (matches(group.getName(), search)) {
                items.add(groupItem(request.getUserId(), group.getId(), group.getName(),
                        !group.hasAttribute("open") || group.getBoolean("open")));
            }
        }
        String sort = params.getString("sort", params.getMap("sorting").getString("sort", "asc"));
        items.sort(Comparator.comparing(item -> String.valueOf(item.get("title")).toLowerCase(Locale.ROOT)));
        if ("desc".equalsIgnoreCase(sort)) {
            Collections.reverse(items);
        }
        return listWithPagination(items, params, "/api/devices_groups");
    }

    /**
     * Group lists of the API are an object with numbered items and a pagination entry.
     */
    static Map<String, Object> listWithPagination(List<Map<String, Object>> items, GpswoxParams params, String url) {
        int perPage = Math.max(1, Math.min(1000, params.getInteger("limit", 50)));
        int page = Math.max(1, params.getInteger("page", 1));
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> pageItems = page(items, perPage, page);
        for (int i = 0; i < pageItems.size(); i++) {
            result.put(String.valueOf(i), pageItems.get(i));
        }
        result.put("pagination", pagination(items.size(), perPage, page, url));
        return result;
    }

    private void applyGroupDevices(GpswoxRequest request, long groupId, GpswoxParams params) throws Exception {
        if (!params.contains("devices")) {
            return;
        }
        Set<Long> wanted = new HashSet<>(params.getIds("devices"));
        for (Device device : devices(request)) {
            boolean member = device.getGroupId() == groupId;
            if (wanted.contains(device.getId()) != member) {
                device.setGroupId(member ? 0 : groupId);
                update(request, device);
            }
        }
    }

    private Object storeGroup(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        String title = params.getString("title");
        if (title == null || title.isEmpty()) {
            throw GpswoxException.required("title");
        }
        Group group = new Group();
        group.setName(title);
        group.getAttributes().put("open", params.getBoolean("open", true));
        create(request, group);
        applyGroupDevices(request, group.getId(), params);
        return ok("id", group.getId());
    }

    private Object updateGroup(GpswoxRequest request) throws Exception {
        Group group = requireObject(request, Group.class, request.getPathId("id"), "id");
        GpswoxParams params = request.getParams();
        if (params.has("title")) {
            group.setName(params.getString("title"));
        }
        if (params.contains("open")) {
            group.getAttributes().put("open", params.getBoolean("open", true));
        }
        update(request, group);
        applyGroupDevices(request, group.getId(), params);
        return ok("id", group.getId());
    }

    private Object destroyGroup(GpswoxRequest request) throws Exception {
        Group group = requireObject(request, Group.class, request.getPathId("id"), "id");
        for (Device device : devices(request)) {
            if (device.getGroupId() == group.getId()) {
                device.setGroupId(0);
                update(request, device);
            }
        }
        remove(request, Group.class, group.getId());
        return ok();
    }

    private Object changeTags(GpswoxRequest request, boolean attach) throws Exception {
        Device device = requireObject(request, Device.class, request.getPathId("device"), "device");
        List<Long> tagIds = request.getParams().getIds("tag_id");
        if (tagIds.isEmpty()) {
            throw GpswoxException.required("tag_id");
        }
        List<Long> current = new ArrayList<>(recordApi.deviceTagIds(device));
        if (attach) {
            for (long id : recordApi.validTagIds(request, tagIds)) {
                if (!current.contains(id)) {
                    current.add(id);
                }
            }
        } else {
            current.removeAll(tagIds);
        }
        device.getAttributes().put("tags", current);
        update(request, device);
        return ok();
    }

    private Path mediaDirectory(Device device) {
        String root = config.getString(Keys.MEDIA_PATH);
        if (root == null) {
            return null;
        }
        Path directory = Paths.get(root, device.getUniqueId()).normalize();
        return directory.startsWith(Paths.get(root).normalize()) ? directory : null;
    }

    private static boolean validFileName(String name) {
        return name != null && name.matches("[A-Za-z0-9._-]{1,200}") && !name.startsWith(".");
    }

    private static String fileType(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.matches(".*\\.(jpg|jpeg|png|gif|webp|bmp)$")) {
            return "image";
        } else if (lower.matches(".*\\.(mp4|h264|h265|mov|avi|mkv|ts)$")) {
            return "video";
        } else if (lower.matches(".*\\.(mp3|wav|amr|ogg|aac)$")) {
            return "audio";
        }
        return "file";
    }

    private static String size(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        } else if (bytes < 1024 * 1024) {
            return GpswoxFormat.round(bytes / 1024.0, 1) + " KB";
        }
        return GpswoxFormat.round(bytes / 1024.0 / 1024.0, 1) + " MB";
    }

    private Object media(GpswoxRequest request) throws Exception {
        Device device = requireObject(request, Device.class, request.getPathId("device_id"), "device_id");
        GpswoxParams params = request.getParams();
        GpswoxParams filter = params.getMap("filter");
        GpswoxFormat format = format(request);
        Date from = filter.getDate("date_from", format.getZone());
        Date to = filter.getDate("date_to", format.getZone());
        String type = filter.getString("file_type");
        List<Map<String, Object>> files = new ArrayList<>();
        Path directory = mediaDirectory(device);
        if (directory != null && Files.isDirectory(directory)) {
            try (Stream<Path> stream = Files.list(directory)) {
                List<Path> paths = new ArrayList<>(stream.filter(Files::isRegularFile).toList());
                paths.sort(Comparator.comparingLong((Path path) -> path.toFile().lastModified()).reversed());
                for (Path path : paths) {
                    String name = path.getFileName().toString();
                    Date modified = new Date(path.toFile().lastModified());
                    if (!validFileName(name) || from != null && modified.before(from)
                            || to != null && modified.after(new Date(to.getTime() + 86399000L))
                            || type != null && !type.isEmpty() && !type.equals(fileType(name))) {
                        continue;
                    }
                    files.add(map(
                            "name", name,
                            "url", "/api/devices/" + device.getId() + "/media/file/" + name,
                            "type", fileType(name),
                            "size", size(path.toFile().length()),
                            "created_at", format.dateTime(modified),
                            "camera_id", null,
                            "camera_name", ""));
                }
            }
        }
        int perPage = Math.max(1, Math.min(100, params.getInteger("limit", 15)));
        int page = Math.max(1, params.getInteger("page", 1));
        return map("success", true, "data", page(files, perPage, page),
                "pagination", pagination(files.size(), perPage, page, "/api/devices/" + device.getId() + "/media"));
    }

    private Path mediaPath(GpswoxRequest request, String parameter) throws StorageException {
        Device device = requireObject(request, Device.class, request.getPathId("device_id"), "device_id");
        String name = request.getPathParam(parameter);
        Path directory = mediaDirectory(device);
        if (!validFileName(name) || directory == null) {
            throw GpswoxException.notFound("File not found");
        }
        Path path = directory.resolve(name).normalize();
        if (!path.startsWith(directory) || !Files.isRegularFile(path)) {
            throw GpswoxException.notFound("File not found");
        }
        return path;
    }

    private static Response file(Path path) throws IOException {
        String type = Files.probeContentType(path);
        return Response.ok(path.toFile(), type != null ? type : "application/octet-stream")
                .header("Content-Disposition", "inline; filename=\"" + path.getFileName() + "\"")
                .build();
    }

    private Object mediaFile(GpswoxRequest request) throws Exception {
        return file(mediaPath(request, "filename"));
    }

    private Object deleteMedia(GpswoxRequest request) throws Exception {
        Path path = mediaPath(request, "filename");
        permissionsService().checkEdit(request.getUserId(), Device.class, false, false);
        Files.delete(path);
        return ok("delete_count", 1);
    }

    private Object image(GpswoxRequest request) throws Exception {
        Device device = requireObject(request, Device.class, request.getPathId("id"), "id");
        String name = device.getString("deviceImage");
        Path directory = mediaDirectory(device);
        if (!validFileName(name) || directory == null || !Files.isRegularFile(directory.resolve(name))) {
            throw GpswoxException.notFound("Image not found");
        }
        return file(directory.resolve(name));
    }

    private Object addBeacon(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        if (!params.has("icon_id")) {
            params.put("icon_id", "1");
        }
        Device device = createDevice(request, params, true);
        return ok("item", deviceData(device, format(request), true));
    }

    private Object beaconCreateData(GpswoxRequest request) throws Exception {
        Map<String, Object> data = formData(request);
        Device defaults = new Device();
        defaults.setName("");
        defaults.setUniqueId("");
        defaults.getAttributes().put("beacon", true);
        return map("item", deviceData(defaults, format(request), true),
                "device_groups", data.get("device_groups"), "sensor_groups", List.of(), "users", data.get("users"),
                "icons_type", data.get("icons_type"), "device_icons_grouped", data.get("device_icons_grouped"),
                "device_icon_colors", data.get("device_icon_colors"), "status", 1);
    }

    private Device requireBeacon(GpswoxRequest request) throws StorageException {
        Device device = requireObject(request, Device.class, request.getPathId("id"), "id");
        if (!device.getBoolean("beacon")) {
            throw GpswoxException.notFound("Beacon not found");
        }
        return device;
    }

    private Object updateBeacon(GpswoxRequest request) throws Exception {
        Device device = requireBeacon(request);
        applyFields(request, device, request.getParams());
        validate(device, device.getId());
        update(request, device);
        assignUser(request, device);
        return ok("id", device.getId());
    }

    private Object beaconEditData(GpswoxRequest request) throws Exception {
        Device device = requireBeacon(request);
        Map<String, Object> data = formData(request);
        Lookup lookup = lookup(request, List.of(device));
        Position position = latestPosition(device);
        return map("item", deviceData(device, format(request), true), "device_id", device.getId(),
                "group_id", device.getGroupId() > 0 ? device.getGroupId() : null,
                "device_groups", data.get("device_groups"), "sensor_groups", List.of(),
                "device_icons", data.get("device_icons"), "sensors", sensorValues(lookup, device, position),
                "users", data.get("users"), "sel_users", ownerIds(User.class, Device.class, device.getId()),
                "icons_type", data.get("icons_type"), "device_icons_grouped", data.get("device_icons_grouped"),
                "device_icon_colors", data.get("device_icon_colors"), "status", 1);
    }

}
