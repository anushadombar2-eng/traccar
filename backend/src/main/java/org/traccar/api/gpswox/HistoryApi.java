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

import com.google.inject.Provider;
import org.traccar.api.security.FeaturePermissions;
import org.traccar.helper.DistanceCalculator;
import org.traccar.helper.model.PositionUtil;
import org.traccar.model.Device;
import org.traccar.model.Event;
import org.traccar.model.Position;
import org.traccar.reports.common.ReportUtils;
import org.traccar.reports.model.BaseReportItem;
import org.traccar.reports.model.StopReportItem;
import org.traccar.reports.model.TripReportItem;
import org.traccar.storage.StorageException;
import org.traccar.storage.query.Columns;
import org.traccar.storage.query.Condition;
import org.traccar.storage.query.Order;
import org.traccar.storage.query.Request;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Route history: positions grouped into drives and stops, paginated messages and start and end points.
 */
@Singleton
public class HistoryApi extends GpswoxModule {

    private static final int MAX_POSITIONS = 20000;
    private static final int MAX_DAYS = 93;

    @Inject
    private Provider<ReportUtils> reportUtilsProvider;

    @Override
    public void register(GpswoxRouter router) {
        router.add("GET,POST", "get_history",
                requires(FeaturePermissions.HISTORY, FeaturePermissions.VIEW, this::getHistory));
        router.add("GET,POST", "get_history_messages",
                requires(FeaturePermissions.HISTORY, FeaturePermissions.VIEW, this::getMessages));
        router.add("GET,POST", "get_history_start_end",
                requires(FeaturePermissions.HISTORY, FeaturePermissions.VIEW, this::getStartEnd));
        router.add("GET,POST", "get_history_start_end_daily",
                requires(FeaturePermissions.HISTORY, FeaturePermissions.VIEW, this::getStartEndDaily));
        router.add("POST,DELETE", "delete_history_positions",
                requires(FeaturePermissions.HISTORY, FeaturePermissions.REMOVE, this::deletePositions));
    }

    /**
     * Position in the GPSWOX history format; the attributes are listed in {@code other}.
     */
    public static Map<String, Object> positionItem(Position position, GpswoxFormat format, double distance) {
        StringBuilder other = new StringBuilder("<info>");
        List<String> otherList = new ArrayList<>();
        Map<String, Object> otherMap = new LinkedHashMap<>();
        position.getAttributes().forEach((key, value) -> {
            String text = String.valueOf(value);
            other.append('<').append(key).append('>').append(text.replace("<", "&lt;")).append("</")
                    .append(key).append('>');
            otherList.add(key + ": " + text);
            otherMap.put(key, text);
        });
        other.append("</info>");
        String time = format.dateTime(position.getFixTime());
        return map(
                "id", position.getId(),
                "device_id", position.getDeviceId(),
                "item_id", "i" + position.getId(),
                "altitude", format.altitude(position.getAltitude()),
                "course", position.getCourse(),
                "latitude", position.getLatitude(),
                "longitude", position.getLongitude(),
                "lat", position.getLatitude(),
                "lng", position.getLongitude(),
                "other", other.toString(),
                "power", position.hasAttribute(Position.KEY_POWER) ? position.getDouble(Position.KEY_POWER) : null,
                "speed", format.speed(position.getSpeed()),
                "time", time,
                "raw_time", time,
                "device_time", format.dateTime(position.getDeviceTime()),
                "server_time", format.dateTime(position.getServerTime()),
                "valid", position.getValid() ? 1 : 0,
                "distance", GpswoxFormat.round(format.distance(distance), 3),
                "protocol", position.getProtocol(),
                "address", position.getAddress(),
                "sensor_id", null,
                "sort", GpswoxFormat.timestamp(position.getFixTime()),
                "other_arr", otherList,
                "other_array", otherMap,
                "popup_sensors", List.of(),
                "sensors_value", map(),
                "sensors_values", "");
    }

    private static Date dateTime(GpswoxParams params, String dateKey, String timeKey, GpswoxFormat format,
            boolean end) {
        String date = params.getString(dateKey);
        if (date == null || date.isEmpty()) {
            throw GpswoxException.required(dateKey);
        }
        if (date.length() > 10) {
            return GpswoxParams.parseDate(date, format.getZone());
        }
        String time = params.getString(timeKey, end ? "23:59:59" : "00:00");
        return GpswoxParams.parseDate(date + " " + time, format.getZone());
    }

