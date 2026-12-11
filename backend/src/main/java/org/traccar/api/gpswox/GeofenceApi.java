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

import org.traccar.helper.DistanceCalculator;
import org.traccar.helper.model.PositionUtil;
import org.traccar.model.Device;
import org.traccar.model.ExtendedModel;
import org.traccar.model.Geofence;
import org.traccar.model.ItemGroup;
import org.traccar.model.Point;
import org.traccar.model.Position;
import org.traccar.storage.StorageException;

import jakarta.inject.Singleton;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Geofences, routes (line geofences) and points of interest (map icons), with their groups.
 */
@Singleton
public class GeofenceApi extends GpswoxModule {

    private static final Pattern NUMBER = Pattern.compile("-?\\d+(\\.\\d+)?(E-?\\d+)?");
    private static final String DEFAULT_COLOR = "#7D7D7D";
    private static final int MAX_POSITIONS = 50000;
    private static final int MAP_ICONS = 12;

    @Override
    public void register(GpswoxRouter router) {
        router.add("GET", "get_geofences", this::getGeofences);
        router.add("POST", "add_geofence", request -> saveGeofence(request, null));
        router.add("POST,PUT", "edit_geofence", this::editGeofence);
        router.add("GET,POST", "change_active_geofence", request -> changeActive(request, ItemGroup.TYPE_GEOFENCE));
        router.add("GET,POST,DELETE", "destroy_geofence", this::destroyGeofence);
        router.add("GET", "geofences_groups", request -> groups(request, ItemGroup.TYPE_GEOFENCE));
        router.add("POST", "geofences_groups/store", request -> storeGroup(request, ItemGroup.TYPE_GEOFENCE));
        router.add("PUT,POST", "geofences_groups/update/{id}",
                request -> updateGroup(request, ItemGroup.TYPE_GEOFENCE));
        router.add("DELETE,POST", "geofences_groups/destroy/{id}",
                request -> destroyGroup(request, ItemGroup.TYPE_GEOFENCE));
        router.add("GET", "devices_in_geofences", this::devicesInGeofences);
        router.add("GET", "point_in_geofences", this::pointInGeofences);
        router.add("GET", "devices_stay_in_geofence", this::stayInGeofence);
        router.add("GET", "devices_was_in_geofence", this::wasInGeofence);

        router.add("GET", "get_routes", this::getRoutes);
        router.add("POST", "add_route", request -> saveRoute(request, null));
        router.add("POST,PUT", "edit_route", this::editRoute);
        router.add("GET,POST", "change_active_route", request -> changeActive(request, ItemGroup.TYPE_ROUTE));
        router.add("GET,POST,DELETE", "destroy_route", this::destroyRoute);
        router.add("GET", "routes_groups", request -> groups(request, ItemGroup.TYPE_ROUTE));
        router.add("POST", "routes_groups/store", request -> storeGroup(request, ItemGroup.TYPE_ROUTE));
        router.add("PUT,POST", "routes_groups/update/{id}", request -> updateGroup(request, ItemGroup.TYPE_ROUTE));
        router.add("DELETE,POST", "routes_groups/destroy/{id}", request -> destroyGroup(request, ItemGroup.TYPE_ROUTE));

        router.add("GET", "get_map_icons", this::getMapIcons);
        router.add("GET", "get_user_map_icons", this::getUserMapIcons);
        router.add("POST", "add_map_icon", request -> savePoint(request, null));
        router.add("POST,PUT", "edit_map_icon", this::editPoint);
        router.add("GET,POST", "change_active_map_icon", request -> changeActive(request, ItemGroup.TYPE_POI));
        router.add("GET,POST,DELETE", "destroy_map_icon", this::destroyPoint);
        router.add("GET", "pois_groups", request -> groups(request, ItemGroup.TYPE_POI));
        router.add("POST", "pois_groups/store", request -> storeGroup(request, ItemGroup.TYPE_POI));
        router.add("PUT,POST", "pois_groups/update/{id}", request -> updateGroup(request, ItemGroup.TYPE_POI));
        router.add("DELETE,POST", "pois_groups/destroy/{id}", request -> destroyGroup(request, ItemGroup.TYPE_POI));
    }

