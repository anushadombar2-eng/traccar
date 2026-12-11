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
import org.traccar.model.ApiRecord;
import org.traccar.model.Device;
import org.traccar.model.Event;
import org.traccar.model.Geofence;
import org.traccar.model.Position;
import org.traccar.model.UserRestrictions;
import org.traccar.reports.EventsReportProvider;
import org.traccar.reports.RouteReportProvider;
import org.traccar.reports.StopsReportProvider;
import org.traccar.reports.SummaryReportProvider;
import org.traccar.reports.TripsReportProvider;
import org.traccar.reports.model.BaseReportItem;
import org.traccar.reports.model.StopReportItem;
import org.traccar.reports.model.SummaryReportItem;
import org.traccar.reports.model.TripReportItem;
import org.traccar.storage.StorageException;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import jakarta.ws.rs.core.Response;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Reports: saved report definitions and report files generated on request.
 */
@Singleton
public class ReportApi extends GpswoxModule {

    private record ReportType(int id, String title, String kind, String traccarType) {
    }

    private record ReportFile(Path path, long userId, String contentType, String name, long created) {
    }

    private record Table(List<String> columns, List<List<Object>> rows) {
    }

    private static final List<ReportType> TYPES = List.of(
            new ReportType(1, "General information", "summary", "summary"),
            new ReportType(2, "General information (merged)", "summaryMerged", "summary"),
            new ReportType(3, "Drives and stops", "tripsStops", "trips"),
            new ReportType(4, "Travel sheet", "trips", "trips"),
            new ReportType(5, "Overspeed", "overspeed", "events"),
            new ReportType(7, "Geofence in/out", "geofences", "events"),
            new ReportType(8, "Events", "events", "events"),
            new ReportType(16, "Ignition on/off", "ignition", "events"),
            new ReportType(19, "Stops", "stops", "stops"),
            new ReportType(25, "Route", "route", "route"));

    private static final List<String> FORMATS = List.of("html", "xls", "csv", "json");
    private static final long FILE_LIFETIME = TimeUnit.HOURS.toMillis(1);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Map<String, ReportFile> files = new ConcurrentHashMap<>();

    @Inject
    private RecordApi recordApi;

    @Inject
    private Provider<SummaryReportProvider> summaryReportProvider;

    @Inject
    private Provider<TripsReportProvider> tripsReportProvider;

    @Inject
    private Provider<StopsReportProvider> stopsReportProvider;

    @Inject
    private Provider<EventsReportProvider> eventsReportProvider;

    @Inject
    private Provider<RouteReportProvider> routeReportProvider;

    @Override
    public void register(GpswoxRouter router) {
        router.add("GET", "get_reports_types", request -> ok("items", typeList()));
        router.add("GET", "get_reports",
                requires(FeaturePermissions.REPORTS, FeaturePermissions.VIEW, this::getReports));
        router.add("GET", "add_report_data", this::formData);
        router.add("POST", "add_report", request -> saveReport(request, null));
        router.add("POST,PUT", "edit_report", request -> saveReport(request, requestReport(request)));
        router.add("GET,POST,DELETE", "destroy_report", this::destroyReport);
        router.add("POST,GET", "generate_report",
                requires(FeaturePermissions.REPORTS, FeaturePermissions.VIEW, this::generate));
        router.add("GET", "reports/logs", request -> ok("data", List.of(),
                "pagination", pagination(0, 50, 1, "/api/reports/logs")));
        router.add("GET", "reports/logs/{id}/download", request -> {
            throw GpswoxException.notFound("Report log not found");
        });
        router.open("GET", "report_file/{token}", this::download);
    }

    private static ReportType findType(long id) {
        return TYPES.stream().filter(type -> type.id() == id).findFirst().orElse(null);
    }

