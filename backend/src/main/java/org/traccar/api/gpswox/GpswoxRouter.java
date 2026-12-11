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

import com.google.inject.Injector;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Route table of the GPSWOX compatible API. Paths follow the original API, for example {@code get_devices} or
 * {@code devices/{device_id}/alerts}.
 */
@Singleton
public class GpswoxRouter {

    @FunctionalInterface
    public interface Handler {
        Object handle(GpswoxRequest request) throws Exception;
    }

    public record Route(Set<String> methods, String[] segments, boolean open, Handler handler, int literals) {
    }

    public record Match(Route route, Map<String, String> params) {
    }

    private static final List<Class<? extends GpswoxModule>> MODULES = List.of(
            AccountApi.class,
            DeviceApi.class,
            HistoryApi.class,
            EventApi.class,
            AlertApi.class,
            GeofenceApi.class,
            CommandApi.class,
            DriverApi.class,
            SensorApi.class,
            ServiceApi.class,
            TaskApi.class,
            SharingApi.class,
            ReportApi.class,
            AddressApi.class,
            AdminApi.class,
            RecordApi.class,
            OtherApi.class);

    private final List<Route> routes = new ArrayList<>();
    private final Set<String> firstSegments = new HashSet<>();

    @Inject
    public GpswoxRouter(Injector injector) {
        for (Class<? extends GpswoxModule> module : MODULES) {
            injector.getInstance(module).register(this);
        }
    }

    private static String[] split(String path) {
        String trimmed = path.replaceAll("^/+|/+$", "");
        return trimmed.isEmpty() ? new String[0] : trimmed.split("/");
    }

    private void add(String methods, String pattern, boolean open, Handler handler) {
        String[] segments = split(pattern);
        int literals = (int) Arrays.stream(segments).filter(segment -> !segment.startsWith("{")).count();
        Set<String> methodSet = new HashSet<>();
        for (String method : methods.split(",")) {
            methodSet.add(method.trim().toUpperCase(Locale.ROOT));
        }
        routes.add(new Route(methodSet, segments, open, handler, literals));
        if (segments.length > 0) {
            firstSegments.add(segments[0]);
        }
    }

    /**
     * Route that needs an authenticated user.
     */
    public void add(String methods, String pattern, Handler handler) {
        add(methods, pattern, false, handler);
    }

    /**
     * Route that is available without authentication.
     */
    public void open(String methods, String pattern, Handler handler) {
        add(methods, pattern, true, handler);
    }

    private static Map<String, String> matchSegments(String[] pattern, String[] path) {
        if (pattern.length != path.length) {
            return null;
        }
        Map<String, String> params = new HashMap<>();
        for (int i = 0; i < pattern.length; i++) {
            if (pattern[i].startsWith("{") && pattern[i].endsWith("}")) {
                params.put(pattern[i].substring(1, pattern[i].length() - 1), path[i]);
            } else if (!pattern[i].equals(path[i])) {
                return null;
            }
        }
        return params;
    }

    /**
     * Best matching route, preferring routes with more fixed segments.
     */
    public Match match(String method, String path) {
        String[] segments = split(path);
        Match best = null;
        for (Route route : routes) {
            if (!route.methods().contains(method)) {
                continue;
            }
            Map<String, String> params = matchSegments(route.segments(), segments);
            if (params != null && (best == null || route.literals() > best.route().literals())) {
                best = new Match(route, params);
            }
        }
        return best;
    }

    public boolean exists(String path) {
        String[] segments = split(path);
        return routes.stream().anyMatch(route -> matchSegments(route.segments(), segments) != null);
    }

    public boolean handles(String firstSegment) {
        return firstSegments.contains(firstSegment);
    }

}
