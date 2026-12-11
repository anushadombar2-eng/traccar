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
package org.traccar.schedule;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.traccar.alert.AlertEngine;
import org.traccar.database.NotificationManager;

import jakarta.inject.Inject;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Runs the scheduled part of rule based alerts every minute.
 */
public class TaskAlertRules extends SingleScheduleTask {

    private static final Logger LOGGER = LoggerFactory.getLogger(TaskAlertRules.class);

    private static final long CHECK_PERIOD_SECONDS = 60;

    private final AlertEngine alertEngine;
    private final NotificationManager notificationManager;

    @Inject
    public TaskAlertRules(AlertEngine alertEngine, NotificationManager notificationManager) {
        this.alertEngine = alertEngine;
        this.notificationManager = notificationManager;
    }

    @Override
    public void schedule(ScheduledExecutorService executor) {
        executor.scheduleAtFixedRate(this, CHECK_PERIOD_SECONDS, CHECK_PERIOD_SECONDS, TimeUnit.SECONDS);
    }

    @Override
    public void run() {
        try {
            var events = alertEngine.check(System.currentTimeMillis());
            if (!events.isEmpty()) {
                notificationManager.updateEvents(events);
            }
        } catch (Exception e) {
            LOGGER.warn("Alert rules check failed", e);
        }
    }

}