    private static List<Map<String, Object>> typeList() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (ReportType type : TYPES) {
            result.add(map("id", type.id(), "type", type.id(), "title", type.title(), "name", type.title(),
                    "formats", FORMATS, "fields", List.of(), "parameters", List.of()));
        }
        return result;
    }

    private Map<String, Object> reportItem(GpswoxRequest request, ApiRecord report) throws StorageException {
        return map(
                "id", report.getId(),
                "user_id", request.getUserId(),
                "title", report.getString("title", ""),
                "type", report.getInteger("gpswoxType", 0),
                "format", report.getString("format", "html"),
                "show_addresses", report.getBoolean("showAddresses") ? 1 : 0,
                "zones_instead", report.getBoolean("zonesInstead") ? 1 : 0,
                "stops", report.getInteger("stops", 1),
                "speed_limit", report.hasAttribute("speedLimit") ? report.getDouble("speedLimit") : null,
                "daily", report.getBoolean("daily") ? 1 : 0,
                "weekly", report.getBoolean("weekly") ? 1 : 0,
                "email", report.getString("email", ""),
                "date_from", report.getString("dateFrom"),
                "date_to", report.getString("dateTo"),
                "from_time", report.getString("fromTime"),
                "to_time", report.getString("toTime"),
                "weekly_email_sent", null,
                "daily_email_sent", null,
                "devices", parseIds(report.getString("devices")),
                "geofences", parseIds(report.getString("geofences")));
    }

    private Object getReports(GpswoxRequest request) throws Exception {
        List<Map<String, Object>> items = new ArrayList<>();
        for (ApiRecord report : recordApi.records(ApiRecord.TYPE_REPORT, request.getUserId())) {
            items.add(reportItem(request, report));
        }
        return ok("items", map("reports", paginated(items, request.getParams(), 10, "/api/get_reports")),
                "types", typeList());
    }

    private Object formData(GpswoxRequest request) throws Exception {
        List<Map<String, Object>> devices = new ArrayList<>();
        for (Device device : devices(request)) {
            devices.add(option(device.getId(), device.getName()));
        }
        List<Map<String, Object>> geofences = new ArrayList<>();
        for (Geofence geofence : userObjects(request.getUserId(), Geofence.class)) {
            geofences.add(option(geofence.getId(), geofence.getName()));
        }
        List<Map<String, Object>> formats = new ArrayList<>();
        for (String format : FORMATS) {
            formats.add(option(format, format.toUpperCase(Locale.ROOT)));
        }
        List<Map<String, Object>> reports = new ArrayList<>();
        for (ApiRecord report : recordApi.records(ApiRecord.TYPE_REPORT, request.getUserId())) {
            reports.add(reportItem(request, report));
        }
        return ok(
                "devices", devices,
                "geofences", geofences,
                "formats", formats,
                "stops", List.of(option(1, "> 1 min"), option(2, "> 2 min"), option(5, "> 5 min"),
                        option(10, "> 10 min"), option(20, "> 20 min"), option(30, "> 30 min")),
                "filters", List.of(option(0, "None"), option(1, "Today"), option(2, "Yesterday"),
                        option(3, "Last 7 days")),
                "types", typeList(),
                "types_list", typeList(),
                "reports", reports,
                "metas", List.of());
    }

    private ApiRecord requestReport(GpswoxRequest request) throws StorageException {
        GpswoxParams params = request.getParams();
        Long id = params.getLong("report_id");
        if (id == null) {
            id = params.getLong("id");
        }
        if (id == null) {
            throw GpswoxException.required("report_id");
        }
        return recordApi.requireOwnRecord(request, ApiRecord.TYPE_REPORT, id);
    }

    private Object saveReport(GpswoxRequest request, ApiRecord existing) throws Exception {
        GpswoxParams params = request.getParams();
        ApiRecord report = existing != null ? existing : new ApiRecord();
        String title = params.getString("title");
        if (title != null && !title.isEmpty()) {
            report.getAttributes().put("title", title);
        } else if (existing == null) {
            throw GpswoxException.required("title");
        }
        ReportType type = findType(params.getLong("type", existing != null ? report.getInteger("gpswoxType", 0) : 0));
        if (type == null) {
            throw GpswoxException.validation("type", "The selected type is invalid.");
        }
        Map<String, Object> attributes = report.getAttributes();
        attributes.put("gpswoxType", type.id());
        String format = params.getString("format", report.getString("format", "html"));
        if (!FORMATS.contains(format) && !"pdf".equals(format) && !"xlsx".equals(format)) {
            throw GpswoxException.validation("format", "The selected format is invalid.");
        }
        attributes.put("format", format);
        for (String[] field : new String[][] {
            {"date_from", "dateFrom"}, {"date_to", "dateTo"}, {"from_time", "fromTime"}, {"to_time", "toTime"},
            {"send_to_email", "email"}, {"email", "email"}}) {
            if (params.contains(field[0])) {
                String value = params.getString(field[0]);
                if (value == null || value.isEmpty()) {
                    attributes.remove(field[1]);
                } else {
                    attributes.put(field[1], value);
                }
            }
        }
        for (String[] field : new String[][] {
            {"show_addresses", "showAddresses"}, {"zones_instead", "zonesInstead"},
            {"daily", "daily"}, {"weekly", "weekly"}}) {
            if (params.contains(field[0])) {
                attributes.put(field[1], params.getBoolean(field[0], false));
            }
        }
        if (params.contains("speed_limit")) {
            Double speed = params.getDouble("speed_limit");
            if (speed != null && speed > 0) {
                attributes.put("speedLimit", speed);
            } else {
                attributes.remove("speedLimit");
            }
        }
        if (params.contains("stops")) {
            attributes.put("stops", params.getInteger("stops", 1));
        }
        if (params.contains("geofences")) {
            attributes.put("geofences", joinIds(params.getIds("geofences")));
        }
        if (params.contains("devices")) {
            List<Long> devices = params.getIds("devices");
            for (long id : devices) {
                requireObject(request, Device.class, id, "devices");
            }
            attributes.put("devices", joinIds(devices));
        }
        recordApi.saveRecord(request, ApiRecord.TYPE_REPORT, report, existing == null);
        return ok("id", report.getId(), "item", reportItem(request, report));
    }

    private static String joinIds(List<Long> ids) {
        List<String> values = new ArrayList<>();
        ids.forEach(id -> values.add(String.valueOf(id)));
        return String.join(",", values);
    }

    private Object destroyReport(GpswoxRequest request) throws Exception {
        return recordApi.deleteRecord(request, requestReport(request));
    }

    // Generation

    private static Date period(GpswoxParams params, String dateKey, String timeKey, GpswoxFormat format,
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

    private Table table(GpswoxRequest request, ReportType type, List<Long> deviceIds, List<Long> geofenceIds,
            Double speedLimit, Date from, Date to) throws Exception {
        long userId = request.getUserId();
        GpswoxFormat format = format(request);
        Map<Long, String> names = new HashMap<>();
        for (Device device : devices(request)) {
            names.put(device.getId(), device.getName());
        }
        List<Long> groups = List.of();
        List<List<Object>> rows = new ArrayList<>();
        String distance = "Distance (" + format.distanceUnit() + ")";
        String speed = "(" + format.speedUnit() + ")";
        switch (type.kind()) {
            case "summary", "summaryMerged" -> {
                for (SummaryReportItem item : summaryReportProvider.get().getObjects(
                        userId, deviceIds, groups, from, to, false)) {
                    rows.add(row(text(item.getDeviceName()), format.dateTime(item.getStartTime()),
                            format.dateTime(item.getEndTime()), format.distance(item.getDistance()),
                            format.speed(item.getAverageSpeed()), format.speed(item.getMaxSpeed()),
                            GpswoxFormat.duration(item.getEngineHours() / 1000),
                            GpswoxFormat.round(item.getSpentFuel(), 2)));
                }
                return new Table(List.of("Object", "Start", "End", distance, "Average speed " + speed,
                        "Top speed " + speed, "Engine hours", "Fuel spent"), rows);
            }
            case "trips", "tripsStops" -> {
                List<BaseReportItem> items = new ArrayList<>(tripsReportProvider.get().getObjects(
                        userId, deviceIds, groups, from, to));
                if ("tripsStops".equals(type.kind())) {
                    items.addAll(stopsReportProvider.get().getObjects(userId, deviceIds, groups, from, to));
                }
                items.sort(Comparator.comparing(BaseReportItem::getDeviceId)
                        .thenComparing(BaseReportItem::getStartTime));
                for (BaseReportItem item : items) {
                    long seconds = (item.getEndTime().getTime() - item.getStartTime().getTime()) / 1000;
                    if (item instanceof TripReportItem trip) {
                        rows.add(row("Drive", text(trip.getDeviceName()), format.dateTime(trip.getStartTime()),
                                text(trip.getStartAddress()), format.dateTime(trip.getEndTime()),
                                text(trip.getEndAddress()), GpswoxFormat.duration(seconds),
                                format.distance(trip.getDistance()), format.speed(trip.getMaxSpeed()),
                                format.speed(trip.getAverageSpeed()), text(trip.getDriverName())));
                    } else {
                        StopReportItem stop = (StopReportItem) item;
                        rows.add(row("Stop", text(stop.getDeviceName()), format.dateTime(stop.getStartTime()),
                                text(stop.getAddress()), format.dateTime(stop.getEndTime()), text(stop.getAddress()),
                                GpswoxFormat.duration(seconds), 0, 0, 0, ""));
                    }
                }
                return new Table(List.of("Status", "Object", "Start", "Start address", "End", "End address",
                        "Duration", distance, "Top speed " + speed, "Average speed " + speed, "Driver"), rows);
            }
            case "stops" -> {
                for (StopReportItem stop : stopsReportProvider.get().getObjects(userId, deviceIds, groups, from, to)) {
                    long seconds = (stop.getEndTime().getTime() - stop.getStartTime().getTime()) / 1000;
                    rows.add(row(text(stop.getDeviceName()), format.dateTime(stop.getStartTime()),
                            format.dateTime(stop.getEndTime()), GpswoxFormat.duration(seconds),
                            text(stop.getAddress()), stop.getLatitude(), stop.getLongitude()));
                }
                return new Table(List.of("Object", "Start", "End", "Duration", "Address", "Latitude", "Longitude"),
                        rows);
            }
            case "route" -> {
                try (Stream<Position> positions = routeReportProvider.get().getObjects(
                        userId, deviceIds, groups, from, to)) {
                    positions.forEach(position -> rows.add(row(
                            names.getOrDefault(position.getDeviceId(), ""), format.dateTime(position.getFixTime()),
                            position.getLatitude(), position.getLongitude(), format.speed(position.getSpeed()),
                            format.altitude(position.getAltitude()), text(position.getAddress()))));
                }
                return new Table(List.of("Object", "Time", "Latitude", "Longitude", "Speed " + speed,
                        "Altitude (" + format.altitudeUnit() + ")", "Address"), rows);
            }
            case "overspeed" -> {
                if (speedLimit != null && speedLimit > 0) {
                    double limit = format.speedToKnots(speedLimit);
                    try (Stream<Position> positions = routeReportProvider.get().getObjects(
                            userId, deviceIds, groups, from, to)) {
                        positions.filter(position -> position.getSpeed() > limit).forEach(position -> rows.add(
                                row(names.getOrDefault(position.getDeviceId(), ""),
                                        format.dateTime(position.getFixTime()), format.speed(position.getSpeed()),
                                        speedLimit, position.getLatitude(), position.getLongitude(),
                                        text(position.getAddress()))));
                    }
                    return new Table(List.of("Object", "Time", "Speed " + speed, "Speed limit " + speed,
                            "Latitude", "Longitude", "Address"), rows);
                }
                return eventTable(userId, deviceIds, List.of(Event.TYPE_DEVICE_OVERSPEED, Event.TYPE_ALERT_OVERSPEED),
                        List.of(), from, to, names, format);
            }
            case "geofences" -> {
                Table events = eventTable(userId, deviceIds,
                        List.of(Event.TYPE_GEOFENCE_ENTER, Event.TYPE_GEOFENCE_EXIT), List.of(), from, to, names,
                        format);
                if (!geofenceIds.isEmpty()) {
                    events.rows().removeIf(row -> !geofenceIds.contains((Long) row.get(row.size() - 1)));
                }
                return events;
            }
            case "ignition" -> {
                return eventTable(userId, deviceIds, List.of(Event.TYPE_IGNITION_ON, Event.TYPE_IGNITION_OFF),
                        List.of(), from, to, names, format);
            }
            default -> {
                return eventTable(userId, deviceIds, List.of(Event.ALL_EVENTS), List.of(), from, to, names, format);
            }
        }
    }

    private Table eventTable(long userId, List<Long> deviceIds, List<String> types, List<String> alarms,
            Date from, Date to, Map<Long, String> names, GpswoxFormat format) throws StorageException {
        List<List<Object>> rows = new ArrayList<>();
        Map<Long, String> geofences = new HashMap<>();
        try (Stream<Event> events = eventsReportProvider.get().getObjects(
                userId, deviceIds, List.of(), types, alarms, from, to)) {
            for (Event event : events.toList()) {
                String geofence = "";
                if (event.getGeofenceId() > 0) {
                    geofence = geofences.computeIfAbsent(event.getGeofenceId(), id -> {
                        try {
                            Geofence item = getObject(Geofence.class, id);
                            return item != null ? item.getName() : "";
                        } catch (StorageException e) {
                            return "";
                        }
                    });
                }
                rows.add(row(names.getOrDefault(event.getDeviceId(), ""),
                        format.dateTime(event.getEventTime()), EventApi.typeTitle(event), geofence,
                        event.getGeofenceId()));
            }
        }
        return new Table(List.of("Object", "Time", "Event", "Geofence", "Geofence id"), rows);
    }

    private static List<Object> row(Object... values) {
        List<Object> result = new ArrayList<>();
        for (Object value : values) {
            result.add(value != null ? value : "");
        }
        return result;
    }

    private static String escapeHtml(Object value) {
        return String.valueOf(value).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private static String escapeCsv(Object value) {
        String text = String.valueOf(value);
        if (text.matches("^[=+\\-@].*")) {
            text = "'" + text;
        }
        return text.contains(",") || text.contains("\"") || text.contains("\n")
                ? "\"" + text.replace("\"", "\"\"") + "\"" : text;
    }

    private byte[] render(Table table, String format, String title, String period) throws IOException {
        return switch (format) {
            case "json" -> {
                List<Map<String, Object>> rows = new ArrayList<>();
                for (List<Object> row : table.rows()) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    for (int i = 0; i < table.columns().size(); i++) {
                        item.put(table.columns().get(i), row.get(i));
                    }
                    rows.add(item);
                }
                yield objectMapper.writeValueAsBytes(map("title", title, "period", period, "rows", rows));
            }
            case "csv" -> {
                StringBuilder csv = new StringBuilder();
                csv.append(String.join(",", table.columns().stream().map(ReportApi::escapeCsv).toList()))
                        .append("\r\n");
                for (List<Object> row : table.rows()) {
                    csv.append(String.join(",", row.stream().map(ReportApi::escapeCsv).toList())).append("\r\n");
                }
                yield csv.toString().getBytes(StandardCharsets.UTF_8);
            }
            default -> {
                StringBuilder html = new StringBuilder("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>")
                        .append(escapeHtml(title)).append("</title><style>body{font-family:sans-serif}"
                                + "table{border-collapse:collapse}td,th{border:1px solid #ccc;padding:4px 8px}"
                                + "th{background:#f1f4f8}</style></head><body><h2>").append(escapeHtml(title))
                        .append("</h2><p>").append(escapeHtml(period)).append("</p><table><tr>");
                for (String column : table.columns()) {
                    html.append("<th>").append(escapeHtml(column)).append("</th>");
                }
                html.append("</tr>");
                for (List<Object> row : table.rows()) {
                    html.append("<tr>");
                    for (Object value : row) {
                        html.append("<td>").append(escapeHtml(value)).append("</td>");
                    }
                    html.append("</tr>");
                }
                if (table.rows().isEmpty()) {
                    html.append("<tr><td colspan=\"").append(table.columns().size()).append("\">No data</td></tr>");
                }
                yield html.append("</table></body></html>").toString().getBytes(StandardCharsets.UTF_8);
            }
        };
    }

    private boolean excel(ReportType type, OutputStream output, long userId, List<Long> devices, Date from, Date to)
            throws StorageException, IOException {
        List<Long> groups = List.of();
        switch (type.kind()) {
            case "summary", "summaryMerged" -> summaryReportProvider.get().getExcel(
                    output, userId, devices, groups, from, to, false);
            case "trips" -> tripsReportProvider.get().getExcel(output, userId, devices, groups, from, to);
            case "stops" -> stopsReportProvider.get().getExcel(output, userId, devices, groups, from, to);
            case "route" -> routeReportProvider.get().getExcel(output, userId, devices, groups, from, to);
            case "events" -> eventsReportProvider.get().getExcel(output, userId, devices, groups,
                    List.of(Event.ALL_EVENTS), List.of(), from, to);
            default -> {
                return false;
            }
        }
        return true;
    }

    private void cleanup() {
        long now = System.currentTimeMillis();
        files.entrySet().removeIf(entry -> {
            if (now - entry.getValue().created() > FILE_LIFETIME) {
                try {
                    Files.deleteIfExists(entry.getValue().path());
                } catch (IOException e) {
                    return true;
                }
                return true;
            }
            return false;
        });
    }

    private Object generate(GpswoxRequest request) throws Exception {
        permissionsService().checkRestriction(request.getUserId(), UserRestrictions::getDisableReports);
        GpswoxParams params = request.getParams();
        GpswoxFormat format = format(request);
        ApiRecord saved = params.has("id") || params.has("report_id") ? requestReport(request) : null;
        long typeId = params.getLong("type", saved != null ? saved.getInteger("gpswoxType", 0) : 0);
        ReportType type = findType(typeId);
        if (type == null) {
            throw GpswoxException.validation("type", "The selected type is invalid.");
        }
        String fileFormat = params.getString("format", saved != null ? saved.getString("format", "html") : "html");
        if ("pdf".equals(fileFormat)) {
            fileFormat = "html";
        } else if ("xlsx".equals(fileFormat)) {
            fileFormat = "xls";
        }
        if (!FORMATS.contains(fileFormat)) {
            throw GpswoxException.validation("format", "The selected format is invalid.");
        }
        GpswoxParams periodParams = params;
        if (saved != null && !params.has("date_from")) {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("date_from", saved.getString("dateFrom"));
            values.put("date_to", saved.getString("dateTo"));
            values.put("from_time", saved.getString("fromTime"));
            values.put("to_time", saved.getString("toTime"));
            periodParams = new GpswoxParams(values, objectMapper);
        }
        Date from = period(periodParams, "date_from", "from_time", format, false);
        Date to = period(periodParams, "date_to", "to_time", format, true);
        if (!from.before(to)) {
            throw GpswoxException.validation("date_to", "The end of the period must be after the start.");
        }
        List<Long> devices = params.contains("devices") ? params.getIds("devices")
                : saved != null ? parseIds(saved.getString("devices")) : List.of();
        for (long id : devices) {
            requireObject(request, Device.class, id, "devices");
        }
        List<Long> geofences = params.contains("geofences") ? params.getIds("geofences")
                : saved != null ? parseIds(saved.getString("geofences")) : List.of();
        Double speedLimit = params.has("speed_limit") ? params.getDouble("speed_limit")
                : saved != null && saved.hasAttribute("speedLimit") ? saved.getDouble("speedLimit") : null;
        String title = params.getString("title", saved != null ? saved.getString("title", type.title()) : type.title());

        cleanup();
        byte[] token = new byte[24];
        RANDOM.nextBytes(token);
        String id = HexFormat.of().formatHex(token);
        Path directory = Paths.get(System.getProperty("java.io.tmpdir"), "gpswox-reports");
        Files.createDirectories(directory);
        String extension = "xls".equals(fileFormat) ? "xlsx" : fileFormat;
        Path path = directory.resolve(id + "." + extension);
        String contentType;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        if ("xls".equals(fileFormat) && excel(type, output, request.getUserId(), devices, from, to)) {
            contentType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        } else {
            if ("xls".equals(fileFormat)) {
                fileFormat = "csv";
                extension = "csv";
                path = directory.resolve(id + ".csv");
            }
            Table table = table(request, type, devices, geofences, speedLimit, from, to);
            output.write(render(table, fileFormat, title,
                    format.dateTime(from) + " - " + format.dateTime(to)));
            contentType = switch (fileFormat) {
                case "json" -> "application/json";
                case "csv" -> "text/csv; charset=utf-8";
                default -> "text/html; charset=utf-8";
            };
        }
        Files.write(path, output.toByteArray());
        String name = title.replaceAll("[^A-Za-z0-9 _-]", "").trim().replace(' ', '_') + "." + extension;
        files.put(id, new ReportFile(path, request.getUserId(), contentType, name, System.currentTimeMillis()));
        actionLogger.report(request.getServletRequest(), request.getUserId(), false, type.kind(), from, to,
                devices, List.of());
        return map("status", 3, "url", request.getApiUrl() + "report_file/" + id);
    }

    private Object download(GpswoxRequest request) throws IOException {
        String token = request.getPathParam("token");
        ReportFile file = token != null ? files.get(token) : null;
        if (file == null || System.currentTimeMillis() - file.created() > FILE_LIFETIME
                || !Files.isRegularFile(file.path())) {
            throw GpswoxException.notFound("Report file not found or expired");
        }
        return Response.ok(Files.readAllBytes(file.path()), file.contentType())
                .header("Content-Disposition", "attachment; filename=\"" + file.name() + "\"")
                .build();
    }

}
