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

import org.traccar.database.NotificationManager;
import org.traccar.model.Device;
import org.traccar.model.Event;
import org.traccar.model.Position;
import org.traccar.model.Task;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tasks: pickup and delivery jobs of an object. GPSWOX fields without a Traccar column are task attributes.
 */
@Singleton
public class TaskApi extends GpswoxModule {

    private static final String[] STATUSES = {"Pending", "In progress", "Completed", "Failed"};
    private static final String[] STATUS_TITLES = {"New", "In progress", "Completed", "Failed"};
    private static final String[] PRIORITIES = {"Low", "Normal", "High"};

    private static final String[][] TEXT_FIELDS = {
        {"pickup_address", "pickupAddress"}, {"delivery_address", "deliveryAddress"},
        {"invoice_number", "invoiceNumber"}};
    private static final String[][] NUMBER_FIELDS = {
        {"pickup_address_lat", "pickupLatitude"}, {"pickup_address_lng", "pickupLongitude"},
        {"delivery_address_lat", "deliveryLatitude"}, {"delivery_address_lng", "deliveryLongitude"}};
    private static final String[][] TIME_FIELDS = {
        {"pickup_time_from", "pickupTimeFrom"}, {"pickup_time_to", "pickupTimeTo"},
        {"delivery_time_from", "deliveryTimeFrom"}};

    @Inject
    private NotificationManager notificationManager;

    @Override
    public void register(GpswoxRouter router) {
        router.add("GET", "get_tasks", this::getTasks);
        router.add("GET", "get_task/{id}", this::getTask);
        router.add("POST", "add_task", request -> saveTask(request, null));
        router.add("POST,PUT", "edit_task/{id}", this::editTask);
        router.add("POST,GET,DELETE", "destroy_task", this::destroyTask);
        router.add("GET", "get_tasks_statuses", this::statuses);
        router.add("GET", "get_tasks_priorities", this::priorities);
        router.add("GET", "get_task_signature/{taskStatusId}",
                request -> {
                    throw GpswoxException.notFound("Task signature not found");
                });
    }

    static int statusId(String status) {
        for (int i = 0; i < STATUSES.length; i++) {
            if (STATUSES[i].equalsIgnoreCase(status)) {
                return i + 1;
            }
        }
        return 1;
    }

    private Map<String, Object> taskItem(GpswoxRequest request, Task task) throws Exception {
        GpswoxFormat format = format(request);
        Map<String, Object> item = map(
                "id", task.getId(),
                "user_id", request.getUserId(),
                "device_id", task.getDeviceId() > 0 ? task.getDeviceId() : null,
                "title", task.getTitle(),
                "comment", text(task.getDescription()),
                "priority", task.getInteger("priority", 2),
                "status", statusId(task.getStatus()),
                "status_title", STATUS_TITLES[statusId(task.getStatus()) - 1]);
        for (String[] field : TEXT_FIELDS) {
            item.put(field[0], task.getString(field[1], ""));
        }
        for (String[] field : NUMBER_FIELDS) {
            item.put(field[0], task.hasAttribute(field[1]) ? task.getDouble(field[1]) : null);
        }
        for (String[] field : TIME_FIELDS) {
            String value = task.getString(field[1]);
            item.put(field[0], value != null ? format.dateTime(new Date(Long.parseLong(value))) : null);
        }
        item.put("delivery_time_to", format.dateTime(task.getDueDate()));
        item.put("created_at", task.hasAttribute("created")
                ? format.dateTime(new Date(task.getLong("created"))) : null);
        item.put("updated_at", task.hasAttribute("updated")
                ? format.dateTime(new Date(task.getLong("updated"))) : null);
        List<Map<String, Object>> statuses = new ArrayList<>();
        Object history = task.getAttributes().get("statusHistory");
        if (history instanceof List<?> list) {
            for (Object entry : list) {
                if (entry instanceof Map<?, ?> status) {
                    Object time = status.get("time");
                    statuses.add(map(
                            "id", status.get("id"),
                            "task_id", task.getId(),
                            "status", status.get("status"),
                            "comment", status.get("comment"),
                            "created_at", time instanceof Number number ? format.dateTime(new Date(number.longValue()))
                                    : null));
                }
            }
        }
        item.put("statuses", statuses);
        return item;
    }

    private Object getTasks(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        GpswoxFormat format = format(request);
        Long deviceId = params.getLong("search_device_id");
        Long status = params.getLong("search_task_status");
        Date from = params.getDate("search_time_from", format.getZone());
        Date to = params.getDate("search_time_to", format.getZone());
        String invoice = params.getString("search_invoice_number");
        List<Map<String, Object>> items = new ArrayList<>();
        for (Task task : userObjects(request.getUserId(), Task.class)) {
            Date due = task.getDueDate();
            if (deviceId != null && task.getDeviceId() != deviceId
                    || status != null && statusId(task.getStatus()) != status
                    || from != null && (due == null || due.before(from))
                    || to != null && (due == null || due.after(to))
                    || invoice != null && !invoice.isEmpty() && !task.getString("invoiceNumber", "")
                    .toLowerCase(Locale.ROOT).contains(invoice.toLowerCase(Locale.ROOT))) {
                continue;
            }
            items.add(taskItem(request, task));
        }
        return ok("items", paginated(items, params, 50, "/api/get_tasks"));
    }

