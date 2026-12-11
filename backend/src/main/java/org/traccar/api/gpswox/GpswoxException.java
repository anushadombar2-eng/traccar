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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Error answered in the GPSWOX format: {@code {"status": 0, "message": "..."}} with an HTTP status code.
 */
public class GpswoxException extends RuntimeException {

    private final int status;
    private final Map<String, Object> body;

    public GpswoxException(int status, String message) {
        this(status, message, null);
    }

    public GpswoxException(int status, String message, Map<String, List<String>> errors) {
        super(message);
        this.status = status;
        body = new LinkedHashMap<>();
        body.put("status", 0);
        body.put("message", message);
        if (errors != null) {
            body.put("errors", errors);
        }
    }

    public int getStatus() {
        return status;
    }

    public Map<String, Object> getBody() {
        return body;
    }

    public static GpswoxException notFound(String message) {
        return new GpswoxException(404, message);
    }

    public static GpswoxException forbidden(String message) {
        return new GpswoxException(403, message);
    }

    public static GpswoxException badRequest(String message) {
        return new GpswoxException(400, message);
    }

    public static GpswoxException validation(String field, String message) {
        return new GpswoxException(422, message, Map.of(field, List.of(message)));
    }

    public static GpswoxException required(String field) {
        return validation(field, "The " + field.replace('_', ' ') + " field is required.");
    }

    public static GpswoxException unsupported(String feature) {
        return new GpswoxException(404, feature + " is not available on this server.");
    }

}