    private Device requestDevice(GpswoxRequest request) throws StorageException {
        GpswoxParams params = request.getParams();
        Long id = params.getLong("device_id");
        if (id == null && params.has("imei")) {
            Device device = storage.getObject(Device.class, new Request(
                    new Columns.All(), new Condition.Equals("uniqueId", params.getString("imei"))));
            id = device != null ? device.getId() : -1L;
            if (device == null) {
                throw GpswoxException.notFound("Device not found");
            }
        }
        return requireObject(request, Device.class, id, "device_id");
    }

    private List<Position> positions(Device device, Date from, Date to) throws StorageException {
        try (Stream<Position> stream = PositionUtil.getPositionsStream(
                storage, device.getId(), from, to, MAX_POSITIONS, 0)) {
            return stream.toList();
        }
    }

    private static double distance(Position previous, Position position) {
        if (previous == null) {
            return 0;
        }
        return DistanceCalculator.distance(
                previous.getLatitude(), previous.getLongitude(), position.getLatitude(), position.getLongitude());
    }

    private static List<Map<String, Object>> segmentPositions(
            List<Position> positions, Date start, Date end, GpswoxFormat format) {
        List<Map<String, Object>> result = new ArrayList<>();
        Position previous = null;
        for (Position position : positions) {
            Date time = position.getFixTime();
            if (!time.before(start) && !time.after(end)) {
                result.add(positionItem(position, format, distance(previous, position)));
                previous = position;
            }
        }
        return result;
    }

