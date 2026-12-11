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

import org.traccar.alert.AlertEngine;
import org.traccar.alert.CustomEventRules;
import org.traccar.api.security.FeaturePermissions;
import org.traccar.model.ApiRecord;
import org.traccar.model.Device;
import org.traccar.model.Event;
import org.traccar.model.Notification;
import org.traccar.model.Position;
import org.traccar.storage.StorageException;
import org.traccar.storage.query.Columns;
import org.traccar.storage.query.Condition;
import org.traccar.storage.query.Order;
import org.traccar.storage.query.Request;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * GPSWOX records without a Traccar counterpart: tags, companies, task sets, call actions and custom events.
 */
@Singleton
public class RecordApi extends GpswoxModule {

    static final List<String> ALARMS = alarms();

    private static final List<String> TAG_COLORS = List.of(
            "#3498db", "#2ecc71", "#e74c3c", "#f1c40f", "#9b59b6", "#1abc9c", "#e67e22", "#34495e");

    private static final List<String> RESPONSE_TYPES = List.of("answer", "no_answer", "no_response");

    private static final String[] COMPANY_FIELDS = {"name", "vat_number", "registration_code", "address", "comment"};

    @Inject
    private AlertEngine alertEngine;

    @Inject
    private CommandApi commandApi;

    private static List<String> alarms() {
        List<String> result = new ArrayList<>();
        for (Field field : Position.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getName().startsWith("ALARM_")) {
                try {
                    result.add(String.valueOf(field.get(null)));
                } catch (IllegalAccessException e) {
                    // constant not readable
                }
            }
        }
        return result;
    }

    @Override
    public void register(GpswoxRouter router) {
        router.add("GET", "tags", this::userTags);
        router.add("GET", "admin/tags", this::adminTags);
        router.add("POST", "admin/tags", request -> saveTag(request, null));
        router.add("GET", "admin/tags/form_data", request -> map("status", 1, "color", TAG_COLORS));
        router.add("GET", "admin/tags/{id}", request -> map("data", tagItem(requireAdminRecord(
                request, ApiRecord.TYPE_TAG))));
        router.add("PUT,POST", "admin/tags/{id}", request -> saveTag(request,
                requireAdminRecord(request, ApiRecord.TYPE_TAG)));
        router.add("DELETE", "admin/tags/{id}", request -> deleteRecord(request,
                requireAdminRecord(request, ApiRecord.TYPE_TAG)));

        router.add("GET", "admin/companies", this::companies);
        router.add("POST", "admin/companies", request -> saveCompany(request, null));
        router.add("GET", "admin/companies/{id}", request -> companyItem(requireAdminRecord(
                request, ApiRecord.TYPE_COMPANY)));
        router.add("PUT,POST", "admin/companies/{id}", request -> saveCompany(request,
                requireAdminRecord(request, ApiRecord.TYPE_COMPANY)));
        router.add("DELETE", "admin/companies/{id}", request -> deleteRecord(request,
                requireAdminRecord(request, ApiRecord.TYPE_COMPANY)));

        router.add("GET", "task_sets", requires(FeaturePermissions.TASK_SETS, FeaturePermissions.VIEW, this::taskSets));
        router.add("POST", "task_sets", request -> saveTaskSet(request, null));
        router.add("GET", "task_sets/{id}", request -> ok("data", simpleItem(requireOwnRecord(
                request, ApiRecord.TYPE_TASK_SET, request.getPathId("id")))));
        router.add("PUT,POST", "task_sets/{id}", request -> saveTaskSet(request,
                requireOwnRecord(request, ApiRecord.TYPE_TASK_SET, request.getPathId("id"))));
        router.add("DELETE", "task_sets/{id}", request -> deleteRecord(request,
                requireOwnRecord(request, ApiRecord.TYPE_TASK_SET, request.getPathId("id"))));

        router.add("GET", "call_actions", this::callActions);
        router.add("GET", "call_actions/event_types", this::callEventTypes);
        router.add("GET", "call_actions/response_types", request -> ok("types", List.of(
                map("type", "answer", "title", "Answer"), map("type", "no_answer", "title", "No answer"),
                map("type", "no_response", "title", "No response"))));
        router.add("POST", "call_actions/store", request -> saveCallAction(request, null));
        router.add("PUT,POST", "call_actions/update/{id}", request -> saveCallAction(request,
                requireOwnRecord(request, ApiRecord.TYPE_CALL_ACTION, request.getPathId("id"))));
        router.add("DELETE,POST", "call_actions/destory/{id}", request -> deleteRecord(request,
                requireOwnRecord(request, ApiRecord.TYPE_CALL_ACTION, request.getPathId("id"))));
        router.add("GET", "call_actions/{id}", request -> ok("data", callActionItem(request, requireOwnRecord(
                request, ApiRecord.TYPE_CALL_ACTION, request.getPathId("id")))));

        router.add("GET", "get_custom_events",
                requires(FeaturePermissions.CUSTOM_EVENTS, FeaturePermissions.VIEW, this::customEvents));
        router.add("GET", "add_custom_event_data", request -> customEventData(request, null));
        router.add("POST", "add_custom_event", request -> saveCustomEvent(request, null));
        router.add("GET", "edit_custom_event_data", request -> customEventData(request, requestCustomEvent(request)));
        router.add("POST,PUT", "edit_custom_event", request -> saveCustomEvent(request,
                requireOwnRecord(request, ApiRecord.TYPE_CUSTOM_EVENT, request.getParams().getLong("id", 0))));
        router.add("GET,POST,DELETE", "destroy_custom_event", this::destroyCustomEvent);
    }

    // Storage

    List<ApiRecord> records(String type, Long userId) throws StorageException {
        Condition condition = new Condition.Equals("type", type);
        if (userId != null) {
            condition = new Condition.And(condition, new Condition.Equals("userId", userId));
        }
        return storage.getObjects(ApiRecord.class, new Request(new Columns.All(), condition, new Order("id")));
    }

    ApiRecord requireOwnRecord(GpswoxRequest request, String type, long id) throws StorageException {
        ApiRecord record = getObject(ApiRecord.class, id);
        if (record == null || !type.equals(record.getType())) {
            throw GpswoxException.notFound("Not found");
        }
        if (record.getUserId() != request.getUserId() && !isAdmin(request)) {
            throw GpswoxException.forbidden("Access denied");
        }
        return record;
    }

    private ApiRecord requireAdminRecord(GpswoxRequest request, String type) throws StorageException {
        permissionsService().checkAdmin(request.getUserId());
        return requireOwnRecord(request, type, request.getPathId("id"));
    }

    ApiRecord saveRecord(GpswoxRequest request, String type, ApiRecord record, boolean create) throws Exception {
        Date now = new Date();
        record.setUpdated(now);
        permissionsService().checkFeature(
                request.getUserId(), FeaturePermissions.recordFeature(type), FeaturePermissions.EDIT);
        if (create) {
            permissionsService().checkEdit(request.getUserId(), ApiRecord.class, true, false);
            record.setType(type);
            record.setUserId(request.getUserId());
            record.setCreated(now);
            record.setId(storage.addObject(record, new Request(new Columns.Exclude("id"))));
            actionLogger.create(request.getServletRequest(), request.getUserId(), record);
        } else {
            permissionsService().checkEdit(request.getUserId(), ApiRecord.class, false, false);
            storage.updateObject(record, new Request(
                    new Columns.Exclude("id"), new Condition.Equals("id", record.getId())));
            actionLogger.edit(request.getServletRequest(), request.getUserId(), record);
        }
        return record;
    }

    Object deleteRecord(GpswoxRequest request, ApiRecord record) throws Exception {
        permissionsService().checkRemove(request.getUserId(), ApiRecord.class);
        permissionsService().checkFeature(
                request.getUserId(), FeaturePermissions.recordFeature(record.getType()), FeaturePermissions.REMOVE);
        storage.removeObject(ApiRecord.class, new Request(new Condition.Equals("id", record.getId())));
        actionLogger.remove(request.getServletRequest(), request.getUserId(), ApiRecord.class, record.getId());
        if (ApiRecord.TYPE_CUSTOM_EVENT.equals(record.getType())) {
            alertEngine.invalidateCustomEvents();
        }
        return ok();
    }

    private static void setText(ApiRecord record, GpswoxParams params, String field, int maxLength) {
        if (params.contains(field)) {
            String value = params.getString(field);
            if (value == null || value.isEmpty()) {
                record.getAttributes().remove(field);
            } else {
                if (value.length() > maxLength) {
                    throw GpswoxException.validation(field, "The " + field.replace('_', ' ')
                            + " may not be greater than " + maxLength + " characters.");
                }
                record.getAttributes().put(field, value);
            }
        }
    }

    private static Map<String, Object> simpleItem(ApiRecord record) {
        Map<String, Object> item = map("id", record.getId(), "user_id", record.getUserId());
        item.putAll(record.getAttributes());
        return item;
    }

    // Tags

    private static Map<String, Object> tagItem(ApiRecord record) {
        return map(
                "id", record.getId(),
                "user_id", record.getUserId(),
                "is_common", record.getBoolean("is_common") ? 1 : 0,
                "is_public", record.getBoolean("is_public") ? 1 : 0,
                "name", record.getString("name", ""),
                "color", record.getString("color", TAG_COLORS.get(0)));
    }

    private List<ApiRecord> visibleTags(GpswoxRequest request) throws StorageException {
        List<ApiRecord> result = new ArrayList<>();
        boolean admin = isAdmin(request);
        for (ApiRecord tag : records(ApiRecord.TYPE_TAG, null)) {
            if (admin || tag.getUserId() == request.getUserId() || tag.getBoolean("is_common")
                    || tag.getBoolean("is_public")) {
                result.add(tag);
            }
        }
        return result;
    }

    List<Long> deviceTagIds(Device device) {
        Object value = device.getAttributes().get("tags");
        List<Long> result = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object item : list) {
                try {
                    result.add(Long.parseLong(String.valueOf(item).replaceAll("\\.0$", "")));
                } catch (NumberFormatException e) {
                    // ignore broken values
                }
            }
        } else if (value != null) {
            result.addAll(parseIds(String.valueOf(value)));
        }
        return result;
    }

    List<Long> validTagIds(GpswoxRequest request, List<Long> ids) throws StorageException {
        Set<Long> visible = new HashSet<>();
        visibleTags(request).forEach(tag -> visible.add(tag.getId()));
        for (long id : ids) {
            if (!visible.contains(id)) {
                throw GpswoxException.validation("tag_id", "The selected tag id is invalid.");
            }
        }
        return ids;
    }

    private Object tagList(GpswoxRequest request, List<ApiRecord> tags) {
        GpswoxParams params = request.getParams();
        List<Map<String, Object>> items = new ArrayList<>();
        tags.forEach(tag -> items.add(tagItem(tag)));
        String column = params.getString("sort_col", "name");
        Comparator<Map<String, Object>> comparator = Comparator.comparing(
                item -> String.valueOf(item.get(item.containsKey(column) ? column : "name")).toLowerCase(Locale.ROOT));
        items.sort("desc".equalsIgnoreCase(params.getString("sort_dir")) ? comparator.reversed() : comparator);
        int perPage = Math.max(1, Math.min(1000, params.getInteger("limit", 50)));
        int page = Math.max(1, params.getInteger("page", 1));
        return ok("data", page(items, perPage, page), "pagination",
                pagination(items.size(), perPage, page, "/api/tags"));
    }

    private Object userTags(GpswoxRequest request) throws Exception {
        return tagList(request, visibleTags(request));
    }

    private Object adminTags(GpswoxRequest request) throws Exception {
        permissionsService().checkAdmin(request.getUserId());
        return tagList(request, records(ApiRecord.TYPE_TAG, null));
    }

    private Object saveTag(GpswoxRequest request, ApiRecord existing) throws Exception {
        permissionsService().checkAdmin(request.getUserId());
        GpswoxParams params = request.getParams();
        ApiRecord record = existing != null ? existing : new ApiRecord();
        String name = params.getString("name");
        if (name != null && !name.isEmpty()) {
            record.getAttributes().put("name", name);
        } else if (existing == null) {
            throw GpswoxException.required("name");
        }
        String color = params.getString("color");
        if (color != null && !color.isEmpty()) {
            if (!color.matches("#[0-9a-fA-F]{6}")) {
                throw GpswoxException.validation("color", "The color must be a #RRGGBB value.");
            }
            record.getAttributes().put("color", color);
        } else if (existing == null) {
            throw GpswoxException.required("color");
        }
        for (String flag : List.of("is_public", "is_common")) {
            if (params.contains(flag)) {
                record.getAttributes().put(flag, params.getBoolean(flag, false));
            }
        }
        saveRecord(request, ApiRecord.TYPE_TAG, record, existing == null);
        return ok("data", tagItem(record));
    }

    // Companies

    private Map<String, Object> companyItem(ApiRecord record) {
        Map<String, Object> item = map("id", record.getId());
        for (String field : COMPANY_FIELDS) {
            item.put(field, record.getString(field, ""));
        }
        item.put("user_id", record.hasAttribute("owner_id") ? record.getLong("owner_id") : null);
        item.put("created_at", record.getCreated() != null ? GpswoxFormat.timestamp(record.getCreated()) : null);
        item.put("updated_at", record.getUpdated() != null ? GpswoxFormat.timestamp(record.getUpdated()) : null);
        return item;
    }

    private Object companies(GpswoxRequest request) throws Exception {
        permissionsService().checkAdmin(request.getUserId());
        GpswoxParams params = request.getParams();
        String search = params.getString("search_phrase");
        List<Map<String, Object>> items = new ArrayList<>();
        for (ApiRecord record : records(ApiRecord.TYPE_COMPANY, null)) {
            Map<String, Object> item = companyItem(record);
            if (search == null || search.isEmpty() || item.values().stream().anyMatch(
                    value -> value != null && String.valueOf(value).toLowerCase(Locale.ROOT)
                            .contains(search.toLowerCase(Locale.ROOT)))) {
                items.add(item);
            }
        }
        GpswoxParams sorting = params.getMap("sorting");
        String sortBy = sorting.getString("sort_by", "name");
        Comparator<Map<String, Object>> comparator = Comparator.comparing(
                item -> String.valueOf(item.get(item.containsKey(sortBy) ? sortBy : "name")).toLowerCase(Locale.ROOT));
        items.sort("desc".equalsIgnoreCase(sorting.getString("sort")) ? comparator.reversed() : comparator);
        Map<String, Object> result = paginated(items, params, 50, "/api/admin/companies");
        result.put("links", List.of());
        return result;
    }

    private Object saveCompany(GpswoxRequest request, ApiRecord existing) throws Exception {
        permissionsService().checkAdmin(request.getUserId());
        GpswoxParams params = request.getParams();
        ApiRecord record = existing != null ? existing : new ApiRecord();
        if (existing == null && !params.has("name")) {
            throw GpswoxException.required("name");
        }
        for (String field : COMPANY_FIELDS) {
            setText(record, params, field, 255);
        }
        saveRecord(request, ApiRecord.TYPE_COMPANY, record, existing == null);
        if (existing == null) {
            return ok("id", record.getId());
        }
        return ok();
    }

    // Task sets

    private Object taskSets(GpswoxRequest request) throws Exception {
        List<Map<String, Object>> items = new ArrayList<>();
        for (ApiRecord record : records(ApiRecord.TYPE_TASK_SET, request.getUserId())) {
            items.add(simpleItem(record));
        }
        return ok("data", items);
    }

    private Object saveTaskSet(GpswoxRequest request, ApiRecord existing) throws Exception {
        GpswoxParams params = request.getParams();
        ApiRecord record = existing != null ? existing : new ApiRecord();
        if (!params.has("title") && existing == null) {
            throw GpswoxException.required("title");
        }
        setText(record, params, "title", 255);
        saveRecord(request, ApiRecord.TYPE_TASK_SET, record, existing == null);
        return ok("data", simpleItem(record));
    }

    // Call actions

    private Map<String, Object> callActionItem(GpswoxRequest request, ApiRecord record) throws StorageException {
        GpswoxFormat format = format(request);
        return map(
                "id", record.getId(),
                "user_id", record.getUserId(),
                "device_id", record.hasAttribute("device_id") ? record.getLong("device_id") : null,
                "event_id", record.hasAttribute("event_id") ? record.getLong("event_id") : null,
                "alert_id", record.hasAttribute("alert_id") ? record.getLong("alert_id") : null,
                "called_at", record.getString("called_at"),
                "response_type", record.getString("response_type"),
                "remarks", record.getString("remarks", ""),
                "created_at", format.dateTime(record.getCreated()),
                "updated_at", format.dateTime(record.getUpdated()));
    }

    private Object callActions(GpswoxRequest request) throws Exception {
        List<Map<String, Object>> items = new ArrayList<>();
        for (ApiRecord record : records(ApiRecord.TYPE_CALL_ACTION, request.getUserId())) {
            items.add(callActionItem(request, record));
        }
        GpswoxParams params = request.getParams();
        int perPage = Math.max(1, Math.min(1000, params.getInteger("limit", 30)));
        int page = Math.max(1, params.getInteger("page", 1));
        return ok("data", page(items, perPage, page), "pagination",
                pagination(items.size(), perPage, page, "/api/call_actions"));
    }

    private Object callEventTypes(GpswoxRequest request) {
        List<Map<String, Object>> types = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String[] type : EventApi.TYPES.values()) {
            if (seen.add(type[0])) {
                types.add(map("type", type[0], "title", type[1]));
            }
        }
        return ok("types", types);
    }

    private Object saveCallAction(GpswoxRequest request, ApiRecord existing) throws Exception {
        GpswoxParams params = request.getParams();
        GpswoxFormat format = format(request);
        ApiRecord record = existing != null ? existing : new ApiRecord();
        if (params.contains("device_id")) {
            long deviceId = params.getLong("device_id", 0);
            requireObject(request, Device.class, deviceId, "device_id");
            record.getAttributes().put("device_id", deviceId);
        } else if (existing == null) {
            throw GpswoxException.required("device_id");
        }
        if (params.contains("event_id")) {
            long eventId = params.getLong("event_id", 0);
            Event event = eventId > 0 ? getObject(Event.class, eventId) : null;
            if (event == null) {
                throw GpswoxException.validation("event_id", "The selected event id is invalid.");
            }
            permissionsService().checkPermission(Device.class, request.getUserId(), event.getDeviceId());
            record.getAttributes().put("event_id", eventId);
        }
        if (params.contains("alert_id")) {
            long alertId = params.getLong("alert_id", 0);
            if (alertId > 0) {
                requireObject(request, Notification.class, alertId, "alert_id");
                record.getAttributes().put("alert_id", alertId);
            } else {
                record.getAttributes().remove("alert_id");
            }
        }
        if (params.contains("called_at")) {
            Date calledAt = params.getDate("called_at", format.getZone());
            record.getAttributes().put("called_at", format.dateTime(calledAt != null ? calledAt : new Date()));
        } else if (existing == null) {
            record.getAttributes().put("called_at", format.dateTime(new Date()));
        }
        if (params.contains("response_type")) {
            String type = params.getString("response_type");
            if (!RESPONSE_TYPES.contains(type)) {
                throw GpswoxException.validation("response_type", "The selected response type is invalid.");
            }
            record.getAttributes().put("response_type", type);
        } else if (existing == null) {
            throw GpswoxException.required("response_type");
        }
        setText(record, params, "remarks", 2000);
        saveRecord(request, ApiRecord.TYPE_CALL_ACTION, record, existing == null);
        return ok("id", record.getId());
    }

    // Custom events

    private static List<Map<String, Object>> conditions(ApiRecord record) {
        List<Map<String, Object>> result = new ArrayList<>();
        Object value = record.getAttributes().get("conditions");
        if (value instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> condition) {
                    result.add(map("tag", condition.get("tag"), "type", String.valueOf(condition.get("type")),
                            "tag_value", condition.get("tag_value")));
                }
            }
        }
        return result;
    }

    private Map<String, Object> customEventItem(ApiRecord record) {
        List<Map<String, Object>> tags = new ArrayList<>();
        for (Map<String, Object> condition : conditions(record)) {
            tags.add(map("event_custom_id", record.getId(), "tag", condition.get("tag")));
        }
        return map(
                "id", record.getId(),
                "user_id", record.getUserId(),
                "protocol", record.getString("protocol"),
                "conditions", conditions(record),
                "message", record.getString("message", ""),
                "always", record.getBoolean("always") ? 1 : 0,
                "tags", tags);
    }

    List<Map<String, Object>> customEventOptions(GpswoxRequest request) throws StorageException {
        List<Map<String, Object>> result = new ArrayList<>();
        for (ApiRecord record : records(ApiRecord.TYPE_CUSTOM_EVENT, request.getUserId())) {
            String message = record.getString("message", "");
            Map<String, Object> item = option(record.getId(), message);
            item.put("protocol", record.getString("protocol"));
            result.add(item);
        }
        return result;
    }

    List<Long> validCustomEventIds(GpswoxRequest request, List<Long> ids) throws StorageException {
        for (long id : ids) {
            requireOwnRecord(request, ApiRecord.TYPE_CUSTOM_EVENT, id);
        }
        return ids;
    }

    private ApiRecord requestCustomEvent(GpswoxRequest request) throws StorageException {
        GpswoxParams params = request.getParams();
        long id = params.getLong("custom_event_id", params.getLong("id", 0));
        return requireOwnRecord(request, ApiRecord.TYPE_CUSTOM_EVENT, id);
    }

    private Object customEvents(GpswoxRequest request) throws Exception {
        List<Map<String, Object>> items = new ArrayList<>();
        for (ApiRecord record : records(ApiRecord.TYPE_CUSTOM_EVENT, request.getUserId())) {
            items.add(customEventItem(record));
        }
        return map("items", map("events", paginated(items, request.getParams(), 10, "/api/get_custom_events")),
                "status", 1);
    }

    private Object customEventData(GpswoxRequest request, ApiRecord record) throws Exception {
        List<Map<String, Object>> protocols = new ArrayList<>();
        for (String protocol : commandApi.protocolNames()) {
            protocols.add(option(protocol, protocol));
        }
        List<Map<String, Object>> types = new ArrayList<>();
        CustomEventRules.conditionTypes().forEach((id, title) -> types.add(option(id, title)));
        Map<String, Object> result = new LinkedHashMap<>();
        if (record != null) {
            result.put("item", customEventItem(record));
        }
        result.put("protocols", protocols);
        result.put("types", types);
        result.put("status", 1);
        return result;
    }

    private Object saveCustomEvent(GpswoxRequest request, ApiRecord existing) throws Exception {
        GpswoxParams params = request.getParams();
        ApiRecord record = existing != null ? existing : new ApiRecord();
        if (params.contains("protocol")) {
            String protocol = params.getString("protocol");
            if (protocol == null || protocol.isEmpty()) {
                record.getAttributes().remove("protocol");
            } else if (!protocol.matches("[a-z0-9]{1,32}")) {
                throw GpswoxException.validation("protocol", "The selected protocol is invalid.");
            } else {
                record.getAttributes().put("protocol", protocol);
            }
        } else if (existing == null) {
            throw GpswoxException.required("protocol");
        }
        String message = params.getString("message");
        if (message != null && !message.isEmpty()) {
            if (message.length() > 255) {
                throw GpswoxException.validation("message", "The message may not be greater than 255 characters.");
            }
            record.getAttributes().put("message", message);
        } else if (existing == null) {
            throw GpswoxException.required("message");
        }
        List<Map<String, Object>> conditions = new ArrayList<>();
        for (GpswoxParams condition : params.getMaps("conditions")) {
            conditions.add(condition(condition.getString("tag"), condition.getString("type"),
                    condition.getString("tag_value")));
        }
        if (conditions.isEmpty() && params.contains("tag")) {
            List<String> tags = params.getStrings("tag");
            List<String> types = params.getStrings("type");
            List<String> values = params.getStrings("tag_value");
            for (int i = 0; i < tags.size(); i++) {
                conditions.add(condition(tags.get(i), i < types.size() ? types.get(i) : "1",
                        i < values.size() ? values.get(i) : ""));
            }
        }
        if (!conditions.isEmpty()) {
            record.getAttributes().put("conditions", conditions);
        } else if (existing == null) {
            throw GpswoxException.required("conditions");
        }
        for (String key : List.of("always", "alawys", "show_always")) {
            if (params.contains(key)) {
                record.getAttributes().put("always", params.getBoolean(key, false));
            }
        }
        saveRecord(request, ApiRecord.TYPE_CUSTOM_EVENT, record, existing == null);
        alertEngine.invalidateCustomEvents();
        return ok("id", record.getId(), "item", customEventItem(record));
    }

    private static Map<String, Object> condition(String tag, String type, String value) {
        if (tag == null || !tag.matches("[A-Za-z_][A-Za-z0-9_]{0,63}")) {
            throw GpswoxException.validation("conditions", "Each condition needs a parameter name as tag.");
        }
        if (type == null || !CustomEventRules.conditionTypes().containsKey(type)) {
            throw GpswoxException.validation("conditions", "Unknown condition type " + type);
        }
        String text = value != null ? value : "";
        if (text.length() > 100) {
            throw GpswoxException.validation("conditions", "The condition value is too long.");
        }
        return map("tag", tag, "type", type, "tag_value", text);
    }

    private Object destroyCustomEvent(GpswoxRequest request) throws Exception {
        return deleteRecord(request, requestCustomEvent(request));
    }

}
