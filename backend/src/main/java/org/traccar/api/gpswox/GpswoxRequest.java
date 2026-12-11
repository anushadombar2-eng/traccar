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

import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;

/**
 * One call of the GPSWOX compatible API: the authenticated user, path parameters and merged request parameters.
 */
public final class GpswoxRequest {

    private final long userId;
    private final String method;
    private final String path;
    private final Map<String, String> pathParams;
    private final GpswoxParams params;
    private final HttpServletRequest servletRequest;
    private final String apiUrl;

    public GpswoxRequest(
            long userId, String method, String path, Map<String, String> pathParams, GpswoxParams params,
            HttpServletRequest servletRequest, String apiUrl) {
        this.userId = userId;
        this.method = method;
        this.path = path;
        this.pathParams = pathParams;
        this.params = params;
        this.servletRequest = servletRequest;
        this.apiUrl = apiUrl;
    }

    public long getUserId() {
        return userId;
    }

    public String getMethod() {
        return method;
    }

    public String getPath() {
        return path;
    }

    public GpswoxParams getParams() {
        return params;
    }

    public HttpServletRequest getServletRequest() {
        return servletRequest;
    }

    /**
     * Base URL of the API, for example {@code https://example.com/api/}.
     */
    public String getApiUrl() {
        return apiUrl;
    }

    public String getPathParam(String name) {
        return pathParams.get(name);
    }

    public long getPathId(String name) {
        try {
            return Long.parseLong(pathParams.get(name));
        } catch (NumberFormatException | NullPointerException e) {
            throw GpswoxException.notFound("Not found");
        }
    }

}