    private Task requestTask(GpswoxRequest request) throws Exception {
        Long id = request.getPathParam("id") != null ? request.getPathId("id") : request.getParams().getLong("id");
        if (id == null) {
            id = request.getParams().getLong("task_id");
        }
        return requireObject(request, Task.class, id, "id");
    }

    private Object getTask(GpswoxRequest request) throws Exception {
        return ok("item", taskItem(request, requestTask(request)));
    }

    private Object editTask(GpswoxRequest request) throws Exception {
        return saveTask(request, requestTask(request));
    }

    private void notifyStatus(Task task, String previousStatus) {
        if (task.getDeviceId() > 0 && task.getStatus() != null && !task.getStatus().equals(previousStatus)) {
            Event event = new Event(Event.TYPE_ALERT_TASK_STATUS, task.getDeviceId());
            event.set("taskId", task.getId());
            event.set("taskTitle", task.getTitle());
            event.set("status", task.getStatus());
            Map<Event, Position> events = new HashMap<>();
            events.put(event, null);
            notificationManager.updateEvents(events);
        }
    }

    @SuppressWarnings("unchecked")
    private Object saveTask(GpswoxRequest request, Task existing) throws Exception {
        GpswoxParams params = request.getParams();
        GpswoxFormat format = format(request);
        Task task = existing != null ? existing : new Task();
        String previousStatus = existing != null ? existing.getStatus() : null;
        String title = params.getString("title");
        if (title != null && !title.isEmpty()) {
            task.setTitle(title);
        } else if (existing == null) {
            throw GpswoxException.required("title");
        }
        if (params.contains("device_id")) {
            long deviceId = params.getLong("device_id", 0);
            if (deviceId > 0) {
                requireObject(request, Device.class, deviceId, "device_id");
            }
            task.setDeviceId(deviceId);
        } else if (existing == null) {
            throw GpswoxException.required("device_id");
        }
        if (params.contains("comment")) {
            task.setDescription(blankToNull(params.getString("comment")));
        }
        if (params.has("status")) {
            long status = params.getLong("status", 1);
            if (status < 1 || status > STATUSES.length) {
                throw GpswoxException.validation("status", "The selected status is invalid.");
            }
            task.setStatus(STATUSES[(int) status - 1]);
        } else if (existing == null) {
            task.setStatus(STATUSES[0]);
        }
        if (params.has("priority")) {
            long priority = params.getLong("priority", 2);
            task.getAttributes().put("priority", Math.max(1, Math.min(PRIORITIES.length, priority)));
        }
        for (String[] field : TEXT_FIELDS) {
            if (params.contains(field[0])) {
                String value = params.getString(field[0]);
                if (value == null || value.isEmpty()) {
                    task.getAttributes().remove(field[1]);
                } else {
                    task.getAttributes().put(field[1], value);
                }
            }
        }
        for (String[] field : NUMBER_FIELDS) {
            if (params.contains(field[0])) {
                Double value = params.getDouble(field[0]);
                if (value == null) {
                    task.getAttributes().remove(field[1]);
                } else {
                    task.getAttributes().put(field[1], value);
                }
            }
        }
        for (String[] field : TIME_FIELDS) {
            if (params.contains(field[0])) {
                Date value = params.getDate(field[0], format.getZone());
                if (value == null) {
                    task.getAttributes().remove(field[1]);
                } else {
                    task.getAttributes().put(field[1], String.valueOf(value.getTime()));
                }
            }
        }
        if (params.contains("delivery_time_to")) {
            task.setDueDate(params.getStoredDate("delivery_time_to", format.getZone()));
        }
        long now = System.currentTimeMillis();
        if (existing == null) {
            task.getAttributes().put("created", now);
        }
        task.getAttributes().put("updated", now);
        if (!task.getStatus().equals(previousStatus)) {
            List<Object> history = new ArrayList<>();
            if (task.getAttributes().get("statusHistory") instanceof List<?> list) {
                history.addAll(list);
            }
            history.add(map("id", history.size() + 1, "status", statusId(task.getStatus()),
                    "comment", params.getString("status_comment", ""), "time", now));
            task.getAttributes().put("statusHistory", history);
        }
        if (existing == null) {
            create(request, task);
        } else {
            update(request, task);
        }
        notifyStatus(task, previousStatus);
        return ok("id", task.getId(), "item", taskItem(request, task));
    }

    private Object destroyTask(GpswoxRequest request) throws Exception {
        List<Long> ids = request.getParams().getIds("id");
        if (ids.isEmpty()) {
            ids = request.getParams().getIds("task_id");
        }
        if (ids.isEmpty()) {
            throw GpswoxException.required("id");
        }
        for (long id : ids) {
            requireObject(request, Task.class, id, "id");
            remove(request, Task.class, id);
        }
        return ok();
    }

    private Object statuses(GpswoxRequest request) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (int i = 0; i < STATUS_TITLES.length; i++) {
            items.add(map("id", i + 1, "title", STATUS_TITLES[i], "value", STATUSES[i]));
        }
        return ok("items", items);
    }

    private Object priorities(GpswoxRequest request) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (int i = 0; i < PRIORITIES.length; i++) {
            items.add(map("id", i + 1, "title", PRIORITIES[i]));
        }
        return ok("items", items);
    }

}