    private Object getHistory(GpswoxRequest request) throws Exception {
        Device device = requestDevice(request);
        GpswoxFormat format = format(request);
        GpswoxParams params = request.getParams();
        Date from = dateTime(params, "from_date", "from_time", format, false);
        Date to = dateTime(params, "to_date", "to_time", format, true);
        if (!from.before(to)) {
            throw GpswoxException.validation("to_date", "The end of the period must be after the start.");
        }
        List<Position> positions = positions(device, from, to);

        List<BaseReportItem> segments = new ArrayList<>();
        segments.addAll(reportUtilsProvider.get().detectTripsAndStops(device, from, to, TripReportItem.class));
        segments.addAll(reportUtilsProvider.get().detectTripsAndStops(device, from, to, StopReportItem.class));
        segments.sort(Comparator.comparing(BaseReportItem::getStartTime));

        List<Map<String, Object>> items = new ArrayList<>();
        double distanceSum = 0;
        long moveSeconds = 0;
        long stopSeconds = 0;
        double topSpeed = 0;
        for (Position position : positions) {
            topSpeed = Math.max(topSpeed, position.getSpeed());
        }
        if (!positions.isEmpty()) {
            Position first = positions.get(0);
            items.add(map("status", 3, "time", null, "show", format.dateTime(first.getFixTime()),
                    "raw_time", format.dateTime(first.getFixTime()), "distance", 0,
                    "items", List.of(positionItem(first, format, 0)), "driver", null));
        }
        for (BaseReportItem segment : segments) {
            boolean drive = segment instanceof TripReportItem;
            long seconds = (segment.getEndTime().getTime() - segment.getStartTime().getTime()) / 1000;
            Map<String, Object> item = map(
                    "status", drive ? 1 : 2,
                    "time", GpswoxFormat.duration(seconds),
                    "time_seconds", seconds,
                    "show", format.dateTime(segment.getStartTime()),
                    "left", format.dateTime(segment.getEndTime()),
                    "raw_time", format.dateTime(segment.getStartTime()),
                    "distance", drive ? format.distance(segment.getDistance()) : 0,
                    "top_speed", format.speed(segment.getMaxSpeed()),
                    "average_speed", format.speed(segment.getAverageSpeed()),
                    "fuel_consumption", GpswoxFormat.round(segment.getSpentFuel(), 2),
                    "items", segmentPositions(positions, segment.getStartTime(), segment.getEndTime(), format));
            if (drive) {
                TripReportItem trip = (TripReportItem) segment;
                distanceSum += trip.getDistance();
                moveSeconds += seconds;
                item.put("driver", trip.getDriverName());
            } else {
                StopReportItem stop = (StopReportItem) segment;
                stopSeconds += seconds;
                item.put("driver", null);
                item.put("lat", stop.getLatitude());
                item.put("lng", stop.getLongitude());
                item.put("address", stop.getAddress());
                item.put("engine_hours", GpswoxFormat.duration(stop.getEngineHours() / 1000));
            }
            items.add(item);
        }
        for (Event event : storage.getObjects(Event.class, new Request(
                new Columns.All(),
                new Condition.And(
                        new Condition.Equals("deviceId", device.getId()),
                        new Condition.Between("eventTime", from, to)),
                new Order("eventTime")))) {
            Position position = positions.stream()
                    .filter(item -> item.getId() == event.getPositionId()).findFirst().orElse(null);
            items.add(map("status", 5, "time", null, "show", format.dateTime(event.getEventTime()),
                    "raw_time", format.dateTime(event.getEventTime()), "distance", 0,
                    "message", EventApi.typeTitle(event), "event_type", EventApi.typeKey(event),
                    "items", position != null ? List.of(positionItem(position, format, 0)) : List.of(),
                    "driver", null));
        }
        if (positions.size() > 1) {
            Position last = positions.get(positions.size() - 1);
            items.add(map("status", 4, "time", null, "show", format.dateTime(last.getFixTime()),
                    "raw_time", format.dateTime(last.getFixTime()), "distance", 0,
                    "items", List.of(positionItem(last, format, 0)), "driver", null));
        }
        items.sort(Comparator.comparing(item -> String.valueOf(item.get("raw_time"))));

        double fuel = segments.stream().filter(TripReportItem.class::isInstance)
                .mapToDouble(BaseReportItem::getSpentFuel).sum();
        return ok(
                "items", items,
                "device", map("id", device.getId(), "name", device.getName(), "imei", device.getUniqueId()),
                "distance_sum", format.distance(distanceSum) + " " + format.distanceUnit(),
                "top_speed", format.speed(topSpeed) + " " + format.speedUnit(),
                "move_duration", GpswoxFormat.duration(moveSeconds),
                "stop_duration", GpswoxFormat.duration(stopSeconds),
                "engine_hours", GpswoxFormat.duration(0),
                "engine_idle", GpswoxFormat.duration(0),
                "engine_work", GpswoxFormat.duration(moveSeconds),
                "fuel_consumption", GpswoxFormat.round(fuel, 2) + " " + format.capacityUnit(),
                "sensors", List.of(),
                "fuel_consumption_arr", List.of(),
                "item_class", List.of(
                        map("id", 1, "value", "drive", "title", "Drive"),
                        map("id", 2, "value", "stop", "title", "Stop"),
                        map("id", 3, "value", "start", "title", "Start"),
                        map("id", 4, "value", "end", "title", "End"),
                        map("id", 5, "value", "event", "title", "Event")),
                "images", List.of());
    }

    private Object getMessages(GpswoxRequest request) throws Exception {
        Device device = requestDevice(request);
        GpswoxFormat format = format(request);
        GpswoxParams params = request.getParams();
        Date from = dateTime(params, "from_date", "from_time", format, false);
        Date to = dateTime(params, "to_date", "to_time", format, true);
        int perPage = Math.max(1, Math.min(500, params.getInteger("limit", 50)));
        int page = Math.max(1, params.getInteger("page", 1));
        String sorting = params.getString("sorting", params.getMap("sorting").getString("sort", "desc"));
        boolean descending = !"asc".equalsIgnoreCase(sorting);

        Condition condition = new Condition.And(
                new Condition.Equals("deviceId", device.getId()), new Condition.Between("fixTime", from, to));
        int total = storage.getObjects(Position.class, new Request(new Columns.Include("id"), condition)).size();
        List<Position> positions = storage.getObjects(Position.class, new Request(
                new Columns.All(), condition,
                new Order(List.of("fixTime", "id"), descending, perPage, (page - 1) * perPage)));
        List<Map<String, Object>> data = new ArrayList<>();
        for (Position position : positions) {
            data.add(positionItem(position, format, position.getDouble(Position.KEY_DISTANCE)));
        }
        int lastPage = Math.max(1, (total + perPage - 1) / perPage);
        int first = (page - 1) * perPage + 1;
        Map<String, Object> limits = new LinkedHashMap<>();
        for (int limit : new int[] {50, 100, 200, 300, 400, 500}) {
            limits.put(String.valueOf(limit), limit);
        }
        return ok(
                "messages", map(
                        "total", total,
                        "per_page", perPage,
                        "current_page", page,
                        "last_page", lastPage,
                        "next_page_url", page < lastPage ? "/?page=" + (page + 1) : null,
                        "prev_page_url", page > 1 ? "/?page=" + (page - 1) : null,
                        "from", data.isEmpty() ? null : first,
                        "to", data.isEmpty() ? null : first + data.size() - 1,
                        "data", data,
                        "url", "/api/get_history_messages"),
                "sensors", List.of(),
                "pagination_limits", limits);
    }

