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

import org.traccar.model.Attribute;
import org.traccar.model.Device;
import org.traccar.model.Position;
import org.traccar.storage.StorageException;

import jakarta.inject.Singleton;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Object sensors, stored as Traccar computed attributes linked to the object. Changing sensors needs
 * administrator rights, as for computed attributes in the web interface.
 */
@Singleton
public class SensorApi extends GpswoxModule {

    private record SensorType(String key, String title, String attribute, String valueType) {
    }

    private static final List<SensorType> TYPES = List.of(
            new SensorType("acc", "ACC ON/OFF", "ignition", "boolean"),
            new SensorType("ignition", "Ignition ON/OFF", "ignition", "boolean"),
            new SensorType("engine", "Engine ON/OFF", "engine", "boolean"),
            new SensorType("door", "Door Open/Close", "door", "boolean"),
            new SensorType("harsh_acceleration", "Harsh acceleration", "harshAcceleration", "boolean"),
            new SensorType("harsh_breaking", "Harsh breaking", "harshBraking", "boolean"),
            new SensorType("battery", "Battery", "battery", "number"),
            new SensorType("fuel_tank", "Fuel tank", "fuel", "number"),
            new SensorType("fuel_tank_calibration", "Fuel tank (with calibration)", "fuel", "number"),
            new SensorType("temperature", "Temperature", "temp1", "number"),
            new SensorType("gsm", "GSM", "rssi", "number"),
            new SensorType("satellites", "Satellites", "sat", "number"),
            new SensorType("tachometer", "Tachometer", "rpm", "number"),
            new SensorType("odometer", "Odometer", "odometer", "number"),
            new SensorType("engine_hours", "Engine hours", "engineHours", "number"),
            new SensorType("load", "Load", "load", "number"),
            new SensorType("numerical", "Numerical value", "sensor", "number"),
            new SensorType("textual", "Textual value", "text", "string"));

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern FORMULA = Pattern.compile("[0-9+\\-*/(). ]*(\\[value\\][0-9+\\-*/(). ]*)*");
    private static final Pattern DESCRIPTION = Pattern.compile("^(.*?)(?: \\(([^()]*)\\))?$");

    @Override
    public void register(GpswoxRouter router) {
        router.add("GET", "get_sensors", this::getSensors);
        router.add("GET", "add_sensor_data", request -> formData(request, null));
        router.add("POST", "add_sensor", request -> saveSensor(request, null));
        router.add("GET", "edit_sensor_data", request -> formData(request, requestSensor(request)));
        router.add("POST,PUT", "edit_sensor", request -> saveSensor(request, requestSensor(request)));
        router.add("GET,POST,DELETE", "destroy_sensor", this::destroySensor);
    }

    private static SensorType findType(String key) {
        return TYPES.stream().filter(type -> type.key().equals(key)).findFirst().orElse(null);
    }

    public static String sensorType(Attribute sensor) {
        String attribute = sensor.getAttribute() != null ? sensor.getAttribute() : "";
        for (SensorType type : TYPES) {
            if (attribute.equals(type.attribute()) || attribute.matches(type.attribute() + "\\d+")) {
                return type.key();
            }
        }
        return "string".equals(sensor.getType()) ? "textual" : "numerical";
    }

    public static String sensorName(Attribute sensor) {
        Matcher matcher = DESCRIPTION.matcher(sensor.getDescription() != null ? sensor.getDescription() : "");
        return matcher.matches() ? matcher.group(1) : sensor.getDescription();
    }

    public static String sensorUnit(Attribute sensor) {
        Matcher matcher = DESCRIPTION.matcher(sensor.getDescription() != null ? sensor.getDescription() : "");
        return matcher.matches() && matcher.group(2) != null ? matcher.group(2) : "";
    }

    public static String formatValue(Attribute sensor, Object value) {
        if ("boolean".equals(sensor.getType()) || value instanceof Boolean) {
            boolean on = value instanceof Boolean bool ? bool : !"0".equals(String.valueOf(value))
                    && !"false".equalsIgnoreCase(String.valueOf(value));
            return on ? "On" : "Off";
        }
        String unit = sensorUnit(sensor);
        if (value instanceof Number number) {
            return GpswoxFormat.round(number.doubleValue(), 2) + (unit.isEmpty() ? "" : " " + unit);
        }
        return String.valueOf(value) + (unit.isEmpty() ? "" : " " + unit);
    }

    private static String tagName(Attribute sensor) {
        Matcher matcher = IDENTIFIER.matcher(sensor.getExpression() != null ? sensor.getExpression() : "");
        return matcher.find() ? matcher.group() : null;
    }

