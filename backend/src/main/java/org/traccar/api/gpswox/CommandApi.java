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

import org.traccar.BaseProtocol;
import org.traccar.ServerManager;
import org.traccar.api.security.FeaturePermissions;
import org.traccar.database.CommandsManager;
import org.traccar.helper.WebHelper;
import org.traccar.model.Action;
import org.traccar.model.Command;
import org.traccar.model.Device;
import org.traccar.model.Position;
import org.traccar.model.ProtocolSettings;
import org.traccar.model.QueuedCommand;
import org.traccar.model.UserRestrictions;
import org.traccar.sms.SmsManager;
import org.traccar.storage.StorageException;
import org.traccar.storage.query.Columns;
import org.traccar.storage.query.Condition;
import org.traccar.storage.query.Order;
import org.traccar.storage.query.Request;

import jakarta.annotation.Nullable;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Commands sent over GPRS (data connection) or SMS, and the saved command templates of both kinds.
 */
@Singleton
public class CommandApi extends GpswoxModule {

    private static final String ACTION_TYPE = "gpswoxCommand";

    @Inject
    private ServerManager serverManager;

    @Inject
    private CommandsManager commandsManager;

    @Inject
    @Nullable
    private SmsManager smsManager;

    @Override
    public void register(GpswoxRouter router) {
        router.add("GET", "get_device_commands", this::deviceCommands);
        router.add("GET", "send_command_data", this::sendCommandData);
        router.add("POST", "send_gprs_command",
                requires(FeaturePermissions.SEND_COMMAND, FeaturePermissions.VIEW, request -> send(request, false)));
        router.add("POST", "send_sms_command",
                requires(FeaturePermissions.SEND_COMMAND, FeaturePermissions.VIEW, request -> send(request, true)));
        router.add("GET", "sent_commands", this::sentCommands);

        router.add("GET", "get_user_gprs_templates",
                requires(FeaturePermissions.GPRS_TEMPLATES, FeaturePermissions.VIEW,
                        request -> templates(request, false)));
        router.add("GET", "add_user_gprs_template_data", request -> templateData(request, false, null));
        router.add("POST", "add_user_gprs_template", request -> saveTemplate(request, false, null));
        router.add("GET", "edit_user_gprs_template_data",
                request -> templateData(request, false, requestTemplate(request, false)));
        router.add("POST,PUT", "edit_user_gprs_template",
                request -> saveTemplate(request, false, requestTemplate(request, false)));
        router.add("GET,POST,DELETE", "destroy_user_gprs_template", request -> destroyTemplate(request, false));
        router.add("GET", "get_user_gprs_message", request -> templateMessage(request, false));

        router.add("GET", "get_user_sms_templates",
                requires(FeaturePermissions.SMS_TEMPLATES, FeaturePermissions.VIEW,
                        request -> templates(request, true)));
        router.add("GET", "add_user_sms_template_data", request -> templateData(request, true, null));
        router.add("POST", "add_user_sms_template", request -> saveTemplate(request, true, null));
        router.add("GET", "edit_user_sms_template_data",
                request -> templateData(request, true, requestTemplate(request, true)));
        router.add("POST,PUT", "edit_user_sms_template",
                request -> saveTemplate(request, true, requestTemplate(request, true)));
        router.add("GET,POST,DELETE", "destroy_user_sms_template", request -> destroyTemplate(request, true));
        router.add("GET", "get_user_sms_message", request -> templateMessage(request, true));
        router.add("GET", "get_sms_events", request -> ok("items", List.of()));
        router.add("POST,GET", "send_test_sms", this::sendTestSms);
    }

    static String title(String type) {
        StringBuilder result = new StringBuilder();
        for (char c : type.toCharArray()) {
            if (Character.isUpperCase(c)) {
                result.append(' ').append(Character.toLowerCase(c));
            } else {
                result.append(c);
            }
        }
        return result.substring(0, 1).toUpperCase(Locale.ROOT) + result.substring(1);
    }