    private Object getStartEnd(GpswoxRequest request) throws Exception {
        Device device = requestDevice(request);
        GpswoxFormat format = format(request);
        GpswoxParams params = request.getParams();
        Date from = dateTime(params, "from_date", "from_time", format, false);
        Date to = dateTime(params, "to_date", "to_time", format, true);
        Position start = PositionUtil.getEdgePosition(storage, device.getId(), from, to, false);
        Position end = PositionUtil.getEdgePosition(storage, device.getId(), from, to, true);
        return ok(
                "start", start != null ? positionItem(start, format, 0) : null,
                "end", end != null ? positionItem(end, format, 0) : null);
    }

    private Object getStartEndDaily(GpswoxRequest request) throws Exception {
        Device device = requestDevice(request);
        GpswoxFormat format = format(request);
        GpswoxParams params = request.getParams();
        String fromText = params.getString("from_date");
        String toText = params.getString("to_date");
        if (fromText == null || fromText.isEmpty()) {
            throw GpswoxException.required("from_date");
        }
        if (toText == null || toText.isEmpty()) {
            throw GpswoxException.required("to_date");
        }
        LocalDate day = LocalDate.parse(fromText.substring(0, 10));
        LocalDate last = LocalDate.parse(toText.substring(0, 10));
        if (day.plusDays(MAX_DAYS).isBefore(last)) {
            throw GpswoxException.validation("to_date", "The period can not be longer than " + MAX_DAYS + " days.");
        }
        List<Map<String, Object>> data = new ArrayList<>();
        while (!day.isAfter(last)) {
            Date from = Date.from(day.atStartOfDay(format.getZone()).toInstant());
            Date to = new Date(Date.from(day.plusDays(1).atStartOfDay(format.getZone()).toInstant()).getTime() - 1);
            Position start = PositionUtil.getEdgePosition(storage, device.getId(), from, to, false);
            Position end = PositionUtil.getEdgePosition(storage, device.getId(), from, to, true);
            if (start != null) {
                data.add(map(
                        "date", day.toString(),
                        "device_id", device.getId(),
                        "start", positionItem(start, format, 0),
                        "end", end != null ? positionItem(end, format, 0) : null,
                        "distance", end != null ? format.distance(
                                end.getDouble(Position.KEY_TOTAL_DISTANCE)
                                        - start.getDouble(Position.KEY_TOTAL_DISTANCE)) : 0));
            }
            day = day.plusDays(1);
        }
        return ok("data", data);
    }

    private Object deletePositions(GpswoxRequest request) throws Exception {
        Device device = requestDevice(request);
        GpswoxParams params = request.getParams();
        List<Long> ids = new ArrayList<>(params.getIds("positions"));
        ids.addAll(params.getIds("id"));
        ids.addAll(params.getIds("ids"));
        if (ids.isEmpty()) {
            throw GpswoxException.validation("positions", "Select the positions to delete.");
        }
        permissionsService().checkEdit(request.getUserId(), Device.class, false, false);
        int count = 0;
        for (long id : ids) {
            if (id == device.getPositionId()) {
                continue;
            }
            Condition condition = new Condition.And(
                    new Condition.Equals("id", id), new Condition.Equals("deviceId", device.getId()));
            if (storage.getObject(Position.class, new Request(new Columns.Include("id"), condition)) != null) {
                storage.removeObject(Position.class, new Request(condition));
                count++;
            }
        }
        return ok("count", count);
    }

}