    private Map<String, Object> sensorItem(GpswoxRequest request, Attribute sensor, Device device, Position position) {
        String tag = tagName(sensor);
        String expression = sensor.getExpression() != null ? sensor.getExpression() : "";
        String rest = tag != null && expression.startsWith(tag) ? expression.substring(tag.length()).trim() : "";
        boolean logic = "boolean".equals(sensor.getType());
        String onValue = null;
        if (logic && rest.startsWith("==")) {
            onValue = rest.substring(2).replaceAll("\\?.*$", "").replace("\"", "").trim();
        }
        String type = sensorType(sensor);
        SensorType definition = findType(type);
        Object raw = position != null ? position.getAttributes().get(sensor.getAttribute()) : null;
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", sensor.getId());
        item.put("user_id", request.getUserId());
        item.put("device_id", device != null ? device.getId() : null);
        item.put("name", sensorName(sensor));
        item.put("type", type);
        item.put("type_title", definition != null ? definition.title() : type);
        item.put("tag_name", tag);
        item.put("attribute", sensor.getAttribute());
        item.put("expression", expression);
        item.put("add_to_history", 0);
        item.put("on_value", onValue);
        item.put("off_value", null);
        item.put("shown_value_by", logic ? "logic" : null);
        item.put("formula", !logic && !rest.isEmpty() ? "[value] " + rest : null);
        item.put("value", raw != null ? formatValue(sensor, raw) : "-");
        item.put("value_formula", !logic && !rest.isEmpty() ? 1 : 0);
        item.put("show_in_popup", 1);
        item.put("unit_of_measurement", sensorUnit(sensor));
        item.put("calibrations", null);
        return item;
    }

    private Attribute requestSensor(GpswoxRequest request) throws StorageException {
        GpswoxParams params = request.getParams();
        Long id = params.getLong("sensor_id");
        if (id == null) {
            id = params.getLong("id");
        }
        return requireObject(request, Attribute.class, id, "sensor_id");
    }

    private List<Device> sensorDevices(GpswoxRequest request, Attribute sensor) throws StorageException {
        List<Device> result = new ArrayList<>();
        Set<Long> owners = new HashSet<>(ownerIds(Device.class, Attribute.class, sensor.getId()));
        for (Device device : devices(request)) {
            if (owners.contains(device.getId())) {
                result.add(device);
            }
        }
        return result;
    }

    private Object getSensors(GpswoxRequest request) throws Exception {
        Long deviceId = request.getParams().getLong("device_id");
        List<Device> devices = deviceId != null
                ? List.of(requireObject(request, Device.class, deviceId, "device_id")) : devices(request);
        Map<Long, Attribute> sensors = new LinkedHashMap<>();
        for (Attribute attribute : userObjects(request.getUserId(), Attribute.class)) {
            sensors.put(attribute.getId(), attribute);
        }
        List<Map<String, Object>> items = new ArrayList<>();
        for (Device device : devices) {
            Position position = latestPosition(device);
            for (long id : linkedIds(Device.class, device.getId(), Attribute.class)) {
                Attribute sensor = sensors.get(id);
                if (sensor != null) {
                    items.add(sensorItem(request, sensor, device, position));
                }
            }
        }
        return paginated(items, request.getParams(), 50, "/api/get_sensors");
    }

    private Object formData(GpswoxRequest request, Attribute sensor) throws Exception {
        Device device;
        if (sensor != null) {
            List<Device> devices = sensorDevices(request, sensor);
            device = devices.isEmpty() ? null : devices.get(0);
        } else {
            device = requireObject(request, Device.class, request.getParams().getLong("device_id"), "device_id");
        }
        Position position = device != null ? latestPosition(device) : null;
        Map<String, Object> sensors = new LinkedHashMap<>();
        List<Map<String, Object>> types = new ArrayList<>();
        for (SensorType type : TYPES) {
            sensors.put(type.key(), type.title());
            boolean logic = "boolean".equals(type.valueType());
            types.add(map(
                    "type", type.key(),
                    "shown_by", logic ? map("logic", "By logic") : map("formula", "By formula"),
                    "inputs", logic
                            ? map("tag_name", true, "logic_on", true, "logic_off", true)
                            : map("tag_name", true, "formula", true, "unit_of_measurement", true)));
        }
        Map<String, Object> parameters = new LinkedHashMap<>();
        if (position != null) {
            position.getAttributes().forEach((key, value) -> parameters.put(key, String.valueOf(value)));
        }
        Map<String, Object> result = map(
                "sensors", sensors,
                "types", types,
                "device_id", device != null ? device.getId() : null,
                "parameters", parameters);
        if (sensor != null) {
            result.put("item", sensorItem(request, sensor, device, position));
            result.put("route", List.of("sensors.update", sensor.getId()));
        } else {
            result.put("route", "sensors.store");
        }
        result.put("status", 1);
        return result;
    }

