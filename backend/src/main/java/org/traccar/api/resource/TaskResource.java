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
package org.traccar.api.resource;

import org.traccar.api.SimpleObjectResource;
import org.traccar.database.NotificationManager;
import org.traccar.model.Device;
import org.traccar.model.Event;
import org.traccar.model.Position;
import org.traccar.model.Task;
import org.traccar.storage.StorageException;
import org.traccar.storage.query.Columns;
import org.traccar.storage.query.Condition;
import org.traccar.storage.query.Request;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Path("tasks")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class TaskResource extends SimpleObjectResource<Task> {

    @Inject
    private NotificationManager notificationManager;

    public TaskResource() {
        super(Task.class, "id", List.of("title", "description"));
    }

    private void checkDevice(long deviceId) throws StorageException {
        if (deviceId > 0) {
            permissionsService.checkPermission(Device.class, getUserId(), deviceId);
        }
    }

    // Task status alerts, the event is linked to the object of the task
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

    @Override
    public Response add(Task entity) throws Exception {
        checkDevice(entity.getDeviceId());
        Response response = super.add(entity);
        notifyStatus(entity, null);
        return response;
    }

    @Override
    public Response update(Task entity) throws Exception {
        checkDevice(entity.getDeviceId());
        Task before = storage.getObject(Task.class, new Request(
                new Columns.Include("status"), new Condition.Equals("id", entity.getId())));
        Response response = super.update(entity);
        notifyStatus(entity, before != null ? before.getStatus() : null);
        return response;
    }

}