    private static List<String> allTypes() {
        List<String> result = new ArrayList<>();
        for (Field field : Command.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getName().startsWith("TYPE_")) {
                try {
                    result.add(String.valueOf(field.get(null)));
                } catch (IllegalAccessException e) {
                    // constant not readable
                }
            }
        }
        return result;
    }

    private BaseProtocol protocol(Device device) throws StorageException {
        Position position = latestPosition(device);
        return position != null ? serverManager.getProtocol(position.getProtocol()) : null;
    }

    /**
     * Command types supported by all the given devices, or all types when no devices are given.
     */
    List<Map<String, Object>> commandTypes(GpswoxRequest request, Collection<Long> deviceIds) throws Exception {
        Set<String> types = null;
        if (deviceIds != null) {
            for (long deviceId : deviceIds) {
                Device device = requireObject(request, Device.class, deviceId, "devices");
                BaseProtocol protocol = protocol(device);
                Set<String> supported = new LinkedHashSet<>();
                if (protocol != null) {
                    supported.addAll(protocol.getSupportedDataCommands());
                } else {
                    supported.add(Command.TYPE_CUSTOM);
                }
                if (types == null) {
                    types = supported;
                } else {
                    types.retainAll(supported);
                }
            }
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (String type : types != null ? types : new LinkedHashSet<>(allTypes())) {
            result.add(option(type, title(type)));
        }
        return result;
    }

    List<String> protocolNames() throws StorageException {
        List<String> result = new ArrayList<>();
        for (ProtocolSettings settings : storage.getObjects(ProtocolSettings.class, new Request(
                new Columns.All(), new Order("protocol")))) {
            if (settings.getTransport() != ProtocolSettings.Transport.DISABLED) {
                result.add(settings.getProtocol());
            }
        }
        return result;
    }

    /**
     * Command from GPSWOX fields: {@code type}, {@code message} or {@code data} for custom commands and
     * command parameters as {@code attributes} or plain fields.
     */
    Command buildCommand(GpswoxRequest request, GpswoxParams params, Command template) {
        Command command = new Command();
        String type = params.getString("type", template != null ? template.getType() : Command.TYPE_CUSTOM);
        if (type == null || !type.matches("[A-Za-z]+")) {
            throw GpswoxException.validation("type", "The selected type is invalid.");
        }
        command.setType(type);
        if (template != null) {
            command.getAttributes().putAll(template.getAttributes());
            command.setTextChannel(template.getTextChannel());
        }
        String message = params.getString("message", params.getString("data"));
        if (message != null && !message.isEmpty()) {
            command.getAttributes().put(Command.KEY_DATA, message);
        }
        GpswoxParams attributes = params.getMap("attributes");
        attributes.getValues().forEach((key, value) -> {
            if (key.matches("[A-Za-z][A-Za-z0-9]*") && !(value instanceof Map) && !(value instanceof List)) {
                command.getAttributes().put(key, value);
            }
        });
        for (String key : List.of(Command.KEY_FREQUENCY, Command.KEY_TIMEZONE, Command.KEY_PHONE,
                Command.KEY_SERVER, Command.KEY_PORT, Command.KEY_INDEX, Command.KEY_ENABLE,
                Command.KEY_DEVICE_PASSWORD, Command.KEY_MESSAGE, Command.KEY_DATA)) {
            if (params.has(key) && !command.hasAttribute(key)) {
                command.getAttributes().put(key, params.getString(key));
            }
        }
        if (params.has("frequency") && params.has("unit")) {
            long frequency = params.getLong("frequency", 0);
            long multiplier = switch (params.getString("unit")) {
                case "minute" -> 60;
                case "hour" -> 3600;
                default -> 1;
            };
            command.getAttributes().put(Command.KEY_FREQUENCY, frequency * multiplier);
        }
        if (Command.TYPE_CUSTOM.equals(type) && !command.hasAttribute(Command.KEY_DATA)) {
            throw GpswoxException.required("message");
        }
        return command;
    }

    private Object deviceCommands(GpswoxRequest request) throws Exception {
        Device device = requireObject(request, Device.class, request.getParams().getLong("device_id"), "device_id");
        boolean sms = "sms".equalsIgnoreCase(request.getParams().getString("connection"));
        BaseProtocol protocol = protocol(device);
        Collection<String> types;
        if (protocol != null) {
            types = sms ? protocol.getSupportedTextCommands() : protocol.getSupportedDataCommands();
        } else {
            types = List.of(Command.TYPE_CUSTOM);
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (String type : types) {
            result.add(option(type, title(type)));
        }
        return result;
    }

    private List<Command> savedCommands(GpswoxRequest request, boolean sms) throws StorageException {
        List<Command> result = new ArrayList<>();
        for (Command command : userObjects(request.getUserId(), Command.class)) {
            if (command.getTextChannel() == sms
                    && (command.getDescription() == null || !command.getDescription().startsWith("Alert: "))) {
                result.add(command);
            }
        }
        return result;
    }

    private Object sendCommandData(GpswoxRequest request) throws Exception {
        List<Map<String, Object>> gprsDevices = new ArrayList<>();
        List<Map<String, Object>> smsDevices = new ArrayList<>();
        for (Device device : devices(request)) {
            gprsDevices.add(map("id", device.getId(), "value", device.getName()));
            if (device.getPhone() != null && !device.getPhone().isEmpty()) {
                smsDevices.add(map("id", device.getId(), "value", device.getName()));
            }
        }
        List<Map<String, Object>> smsTemplates = new ArrayList<>();
        smsTemplates.add(map("id", 0, "title", "No template", "message", null));
        for (Command command : savedCommands(request, true)) {
            smsTemplates.add(map("id", command.getId(), "title", command.getDescription(),
                    "message", command.getString(Command.KEY_DATA)));
        }
        List<Map<String, Object>> gprsTemplates = new ArrayList<>();
        gprsTemplates.add(map("id", 0, "title", "No template", "message", null));
        for (Command command : savedCommands(request, false)) {
            gprsTemplates.add(map("id", command.getId(), "title", command.getDescription(),
                    "message", command.getString(Command.KEY_DATA), "type", command.getType()));
        }
        return map(
                "devices_sms", smsDevices,
                "devices_gprs", gprsDevices,
                "sms_templates", smsTemplates,
                "gprs_templates", gprsTemplates,
                "commands", commandTypes(request, null),
                "units", List.of(option("second", "Second"), option("minute", "Minute"), option("hour", "Hour")),
                "number_index", List.of(option(1, "First"), option(2, "Second"), option(3, "Third"),
                        option(0, "Three SOS numbers")),
                "actions", List.of(option(1, "On"), option(0, "Off")),
                "sms_enabled", smsManager != null,
                "status", 1);
    }

    private void logCommand(GpswoxRequest request, Device device, Command command, boolean sms, boolean queued) {
        Action action = new Action();
        action.setAddress(WebHelper.retrieveRemoteAddress(request.getServletRequest()));
        action.setUserId(request.getUserId());
        action.setActionType(ACTION_TYPE);
        action.setObjectType("device");
        action.setObjectId(device.getId());
        action.set("type", command.getType());
        action.set("connection", sms ? "sms" : "gprs");
        action.set("data", command.getString(Command.KEY_DATA));
        action.set("queued", queued);
        try {
            storage.addObject(action, new Request(new Columns.Exclude("id")));
        } catch (StorageException e) {
            // the command was sent, only the history entry is missing
        }
    }

    private Object send(GpswoxRequest request, boolean sms) throws Exception {
        GpswoxParams params = request.getParams();
        List<Long> deviceIds = new ArrayList<>(params.getIds("devices"));
        if (params.has("device_id")) {
            deviceIds.addAll(params.getIds("device_id"));
        }
        if (deviceIds.isEmpty()) {
            throw GpswoxException.required(sms ? "devices" : "device_id");
        }
        if (sms && smsManager == null) {
            throw GpswoxException.validation("devices", "SMS is not configured on this server.");
        }
        String templateKey = params.has("gprs_template_id") ? "gprs_template_id" : "sms_template_id";
        long templateId = params.getLong(templateKey, 0);
        Command template = null;
        if (templateId > 0) {
            template = requireObject(request, Command.class, templateId, templateKey);
        } else {
            permissionsService().checkRestriction(request.getUserId(), UserRestrictions::getLimitCommands);
        }
        int queued = 0;
        for (long deviceId : deviceIds) {
            Device device = requireObject(request, Device.class, deviceId, "device_id");
            if (device.getBoolean("savedCommandsOnly") && template == null) {
                throw GpswoxException.forbidden("Only saved command templates can be sent to " + device.getName());
            }
            Command command = buildCommand(request, params, template);
            command.setDeviceId(device.getId());
            command.setTextChannel(sms);
            if (!sms && !params.getBoolean("auto_send_when_online", true)) {
                command.getAttributes().put(Command.KEY_NO_QUEUE, true);
            }
            QueuedCommand queuedCommand = commandsManager.sendCommand(command);
            if (queuedCommand != null) {
                queued++;
            }
            actionLogger.command(
                    request.getServletRequest(), request.getUserId(), 0, device.getId(), command.getType());
            logCommand(request, device, command, sms, queuedCommand != null);
        }
        return ok("message", queued > 0 ? "Command queued, it is sent when the object connects." : "Command sent");
    }

    private Object sentCommands(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        GpswoxFormat format = format(request);
        String connection = params.getString("connection");
        String search = params.getString("search");
        Map<Long, Device> devices = new HashMap<>();
        for (Device device : devices(request)) {
            devices.put(device.getId(), device);
        }
        List<Map<String, Object>> items = new ArrayList<>();
        for (Action action : storage.getObjects(Action.class, new Request(
                new Columns.All(),
                new Condition.And(
                        new Condition.Equals("userId", request.getUserId()),
                        new Condition.Equals("actionType", ACTION_TYPE)),
                new Order("actionTime", true, 1000)))) {
            Device device = devices.get(action.getObjectId());
            String type = action.getString("type");
            if (connection != null && !connection.isEmpty() && !connection.equals(action.getString("connection"))
                    || search != null && !search.isEmpty() && (type == null || !type.contains(search))
                    && (device == null || !device.getName().toLowerCase(Locale.ROOT)
                    .contains(search.toLowerCase(Locale.ROOT)))) {
                continue;
            }
            items.add(map(
                    "id", action.getId(),
                    "user_id", action.getUserId(),
                    "device_id", action.getObjectId(),
                    "device_name", device != null ? device.getName() : null,
                    "connection", action.getString("connection"),
                    "command", type,
                    "command_title", type != null ? title(type) : null,
                    "parameters", action.getString("data"),
                    "queued", action.getBoolean("queued"),
                    "created_at", format.dateTime(action.getActionTime())));
        }
        int perPage = Math.max(1, Math.min(200, params.getInteger("limit", 30)));
        int page = Math.max(1, params.getInteger("page", 1));
        return map("data", page(items, perPage, page),
                "pagination", pagination(items.size(), perPage, page, "/api/sent_commands"));
    }

    // Templates

    private Map<String, Object> templateItem(GpswoxRequest request, Command command, boolean sms)
            throws StorageException {
        GpswoxFormat format = format(request);
        Map<String, Object> item = map(
                "id", command.getId(),
                "user_id", request.getUserId(),
                "title", command.getDescription(),
                "message", command.getString(Command.KEY_DATA, ""),
                "type", command.getType(),
                "protocol", command.getString("protocol"),
                "adapted", command.getString("adapted"),
                "devices", ownerIds(Device.class, Command.class, command.getId()),
                "updated_at", format.dateTime(null),
                "created_at", format.dateTime(null));
        if (sms) {
            item.remove("type");
            item.remove("protocol");
        }
        return item;
    }

    private Command requestTemplate(GpswoxRequest request, boolean sms) throws StorageException {
        String key = sms ? "user_sms_template_id" : "user_gprs_template_id";
        GpswoxParams params = request.getParams();
        Long id = params.getLong(key);
        if (id == null) {
            id = params.getLong("id");
        }
        Command command = requireObject(request, Command.class, id, key);
        if (command.getTextChannel() != sms) {
            throw GpswoxException.notFound("Template not found");
        }
        return command;
    }

    private Object templates(GpswoxRequest request, boolean sms) throws Exception {
        List<Map<String, Object>> items = new ArrayList<>();
        for (Command command : savedCommands(request, sms)) {
            items.add(templateItem(request, command, sms));
        }
        String key = sms ? "user_sms_templates" : "user_gprs_templates";
        return map("items", map(key, paginated(items, request.getParams(), 10,
                sms ? "/api/get_user_sms_templates" : "/api/get_user_gprs_templates")), "status", 1);
    }

    private Object templateData(GpswoxRequest request, boolean sms, Command command) throws Exception {
        List<Map<String, Object>> protocols = new ArrayList<>();
        for (String protocol : protocolNames()) {
            protocols.add(option(protocol, protocol));
        }
        List<Map<String, Object>> devices = new ArrayList<>();
        for (Device device : devices(request)) {
            devices.add(option(device.getId(), device.getName()));
        }
        Map<String, Object> result = map();
        if (command != null) {
            result.put("item", templateItem(request, command, sms));
        }
        result.put("adaptedies", List.of(option("protocol", "By protocol"), option("devices", "By devices"),
                option("device_types", "By device types")));
        result.put("protocols", protocols);
        result.put("devices", devices);
        result.put("device_types", List.of());
        result.put("commands", commandTypes(request, null));
        result.put("status", 1);
        return result;
    }

    private Object saveTemplate(GpswoxRequest request, boolean sms, Command existing) throws Exception {
        GpswoxParams params = request.getParams();
        Command command = existing != null ? existing : new Command();
        String title = params.getString("title");
        if (title != null && !title.isEmpty()) {
            command.setDescription(title);
        } else if (existing == null) {
            throw GpswoxException.required("title");
        }
        String message = params.getString("message");
        String type = params.getString("type", existing != null ? existing.getType() : Command.TYPE_CUSTOM);
        if (type == null || !type.matches("[A-Za-z]+")) {
            throw GpswoxException.validation("type", "The selected type is invalid.");
        }
        command.setType(type);
        if (message != null && !message.isEmpty()) {
            command.getAttributes().put(Command.KEY_DATA, message);
        } else if (existing == null && Command.TYPE_CUSTOM.equals(type)) {
            throw GpswoxException.required("message");
        }
        command.setTextChannel(sms);
        for (String key : List.of("adapted", "protocol")) {
            if (params.contains(key)) {
                String value = params.getString(key);
                if (value == null || value.isEmpty()) {
                    command.getAttributes().remove(key);
                } else {
                    command.getAttributes().put(key, value);
                }
            }
        }
        if (existing == null) {
            create(request, command);
        } else {
            update(request, command);
        }
        if (params.contains("devices")) {
            List<Long> devices = params.getIds("devices");
            for (long id : devices) {
                requireObject(request, Device.class, id, "devices");
            }
            syncOwners(request, Device.class, devices, Command.class, command.getId());
        }
        return ok("item", templateItem(request, command, sms));
    }

    private Object destroyTemplate(GpswoxRequest request, boolean sms) throws Exception {
        Command command = requestTemplate(request, sms);
        remove(request, Command.class, command.getId());
        return ok();
    }

    private Object templateMessage(GpswoxRequest request, boolean sms) throws Exception {
        Command command = requestTemplate(request, sms);
        String message = command.getString(Command.KEY_DATA, "");
        return sms ? ok("message", message) : message;
    }

    private Object sendTestSms(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        String phone = params.getString("phone", user(request).getPhone());
        String message = params.getString("message", "Test message");
        if (phone == null || phone.isEmpty()) {
            throw GpswoxException.required("phone");
        }
        if (smsManager == null) {
            throw GpswoxException.validation("phone", "SMS is not configured on this server.");
        }
        permissionsService().checkManager(request.getUserId());
        smsManager.sendMessage(phone, message, false).get();
        return ok();
    }

}
