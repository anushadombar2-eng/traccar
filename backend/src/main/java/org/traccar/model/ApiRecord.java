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
package org.traccar.model;

import org.traccar.storage.StorageName;

import java.util.Date;

/**
 * Record of the GPSWOX compatible API that has no Traccar counterpart, for example tags, companies, task sets,
 * call actions, custom events and broadcast messages. The record belongs to the user in {@code userId}; the
 * fields are kept in the attributes.
 */
@StorageName("tc_api_records")
public class ApiRecord extends ExtendedModel {

    public static final String TYPE_TAG = "tag";
    public static final String TYPE_COMPANY = "company";
    public static final String TYPE_TASK_SET = "taskSet";
    public static final String TYPE_CALL_ACTION = "callAction";
    public static final String TYPE_CUSTOM_EVENT = "customEvent";
    public static final String TYPE_BROADCAST = "broadcastMessage";
    public static final String TYPE_REPORT = "report";

    private String type;

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    private long userId;

    public long getUserId() {
        return userId;
    }

    public void setUserId(long userId) {
        this.userId = userId;
    }

    private Date created;

    public Date getCreated() {
        return created;
    }

    public void setCreated(Date created) {
        this.created = created;
    }

    private Date updated;

    public Date getUpdated() {
        return updated;
    }

    public void setUpdated(Date updated) {
        this.updated = updated;
    }

}