    private static String literal(String value) {
        if (value.matches("-?\\d+(\\.\\d+)?")) {
            return value;
        }
        if (value.equalsIgnoreCase("true") || value.equalsIgnoreCase("false")) {
            return value.toLowerCase(Locale.ROOT);
        }
        if (!value.matches("[A-Za-z0-9 _.:-]{1,64}")) {
            throw GpswoxException.validation("on_value", "The on value contains invalid characters.");
        }
        return "\"" + value + "\"";
    }

    private String targetAttribute(SensorType type, Device device, Attribute current) throws StorageException {
        Set<String> used = new HashSet<>();
        if (device != null) {
            for (long id : linkedIds(Device.class, device.getId(), Attribute.class)) {
                Attribute other = getObject(Attribute.class, id);
                if (other != null && (current == null || other.getId() != current.getId())) {
                    used.add(other.getAttribute());
                }
            }
        }
        String base = type.attribute();
        if (!used.contains(base) && !"sensor".equals(base) && !"text".equals(base)) {
            return base;
        }
        String prefix = base.replaceAll("\\d+$", "");
        for (int index = 1; index < 100; index++) {
            String candidate = prefix + index;
            if (!used.contains(candidate)) {
                return candidate;
            }
        }
        throw GpswoxException.validation("sensor_type", "Too many sensors of this type.");
    }

    private Object saveSensor(GpswoxRequest request, Attribute existing) throws Exception {
        permissionsService().checkAdmin(request.getUserId());
        GpswoxParams params = request.getParams();
        Attribute sensor = existing != null ? existing : new Attribute();
        Device device;
        if (params.has("device_id")) {
            device = requireObject(request, Device.class, params.getLong("device_id"), "device_id");
        } else if (existing != null) {
            List<Device> devices = sensorDevices(request, existing);
            device = devices.isEmpty() ? null : devices.get(0);
        } else {
            throw GpswoxException.required("device_id");
        }
        SensorType type = findType(params.getString("sensor_type",
                existing != null ? sensorType(existing) : null));
        if (type == null) {
            throw GpswoxException.validation("sensor_type", "The selected sensor type is invalid.");
        }
        String name = params.getString("sensor_name", existing != null ? sensorName(existing) : null);
        if (name == null || name.isEmpty()) {
            throw GpswoxException.required("sensor_name");
        }
        String unit = params.getString("unit_of_measurement", existing != null ? sensorUnit(existing) : "");
        String tag = params.getString("tag_name", existing != null ? tagName(existing) : null);
        if (tag == null || !IDENTIFIER.matcher(tag).matches()) {
            throw GpswoxException.validation("tag_name", "The tag name must be a parameter name, for example io1.");
        }
        String expression;
        if ("boolean".equals(type.valueType())) {
            String onValue = params.getString("on_value");
            expression = onValue != null && !onValue.isEmpty()
                    ? tag + " == " + literal(onValue) + " ? true : false" : tag + " ? true : false";
        } else if ("string".equals(type.valueType())) {
            expression = tag;
        } else {
            String formula = params.getString("formula");
            if (formula != null && !formula.isBlank() && !formula.trim().equals("[value]")) {
                if (!FORMULA.matcher(formula).matches() || !formula.contains("[value]")) {
                    throw GpswoxException.validation("formula",
                            "The formula may use [value], numbers and + - * / ( ) only.");
                }
                expression = formula.replace("[value]", tag).trim();
            } else {
                expression = tag;
            }
        }
        sensor.setDescription(unit != null && !unit.isEmpty() ? name + " (" + unit + ")" : name);
        sensor.setType(type.valueType());
        sensor.setExpression(expression);
        String attribute = params.getString("attribute");
        if (attribute != null && !attribute.isEmpty()) {
            if (!IDENTIFIER.matcher(attribute).matches()) {
                throw GpswoxException.validation("attribute", "The attribute must be a parameter name.");
            }
            sensor.setAttribute(attribute);
        } else if (existing == null || !sensorType(existing).equals(type.key())) {
            sensor.setAttribute(targetAttribute(type, device, existing));
        }
        if (existing == null) {
            create(request, sensor);
            if (device != null) {
                link(request, Device.class, device.getId(), Attribute.class, sensor.getId());
            }
        } else {
            update(request, sensor);
        }
        return ok("id", sensor.getId(), "item", sensorItem(request, sensor, device,
                device != null ? latestPosition(device) : null));
    }

    private Object destroySensor(GpswoxRequest request) throws Exception {
        permissionsService().checkAdmin(request.getUserId());
        Attribute sensor = requestSensor(request);
        remove(request, Attribute.class, sensor.getId());
        return ok();
    }

}
