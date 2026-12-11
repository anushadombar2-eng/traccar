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
package org.traccar.handler.events;

import org.traccar.alert.AlertEngine;
import org.traccar.alert.AlertRules;
import org.traccar.model.Device;
import org.traccar.model.Event;
import org.traccar.model.Notification;
import org.traccar.model.Position;
import org.traccar.session.cache.CacheManager;

import jakarta.inject.Inject;
import java.util.List;

/**
 * Position based rules of alerts: overspeed with duration, stop, move, ignition and idle durations, start of
 * movement and stops at points of interest.
 */
public class AlertEventHandler extends BaseEventHandler {

    private final CacheManager cacheManager;
    private final AlertEngine alertEngine;

    @Inject
    public AlertEventHandler(CacheManager cacheManager, AlertEngine alertEngine) {
        this.cacheManager = cacheManager;
        this.alertEngine = alertEngine;
    }

    @Override
    public void onPosition(Position position, Callback callback) {
        Device device = cacheManager.getObject(Device.class, position.getDeviceId());
        if (device == null) {
            return;
        }
        List<Notification> notifications = cacheManager.getDeviceNotifications(device.getId()).stream()
                .filter(notification -> AlertRules.POSITION_RULES.contains(notification.getType())
                        || Event.TYPE_ALERT_CUSTOM.equals(notification.getType()))
                .toList();
        if (!notifications.isEmpty()) {
            for (Event event : alertEngine.onPosition(device, position, notifications)) {
                callback.eventDetected(event);
            }
        }
    }

}
