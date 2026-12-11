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

import org.traccar.model.Device;
import org.traccar.model.Maintenance;
import org.traccar.model.Position;
import org.traccar.storage.StorageException;

import jakarta.inject.Singleton;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Object services, stored as Traccar maintenance: by odometer (totalDistance), engine hours or date.
 */
@Singleton
public class ServiceApi extends GpswoxModule {

    private static final double HOUR = 3600000.0;
    private static final double DAY = 86400000.0;

    @Override
    public void register(GpswoxRouter router) {
        router.add("GET", "get_services", request -> list(request, request.getParams().getLong("device_id"), true));
        router.add("GET", "add_service_data", request -> formData(request, null, requestDevice(request)));
        router.add("POST", "add_service", request -> saveService(request, null, requestDevice(request)));
        router.add("GET", "edit_service_data", this::editServiceData);
        router.add("POST,PUT", "edit_service", this::editService);
        router.add("GET,POST,DELETE", "destroy_service", this::destroyService);
        router.add("GET", "service/{service_id}", this::getService);
        router.add("PATCH,PUT,POST", "service/{service_id}", this::patchService);
        router.add("DELETE", "service/{service_id}", this::deleteService);
        router.add("GET", "services", request -> list(request, null, false));
        router.add("GET", "services/{device_id}", request -> list(request, request.getPathId("device_id"), false));
        router.add("POST", "services/{device_id}", request -> saveService(request, null,
                requireObject(request, Device.class, request.getPathId("device_id"), "device_id")));
        router.add("GET", "services/{device_id}/create_data", request -> formData(request, null,
                requireObject(request, Device.class, request.getPathId("device_id"), "device_id")));
    }

    private static String expirationBy(Maintenance maintenance) {
        return switch (maintenance.getType()) {
            case "hours" -> "engine_hours";
            case "fixTime", "deviceTime" -> "days";
            default -> "odometer";
        };
    }

    private static double factor(String expirationBy) {
        return switch (expirationBy) {
            case "engine_hours" -> HOUR;
            case "days" -> DAY;
            default -> 1000;
        };
    }

    private static double current(Maintenance maintenance, Position position) {
        return switch (maintenance.getType()) {
            case "fixTime", "deviceTime" -> System.currentTimeMillis();
            default -> position != null ? position.getDouble(maintenance.getType()) : 0;
        };
    }

    /**
     * Remaining part of the service interval: text, expired and expiring flags.
     */
    public static Map<String, Object> state(Maintenance maintenance, Position position, GpswoxFormat format) {
        String by = expirationBy(maintenance);
        double factor = factor(by);
        double value = current(maintenance, position);
        double start = maintenance.getStart();
        double period = maintenance.getPeriod();
        boolean renew = !maintenance.hasAttribute("renew") || maintenance.getBoolean("renew");
        double due;
        if (value < start || period <= 0) {
            due = start;
        } else if (renew) {
            due = start + period * (Math.floor((value - start) / period) + 1);
        } else {
            due = start + period;
        }
        double left = due - value;
        boolean expired = left <= 0;
        double remind = maintenance.getDouble("remindBefore") * factor;
        boolean expiring = !expired && remind > 0 && left <= remind;
        String text;
        if (expired) {
            text = "Expired";
        } else if ("days".equals(by)) {
            text = "Left " + Math.round(Math.ceil(left / DAY)) + " d (" + format.date(new Date((long) due)) + ")";
        } else if ("engine_hours".equals(by)) {
            text = "Left " + GpswoxFormat.round(left / HOUR, 1) + " h";
        } else {
            text = "Left " + format.distance(left) + " " + format.distanceUnit();
        }
        return map(
                "expires", text,
                "expires_date", "days".equals(by) ? format.date(new Date((long) due)) : null,
                "remind", GpswoxFormat.round(Math.max(0, left - remind) / factor, 1),
                "left", GpswoxFormat.round(left / factor, 1),
                "expired", expired,
                "expiring", expiring);
    }