    // Coordinates

    private static double[] point(Object value) {
        if (value instanceof Map<?, ?> map) {
            Object lat = map.get("lat") != null ? map.get("lat") : map.get("latitude");
            Object lng = map.get("lng") != null ? map.get("lng") : map.get("longitude");
            if (lng == null) {
                lng = map.get("lon");
            }
            if (lat != null && lng != null) {
                return check(Double.parseDouble(String.valueOf(lat)), Double.parseDouble(String.valueOf(lng)));
            }
        } else if (value instanceof List<?> list && list.size() >= 2) {
            return check(
                    Double.parseDouble(String.valueOf(list.get(0))), Double.parseDouble(String.valueOf(list.get(1))));
        } else if (value instanceof String text && text.contains(",")) {
            String[] parts = text.replaceAll("[\\[\\]{}\"a-z:]", "").split(",");
            if (parts.length >= 2) {
                return check(Double.parseDouble(parts[0].trim()), Double.parseDouble(parts[1].trim()));
            }
        }
        throw new IllegalArgumentException("Invalid coordinate");
    }

    private static double[] check(double latitude, double longitude) {
        if (latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180) {
            throw new IllegalArgumentException("Coordinate out of range");
        }
        return new double[] {latitude, longitude};
    }

    private static List<double[]> points(GpswoxParams params, String key) {
        List<double[]> result = new ArrayList<>();
        for (Object item : params.getList(key)) {
            result.add(point(item));
        }
        return result;
    }

    private static double[] pointParam(GpswoxParams params, String key) {
        Object value = params.get(key);
        if (value instanceof String text && text.trim().startsWith("{")) {
            return point(params.getMap(key).getValues());
        }
        return point(value);
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.7f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    private static String coordinates(List<double[]> points) {
        List<String> values = new ArrayList<>();
        for (double[] point : points) {
            values.add(format(point[0]) + " " + format(point[1]));
        }
        return String.join(", ", values);
    }

    static List<Map<String, Object>> parseCoordinates(String area) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (area == null) {
            return result;
        }
        String body = area.startsWith("CIRCLE") ? area.substring(0, area.lastIndexOf(',')) : area;
        Matcher matcher = NUMBER.matcher(body);
        List<Double> numbers = new ArrayList<>();
        while (matcher.find()) {
            numbers.add(Double.parseDouble(matcher.group()));
        }
        for (int i = 0; i + 1 < numbers.size(); i += 2) {
            result.add(map("lat", numbers.get(i), "lng", numbers.get(i + 1)));
        }
        return result;
    }

    private static double circleRadius(String area) {
        String value = area.substring(area.lastIndexOf(',') + 1).replaceAll("[^0-9.]", "");
        return value.isEmpty() ? 0 : Double.parseDouble(value);
    }

    // Groups