    private Map<String, Object> serviceItem(GpswoxRequest request, Maintenance maintenance, Device device)
            throws StorageException {
        GpswoxFormat format = format(request);
        Position position = device != null ? latestPosition(device) : null;
        String by = expirationBy(maintenance);
        double factor = factor(by);
        Map<String, Object> state = state(maintenance, position, format);
        Object lastService = "days".equals(by) ? format.date(new Date((long) maintenance.getStart()))
                : GpswoxFormat.round(maintenance.getStart() / factor, 1);
        Map<String, Object> item = map(
                "id", maintenance.getId(),
                "user_id", request.getUserId(),
                "device_id", device != null ? device.getId() : null,
                "name", maintenance.getName(),
                "expiration_by", by,
                "interval", GpswoxFormat.round(maintenance.getPeriod() / factor, 1),
                "last_service", lastService,
                "trigger_event_left", maintenance.getDouble("remindBefore"),
                "renew_after_expiration", !maintenance.hasAttribute("renew") || maintenance.getBoolean("renew") ? 1 : 0,
                "expires", state.get("expires"),
                "expires_date", state.get("expires_date"),
                "remind", state.get("remind"),
                "remind_date", null,
                "event_sent", 0,
                "expired", Boolean.TRUE.equals(state.get("expired")) ? 1 : 0,
                "expiring", state.get("expiring"),
                "email", maintenance.getString("email", ""),
                "mobile_phone", maintenance.getString("mobilePhone", ""),
                "description", maintenance.getString("description", ""));
        if (device != null) {
            item.put("device", map("id", device.getId(), "name", device.getName(), "imei", device.getUniqueId()));
        }
        return item;
    }

    private Device requestDevice(GpswoxRequest request) throws StorageException {
        return requireObject(request, Device.class, request.getParams().getLong("device_id"), "device_id");
    }

    private Maintenance requestService(GpswoxRequest request) throws StorageException {
        Long id = request.getPathParam("service_id") != null ? request.getPathId("service_id")
                : request.getParams().getLong("service_id");
        if (id == null) {
            id = request.getParams().getLong("id");
        }
        return requireObject(request, Maintenance.class, id, "service_id");
    }

    private Device serviceDevice(GpswoxRequest request, Maintenance maintenance) throws StorageException {
        Set<Long> owners = new HashSet<>(ownerIds(Device.class, Maintenance.class, maintenance.getId()));
        for (Device device : devices(request)) {
            if (owners.contains(device.getId())) {
                return device;
            }
        }
        return null;
    }

    private Object list(GpswoxRequest request, Long deviceId, boolean legacy) throws Exception {
        List<Device> devices = deviceId != null
                ? List.of(requireObject(request, Device.class, deviceId, "device_id")) : devices(request);
        Set<Long> accessible = new HashSet<>();
        userObjects(request.getUserId(), Maintenance.class).forEach(item -> accessible.add(item.getId()));
        List<Map<String, Object>> items = new ArrayList<>();
        for (Device device : devices) {
            for (long id : linkedIds(Device.class, device.getId(), Maintenance.class)) {
                if (accessible.contains(id)) {
                    Maintenance maintenance = getObject(Maintenance.class, id);
                    if (maintenance != null) {
                        items.add(serviceItem(request, maintenance, device));
                    }
                }
            }
        }
        if (legacy) {
            return paginated(items, request.getParams(), 50, "/api/get_services");
        }
        GpswoxParams params = request.getParams();
        int perPage = Math.max(1, Math.min(1000, params.getInteger("limit", 50)));
        int page = Math.max(1, params.getInteger("page", 1));
        return ok("data", page(items, perPage, page), "pagination", pagination(items.size(), perPage, page,
                deviceId != null ? "/api/services/" + deviceId : "/api/services"));
    }

    private Map<String, Object> formFields(GpswoxRequest request, Device device) throws StorageException {
        Position position = latestPosition(device);
        GpswoxFormat format = format(request);
        double odometer = position != null ? position.getDouble(Position.KEY_TOTAL_DISTANCE) : 0;
        double hours = position != null ? position.getDouble(Position.KEY_HOURS) : 0;
        return map(
                "device_id", device.getId(),
                "odometer_value", String.valueOf(format.distance(odometer)),
                "engine_hours_value", String.valueOf(GpswoxFormat.round(hours / HOUR, 1)),
                "expiration_by", map("odometer", "Odometer", "engine_hours", "Engine hours", "days", "Days"));
    }

    private Object formData(GpswoxRequest request, Maintenance maintenance, Device device) throws Exception {
        Map<String, Object> result = device != null ? formFields(request, device) : map();
        if (maintenance != null) {
            result.put("item", serviceItem(request, maintenance, device));
            result.put("service_id", maintenance.getId());
            result.put("checklists", List.of());
        }
        result.put("status", 1);
        return result;
    }

    private Object editServiceData(GpswoxRequest request) throws Exception {
        Maintenance maintenance = requestService(request);
        return formData(request, maintenance, serviceDevice(request, maintenance));
    }

    private Object editService(GpswoxRequest request) throws Exception {
        Maintenance maintenance = requestService(request);
        Device device = request.getParams().has("device_id") ? requestDevice(request)
                : serviceDevice(request, maintenance);
        return saveService(request, maintenance, device);
    }

    private Object saveService(GpswoxRequest request, Maintenance existing, Device device) throws Exception {
        GpswoxParams params = request.getParams();
        GpswoxFormat format = format(request);
        Maintenance maintenance = existing != null ? existing : new Maintenance();
        String name = params.getString("name");
        if (name != null && !name.isEmpty()) {
            maintenance.setName(name);
        } else if (existing == null) {
            throw GpswoxException.required("name");
        }
        String by = params.getString("expiration_by", existing != null ? expirationBy(existing) : null);
        if (by == null) {
            throw GpswoxException.required("expiration_by");
        }
        maintenance.setType(switch (by) {
            case "odometer" -> Position.KEY_TOTAL_DISTANCE;
            case "engine_hours" -> Position.KEY_HOURS;
            case "days" -> "fixTime";
            default -> throw GpswoxException.validation("expiration_by", "The selected expiration by is invalid.");
        });
        double factor = factor(by);
        Double interval = params.getDouble("interval");
        if (interval != null) {
            if (interval <= 0) {
                throw GpswoxException.validation("interval", "The interval must be greater than 0.");
            }
            maintenance.setPeriod("odometer".equals(by) ? format.distanceToMeters(interval) : interval * factor);
        } else if (existing == null) {
            throw GpswoxException.required("interval");
        }
        if (params.has("last_service")) {
            if ("days".equals(by)) {
                Date date = params.getDate("last_service", format.getZone());
                maintenance.setStart(date != null ? date.getTime() : System.currentTimeMillis());
            } else {
                double value = params.getDouble("last_service") != null ? params.getDouble("last_service") : 0;
                maintenance.setStart("odometer".equals(by) ? format.distanceToMeters(value) : value * factor);
            }
        } else if (existing == null) {
            maintenance.setStart("days".equals(by) ? System.currentTimeMillis() : 0);
        }
        if (params.contains("trigger_event_left")) {
            Double remind = params.getDouble("trigger_event_left");
            maintenance.getAttributes().put("remindBefore", remind != null ? remind : 0);
        }
        if (params.contains("renew_after_expiration")) {
            maintenance.getAttributes().put("renew", params.getBoolean("renew_after_expiration", true));
        }
        for (String[] field : new String[][] {
            {"email", "email"}, {"mobile_phone", "mobilePhone"}, {"description", "description"}}) {
            if (params.contains(field[0])) {
                String value = params.getString(field[0]);
                if (value == null || value.isEmpty()) {
                    maintenance.getAttributes().remove(field[1]);
                } else {
                    maintenance.getAttributes().put(field[1], value);
                }
            }
        }
        if (existing == null) {
            create(request, maintenance);
            if (device != null) {
                link(request, Device.class, device.getId(), Maintenance.class, maintenance.getId());
            }
        } else {
            update(request, maintenance);
        }
        return ok("id", maintenance.getId(), "item", serviceItem(request, maintenance, device));
    }

    private Object destroyService(GpswoxRequest request) throws Exception {
        Maintenance maintenance = requestService(request);
        remove(request, Maintenance.class, maintenance.getId());
        return ok();
    }

    private Object getService(GpswoxRequest request) throws Exception {
        Maintenance maintenance = requestService(request);
        Device device = serviceDevice(request, maintenance);
        Map<String, Object> result = ok("data", serviceItem(request, maintenance, device));
        if (device != null) {
            result.putAll(formFields(request, device));
        }
        return result;
    }

    private Object patchService(GpswoxRequest request) throws Exception {
        Maintenance maintenance = requestService(request);
        return saveService(request, maintenance, serviceDevice(request, maintenance));
    }

    private Object deleteService(GpswoxRequest request) throws Exception {
        return destroyService(request);
    }

}