    private static long groupId(ExtendedModel model) {
        try {
            return model.getLong("groupId");
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private static void setGroup(ExtendedModel model, long groupId) {
        if (groupId > 0) {
            model.getAttributes().put("groupId", groupId);
        } else {
            model.getAttributes().remove("groupId");
        }
    }

    private List<ItemGroup> itemGroups(GpswoxRequest request, String type) throws StorageException {
        List<ItemGroup> result = new ArrayList<>();
        for (ItemGroup group : userObjects(request.getUserId(), ItemGroup.class)) {
            if (type.equals(group.getType())) {
                result.add(group);
            }
        }
        return result;
    }

    private long checkGroup(GpswoxRequest request, String type, GpswoxParams params) throws StorageException {
        long groupId = params.getLong("group_id", 0);
        if (groupId > 0) {
            ItemGroup group = requireObject(request, ItemGroup.class, groupId, "group_id");
            if (!type.equals(group.getType())) {
                throw GpswoxException.validation("group_id", "The selected group id is invalid.");
            }
        }
        return groupId;
    }

    private List<? extends ExtendedModel> members(GpswoxRequest request, String type) throws StorageException {
        if (ItemGroup.TYPE_POI.equals(type)) {
            return userObjects(request.getUserId(), Point.class);
        }
        boolean routes = ItemGroup.TYPE_ROUTE.equals(type);
        List<Geofence> result = new ArrayList<>();
        for (Geofence geofence : userObjects(request.getUserId(), Geofence.class)) {
            if (geofence.getArea().startsWith("LINESTRING") == routes) {
                result.add(geofence);
            }
        }
        return result;
    }

    private static String membersKey(String type) {
        return switch (type) {
            case ItemGroup.TYPE_POI -> "pois";
            case ItemGroup.TYPE_ROUTE -> "routes";
            default -> "geofences";
        };
    }

    private Object groups(GpswoxRequest request, String type) throws Exception {
        GpswoxParams params = request.getParams();
        String search = params.getString("search_phrase");
        List<Map<String, Object>> items = new ArrayList<>();
        for (ItemGroup group : itemGroups(request, type)) {
            if (search == null || search.isEmpty()
                    || group.getName().toLowerCase(Locale.ROOT).contains(search.toLowerCase(Locale.ROOT))) {
                items.add(DeviceApi.groupItem(request.getUserId(), group.getId(), group.getName(),
                        !group.hasAttribute("open") || group.getBoolean("open")));
            }
        }
        items.sort(Comparator.comparing(item -> String.valueOf(item.get("title")).toLowerCase(Locale.ROOT)));
        if ("desc".equalsIgnoreCase(params.getString("sort"))) {
            Collections.reverse(items);
        }
        String path = switch (type) {
            case ItemGroup.TYPE_POI -> "/api/pois_groups";
            case ItemGroup.TYPE_ROUTE -> "/api/routes_groups";
            default -> "/api/geofences_groups";
        };
        return DeviceApi.listWithPagination(items, params, path);
    }

    private void applyMembers(GpswoxRequest request, String type, long groupId, GpswoxParams params)
            throws Exception {
        String key = membersKey(type);
        if (!params.contains(key)) {
            return;
        }
        Set<Long> wanted = new HashSet<>(params.getIds(key));
        for (ExtendedModel member : members(request, type)) {
            boolean inGroup = groupId(member) == groupId;
            if (wanted.contains(member.getId()) != inGroup) {
                setGroup(member, inGroup ? 0 : groupId);
                update(request, member);
            }
        }
    }

    private Object storeGroup(GpswoxRequest request, String type) throws Exception {
        GpswoxParams params = request.getParams();
        String title = params.getString("title");
        if (title == null || title.isEmpty()) {
            throw GpswoxException.required("title");
        }
        ItemGroup group = new ItemGroup();
        group.setName(title);
        group.setType(type);
        group.getAttributes().put("open", params.getBoolean("open", true));
        create(request, group);
        applyMembers(request, type, group.getId(), params);
        return ok("id", group.getId());
    }

    private ItemGroup requireGroup(GpswoxRequest request, String type) throws StorageException {
        ItemGroup group = requireObject(request, ItemGroup.class, request.getPathId("id"), "id");
        if (!type.equals(group.getType())) {
            throw GpswoxException.notFound("Group not found");
        }
        return group;
    }

    private Object updateGroup(GpswoxRequest request, String type) throws Exception {
        ItemGroup group = requireGroup(request, type);
        GpswoxParams params = request.getParams();
        if (params.has("title")) {
            group.setName(params.getString("title"));
        }
        if (params.contains("open")) {
            group.getAttributes().put("open", params.getBoolean("open", true));
        }
        update(request, group);
        applyMembers(request, type, group.getId(), params);
        return ok("id", group.getId());
    }

    private Object destroyGroup(GpswoxRequest request, String type) throws Exception {
        ItemGroup group = requireGroup(request, type);
        for (ExtendedModel member : members(request, type)) {
            if (groupId(member) == group.getId()) {
                setGroup(member, 0);
                update(request, member);
            }
        }
        remove(request, ItemGroup.class, group.getId());
        return ok();
    }

    private Object changeActive(GpswoxRequest request, String type) throws Exception {
        GpswoxParams params = request.getParams();
        boolean active = params.getBoolean("active", true);
        Set<Long> ids = new HashSet<>(params.getIds("id"));
        if (ids.isEmpty()) {
            ids.addAll(params.getIds(switch (type) {
                case ItemGroup.TYPE_POI -> "map_icon_id";
                case ItemGroup.TYPE_ROUTE -> "route_id";
                default -> "geofence_id";
            }));
        }
        List<Long> groupIds = params.getIds("group_id");
        boolean ungrouped = "0".equals(params.getString("group_id"));
        List<Long> changed = new ArrayList<>();
        for (ExtendedModel member : members(request, type)) {
            long groupId = groupId(member);
            boolean selected = ids.contains(member.getId())
                    || groupIds.contains(groupId) || ungrouped && groupId == 0;
            if (selected) {
                if (active) {
                    member.getAttributes().remove("hide");
                } else {
                    member.getAttributes().put("hide", true);
                }
                update(request, member);
                changed.add(member.getId());
            }
        }
        return ok("ids", changed, "groupIds", groupIds.isEmpty() && !ungrouped ? false : groupIds,
                "active", active ? 1 : 0);
    }

    // Geofences

    private Map<String, Object> geofenceItem(GpswoxRequest request, Geofence geofence) throws StorageException {
        GpswoxFormat format = format(request);
        String area = geofence.getArea();
        boolean circle = area.startsWith("CIRCLE");
        List<Map<String, Object>> coordinates = parseCoordinates(area);
        long deviceId = geofence.hasAttribute("deviceId") ? geofence.getLong("deviceId") : 0;
        double speedLimit = geofence.getDouble("speedLimit");
        return map(
                "id", geofence.getId(),
                "type", circle ? "circle" : "polygon",
                "user_id", request.getUserId(),
                "group_id", groupId(geofence) > 0 ? groupId(geofence) : null,
                "active", geofence.getBoolean("hide") ? 0 : 1,
                "name", geofence.getName(),
                "center", circle && !coordinates.isEmpty() ? coordinates.get(0) : null,
                "radius", circle ? circleRadius(area) : null,
                "coordinates", circle ? List.of() : coordinates,
                "polygon_color", geofence.getString("color", DEFAULT_COLOR),
                "speed_limit", speedLimit > 0 ? format.speed(speedLimit) : null,
                "device_id", deviceId > 0 ? deviceId : null,
                "all_devices", geofence.getBoolean("allDevices"),
                "description", geofence.getDescription(),
                "created_at", null,
                "updated_at", null);
    }

    private Object getGeofences(GpswoxRequest request) throws Exception {
        List<Map<String, Object>> items = new ArrayList<>();
        for (ExtendedModel geofence : members(request, ItemGroup.TYPE_GEOFENCE)) {
            items.add(geofenceItem(request, (Geofence) geofence));
        }
        return ok("items", map("geofences", items));
    }

    private Geofence requestGeofence(GpswoxRequest request, boolean route) throws StorageException {
        GpswoxParams params = request.getParams();
        Long id = params.getLong(route ? "route_id" : "geofence_id");
        if (id == null) {
            id = params.getLong("id");
        }
        Geofence geofence = requireObject(request, Geofence.class, id, route ? "route_id" : "geofence_id");
        if (geofence.getArea().startsWith("LINESTRING") != route) {
            throw GpswoxException.notFound(route ? "Route not found" : "Geofence not found");
        }
        return geofence;
    }

    private Object editGeofence(GpswoxRequest request) throws Exception {
        return saveGeofence(request, requestGeofence(request, false));
    }

    private static String color(GpswoxParams params, String key, String current) {
        String value = params.getString(key);
        if (value == null || value.isEmpty()) {
            return current;
        }
        if (!value.matches("#?[0-9a-fA-F]{6}")) {
            throw GpswoxException.validation(key, "The " + key.replace('_', ' ') + " must be a #RRGGBB color.");
        }
        return (value.startsWith("#") ? value : "#" + value).toUpperCase(Locale.ROOT);
    }

    private Object saveGeofence(GpswoxRequest request, Geofence existing) throws Exception {
        GpswoxParams params = request.getParams();
        Geofence geofence = existing != null ? existing : new Geofence();
        String name = params.getString("name");
        if (name != null && !name.isEmpty()) {
            geofence.setName(name);
        } else if (existing == null) {
            throw GpswoxException.required("name");
        }
        String type = params.getString("type", existing != null
                ? existing.getArea().startsWith("CIRCLE") ? "circle" : "polygon" : null);
        if (type == null) {
            throw GpswoxException.required("type");
        }
        boolean shapeChange = existing == null || params.has("polygon") || params.has("center")
                || params.has("radius") || params.has("type");
        if (shapeChange) {
            if ("circle".equals(type)) {
                if (!params.has("center")) {
                    throw GpswoxException.required("center");
                }
                double[] center = pointParam(params, "center");
                Double radius = params.getDouble("radius");
                if (radius == null || radius <= 0) {
                    throw GpswoxException.required("radius");
                }
                geofence.setArea("CIRCLE (" + format(center[0]) + " " + format(center[1]) + ", "
                        + format(radius) + ")");
            } else if ("polygon".equals(type)) {
                List<double[]> polygon = points(params, "polygon");
                if (polygon.size() < 3) {
                    throw GpswoxException.validation("polygon", "The polygon needs at least 3 points.");
                }
                double[] first = polygon.get(0);
                double[] last = polygon.get(polygon.size() - 1);
                if (first[0] != last[0] || first[1] != last[1]) {
                    polygon.add(first);
                }
                geofence.setArea("POLYGON ((" + coordinates(polygon) + "))");
            } else {
                throw GpswoxException.validation("type", "The type must be polygon or circle.");
            }
        }
        geofence.getAttributes().put("color", color(params, "polygon_color",
                geofence.getString("color", DEFAULT_COLOR)));
        if (params.contains("group_id")) {
            setGroup(geofence, checkGroup(request, ItemGroup.TYPE_GEOFENCE, params));
        }
        if (params.contains("speed_limit")) {
            Double speed = params.getDouble("speed_limit");
            if (speed != null && speed > 0) {
                geofence.getAttributes().put("speedLimit", format(request).speedToKnots(speed));
            } else {
                geofence.getAttributes().remove("speedLimit");
            }
        }
        if (params.contains("active")) {
            if (params.getBoolean("active", true)) {
                geofence.getAttributes().remove("hide");
            } else {
                geofence.getAttributes().put("hide", true);
            }
        }
        if (params.contains("description")) {
            geofence.setDescription(blankToNull(params.getString("description")));
        }
        long previousDevice = geofence.hasAttribute("deviceId") ? geofence.getLong("deviceId") : 0;
        long deviceId = previousDevice;
        if (params.contains("device_id")) {
            deviceId = params.getLong("device_id", 0);
            if (deviceId > 0) {
                requireObject(request, Device.class, deviceId, "device_id");
            }
        }
        if (deviceId > 0) {
            geofence.getAttributes().put("deviceId", deviceId);
            geofence.getAttributes().remove("allDevices");
        } else if (existing == null || params.contains("device_id") || !geofence.hasAttribute("deviceId")) {
            geofence.getAttributes().remove("deviceId");
            if (existing == null || params.contains("device_id")) {
                geofence.getAttributes().put("allDevices", true);
            }
        }
        if (existing == null) {
            create(request, geofence);
        } else {
            update(request, geofence);
        }
        if (previousDevice > 0 && previousDevice != deviceId) {
            unlink(request, Device.class, previousDevice, Geofence.class, geofence.getId());
        }
        if (deviceId > 0 && deviceId != previousDevice) {
            link(request, Device.class, deviceId, Geofence.class, geofence.getId());
        }
        return ok("item", geofenceItem(request, geofence));
    }

    private Object destroyGeofence(GpswoxRequest request) throws Exception {
        Geofence geofence = requestGeofence(request, false);
        remove(request, Geofence.class, geofence.getId());
        return ok();
    }

    private Device requestDevice(GpswoxRequest request) throws StorageException {
        return requireObject(request, Device.class, request.getParams().getLong("device_id"), "device_id");
    }

    private Object devicesInGeofences(GpswoxRequest request) throws Exception {
        Device device = requestDevice(request);
        Position position = latestPosition(device);
        List<String> zones = new ArrayList<>();
        if (position != null) {
            for (ExtendedModel item : members(request, ItemGroup.TYPE_GEOFENCE)) {
                Geofence geofence = (Geofence) item;
                if (geofence.containsPosition(position)) {
                    zones.add(geofence.getName());
                }
            }
        }
        return ok("zones", zones);
    }

    private Object pointInGeofences(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        Double latitude = params.getDouble("lat");
        Double longitude = params.getDouble("lng");
        if (latitude == null) {
            throw GpswoxException.required("lat");
        }
        if (longitude == null) {
            throw GpswoxException.required("lng");
        }
        List<String> zones = new ArrayList<>();
        for (ExtendedModel item : members(request, ItemGroup.TYPE_GEOFENCE)) {
            Geofence geofence = (Geofence) item;
            if (geofence.getGeometry().containsPoint(latitude, longitude)) {
                zones.add(geofence.getName());
            }
        }
        return ok("zones", zones);
    }

    private List<Position> positions(GpswoxRequest request, Device device) throws StorageException {
        GpswoxFormat format = format(request);
        GpswoxParams params = request.getParams();
        Date from = params.getDate("from", format.getZone());
        Date to = params.getDate("to", format.getZone());
        if (from == null) {
            throw GpswoxException.required("from");
        }
        if (to == null) {
            throw GpswoxException.required("to");
        }
        try (Stream<Position> stream = PositionUtil.getPositionsStream(
                storage, device.getId(), from, to, MAX_POSITIONS, 0)) {
            return stream.toList();
        }
    }

    private Geofence requestZone(GpswoxRequest request) throws StorageException {
        return requireObject(request, Geofence.class, request.getParams().getLong("geofence_id"), "geofence_id");
    }

    private Object stayInGeofence(GpswoxRequest request) throws Exception {
        Device device = requestDevice(request);
        Geofence geofence = requestZone(request);
        GpswoxFormat format = format(request);
        List<Map<String, Object>> items = new ArrayList<>();
        Date enter = null;
        Date last = null;
        long total = 0;
        for (Position position : positions(request, device)) {
            boolean inside = geofence.containsPosition(position);
            if (inside && enter == null) {
                enter = position.getFixTime();
            } else if (!inside && enter != null) {
                long seconds = (position.getFixTime().getTime() - enter.getTime()) / 1000;
                total += seconds;
                items.add(map("in", format.dateTime(enter), "out", format.dateTime(position.getFixTime()),
                        "duration", seconds, "duration_text", GpswoxFormat.duration(seconds)));
                enter = null;
            }
            last = position.getFixTime();
        }
        if (enter != null && last != null) {
            long seconds = (last.getTime() - enter.getTime()) / 1000;
            total += seconds;
            items.add(map("in", format.dateTime(enter), "out", null,
                    "duration", seconds, "duration_text", GpswoxFormat.duration(seconds)));
        }
        return ok("items", items, "total_duration", total, "total_duration_text", GpswoxFormat.duration(total));
    }

    private Object wasInGeofence(GpswoxRequest request) throws Exception {
        Device device = requestDevice(request);
        Geofence geofence = requestZone(request);
        List<Map<String, Object>> shape = parseCoordinates(geofence.getArea());
        double centerLat = shape.stream().mapToDouble(point -> (Double) point.get("lat")).average().orElse(0);
        double centerLng = shape.stream().mapToDouble(point -> (Double) point.get("lng")).average().orElse(0);
        Position closest = null;
        double closestDistance = Double.MAX_VALUE;
        for (Position position : positions(request, device)) {
            if (geofence.containsPosition(position)) {
                return ok("was_in", true, "closest_point", null,
                        "time", format(request).dateTime(position.getFixTime()));
            }
            double distance = DistanceCalculator.distance(
                    position.getLatitude(), position.getLongitude(), centerLat, centerLng);
            if (distance < closestDistance) {
                closestDistance = distance;
                closest = position;
            }
        }
        return ok("was_in", false, "closest_point", closest != null
                ? map("latitude", closest.getLatitude(), "longitude", closest.getLongitude(),
                "time", format(request).dateTime(closest.getFixTime()),
                "distance", Math.round(closestDistance)) : null);
    }

    // Routes

    private Map<String, Object> routeItem(GpswoxRequest request, Geofence geofence) {
        return map(
                "id", geofence.getId(),
                "user_id", request.getUserId(),
                "group_id", groupId(geofence) > 0 ? groupId(geofence) : 0,
                "active", geofence.getBoolean("hide") ? 0 : 1,
                "name", geofence.getName(),
                "color", geofence.getString("color", "#AA00F5"),
                "coordinates", parseCoordinates(geofence.getArea()),
                "polyline_distance", geofence.hasAttribute("polylineDistance")
                        ? geofence.getDouble("polylineDistance") : null);
    }

    private Object getRoutes(GpswoxRequest request) throws Exception {
        List<Map<String, Object>> items = new ArrayList<>();
        for (ExtendedModel geofence : members(request, ItemGroup.TYPE_ROUTE)) {
            items.add(routeItem(request, (Geofence) geofence));
        }
        GpswoxParams params = request.getParams();
        int perPage = Math.max(1, Math.min(1000, params.getInteger("limit", 100)));
        int page = Math.max(1, params.getInteger("page", 1));
        return map("status", 1, "data", page(items, perPage, page),
                "pagination", pagination(items.size(), perPage, page, "/api/get_routes"));
    }

    private Object editRoute(GpswoxRequest request) throws Exception {
        return saveRoute(request, requestGeofence(request, true));
    }

    private Object saveRoute(GpswoxRequest request, Geofence existing) throws Exception {
        GpswoxParams params = request.getParams();
        Geofence geofence = existing != null ? existing : new Geofence();
        String name = params.getString("name");
        if (name != null && !name.isEmpty()) {
            geofence.setName(name);
        } else if (existing == null) {
            throw GpswoxException.required("name");
        }
        if (existing == null || params.has("polyline")) {
            List<double[]> line = points(params, "polyline");
            if (line.size() < 2) {
                throw GpswoxException.validation("polyline", "The route needs at least 2 points.");
            }
            geofence.setArea("LINESTRING (" + coordinates(line) + ")");
        }
        String color = color(params, "color", geofence.getString("color"));
        if (color == null) {
            throw GpswoxException.required("color");
        }
        geofence.getAttributes().put("color", color);
        if (params.contains("group_id")) {
            setGroup(geofence, checkGroup(request, ItemGroup.TYPE_ROUTE, params));
        }
        if (params.contains("active")) {
            if (params.getBoolean("active", true)) {
                geofence.getAttributes().remove("hide");
            } else {
                geofence.getAttributes().put("hide", true);
            }
        }
        Double distance = params.getDouble("polyline_distance");
        if (distance != null && distance > 0) {
            geofence.getAttributes().put("polylineDistance", distance);
        }
        if (existing == null) {
            geofence.getAttributes().put("allDevices", true);
            create(request, geofence);
        } else {
            update(request, geofence);
        }
        return ok("data", routeItem(request, geofence));
    }

    private Object destroyRoute(GpswoxRequest request) throws Exception {
        Geofence geofence = requestGeofence(request, true);
        remove(request, Geofence.class, geofence.getId());
        return ok("ids", List.of(geofence.getId()));
    }

    // Points of interest

    private static Map<String, Object> mapIcon(GpswoxRequest request, long id) {
        long index = Math.max(1, Math.min(MAP_ICONS, id));
        String path = "images/map_icons/" + index + ".png";
        return map("id", index, "width", 32, "height", 37, "path", path,
                "url", request.getApiUrl().replaceAll("api/$", "") + path);
    }

    private Object getMapIcons(GpswoxRequest request) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (int i = 1; i <= MAP_ICONS; i++) {
            items.add(mapIcon(request, i));
        }
        return ok("items", items);
    }

    private Map<String, Object> pointItem(GpswoxRequest request, Point point) {
        long iconId = point.hasAttribute("mapIconId") ? point.getLong("mapIconId") : 1;
        return map(
                "id", point.getId(),
                "user_id", request.getUserId(),
                "map_icon_id", iconId,
                "group_id", groupId(point),
                "active", point.getBoolean("hide") ? 0 : 1,
                "name", point.getName(),
                "description", text(point.getDescription()),
                "coordinates", "{\"lat\":" + point.getLatitude() + ",\"lng\":" + point.getLongitude() + "}",
                "lat", point.getLatitude(),
                "lng", point.getLongitude(),
                "created_at", null,
                "updated_at", null,
                "map_icon", mapIcon(request, iconId));
    }

    private Object getUserMapIcons(GpswoxRequest request) throws Exception {
        String search = request.getParams().getString("search");
        List<Map<String, Object>> items = new ArrayList<>();
        for (Point point : userObjects(request.getUserId(), Point.class)) {
            if (search == null || search.isEmpty()
                    || point.getName().toLowerCase(Locale.ROOT).contains(search.toLowerCase(Locale.ROOT))) {
                items.add(pointItem(request, point));
            }
        }
        return ok("items", map("mapIcons", items));
    }

    private Point requestPoint(GpswoxRequest request) throws StorageException {
        GpswoxParams params = request.getParams();
        Long id = params.getLong("map_icon_id");
        if (id == null) {
            id = params.getLong("id");
        }
        return requireObject(request, Point.class, id, "map_icon_id");
    }

    private Object editPoint(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        Point point = requireObject(request, Point.class, params.getLong("id"), "id");
        return savePoint(request, point);
    }

    private Object savePoint(GpswoxRequest request, Point existing) throws Exception {
        GpswoxParams params = request.getParams();
        Point point = existing != null ? existing : new Point();
        String name = params.getString("name");
        if (name != null && !name.isEmpty()) {
            point.setName(name);
        } else if (existing == null) {
            throw GpswoxException.required("name");
        }
        if (params.contains("description")) {
            point.setDescription(blankToNull(params.getString("description")));
        }
        if (params.has("coordinates")) {
            double[] coordinates = pointParam(params, "coordinates");
            point.setLatitude(coordinates[0]);
            point.setLongitude(coordinates[1]);
        } else if (existing == null) {
            throw GpswoxException.required("coordinates");
        }
        Long iconId = existing != null && !params.has("map_icon_id") ? null : params.getLong("map_icon_id");
        if (existing == null && iconId == null) {
            throw GpswoxException.required("map_icon_id");
        }
        if (iconId != null) {
            point.getAttributes().put("mapIconId", Math.max(1, Math.min(MAP_ICONS, iconId)));
        }
        if (params.contains("group_id")) {
            setGroup(point, checkGroup(request, ItemGroup.TYPE_POI, params));
        }
        if (params.contains("active")) {
            if (params.getBoolean("active", true)) {
                point.getAttributes().remove("hide");
            } else {
                point.getAttributes().put("hide", true);
            }
        }
        if (existing == null) {
            create(request, point);
        } else {
            update(request, point);
        }
        return ok("item", pointItem(request, point));
    }

    private Object destroyPoint(GpswoxRequest request) throws Exception {
        Point point = requestPoint(request);
        remove(request, Point.class, point.getId());
        return ok();
    }

}
