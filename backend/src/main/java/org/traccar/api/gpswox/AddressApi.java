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

import org.traccar.geocoder.Geocoder;
import org.traccar.helper.WebHelper;
import org.traccar.model.Geofence;

import jakarta.annotation.Nullable;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import jakarta.ws.rs.client.Client;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Addresses: reverse geocoding with the server geocoder and address search with OpenStreetMap Nominatim.
 */
@Singleton
public class AddressApi extends GpswoxModule {

    private static final String SEARCH_URL = "https://nominatim.openstreetmap.org/search";
    private static final int PUBLIC_LIMIT = 30;
    private static final long WINDOW = TimeUnit.MINUTES.toMillis(1);

    private final Map<String, long[]> requests = new ConcurrentHashMap<>();

    @Inject
    @Nullable
    private Geocoder geocoder;

    @Inject
    private Client client;

    @Override
    public void register(GpswoxRouter router) {
        router.add("GET", "address", this::address);
        router.add("GET", "address/reverse", this::reverse);
        router.add("GET", "address/search", request -> search(request, 1));
        router.add("GET", "address/autocomplete", request -> search(request, 5));
        router.open("GET", "geo_address", this::geoAddress);
    }

    private double coordinate(GpswoxParams params, String key, String alternative, double limit) {
        Double value = params.getDouble(key);
        if (value == null && alternative != null) {
            value = params.getDouble(alternative);
        }
        if (value == null) {
            throw GpswoxException.required(key);
        }
        if (Math.abs(value) > limit) {
            throw GpswoxException.validation(key, "The " + key + " is out of range.");
        }
        return value;
    }

    private String geocode(double latitude, double longitude) {
        if (geocoder == null) {
            return null;
        }
        try {
            return geocoder.getAddress(latitude, longitude, null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private Map<String, Object> location(double latitude, double longitude, String address) {
        return map(
                "id", null,
                "place_id", null,
                "lat", String.valueOf(latitude),
                "lng", String.valueOf(longitude),
                "address", address != null ? address : "",
                "country", "",
                "country_code", "",
                "state", "",
                "city", "",
                "road", "",
                "house", "",
                "zip", "",
                "type", "");
    }

    private Object address(GpswoxRequest request) throws Exception {
        GpswoxParams params = request.getParams();
        double latitude = coordinate(params, "lat", "latitude", 90);
        double longitude = coordinate(params, "lng", "lon", 180);
        for (Geofence geofence : userObjects(request.getUserId(), Geofence.class)) {
            if (!geofence.getArea().startsWith("LINESTRING")
                    && geofence.getGeometry().containsPoint(latitude, longitude)) {
                return ok("address", geofence.getName(), "geofence_id", geofence.getId());
            }
        }
        String address = geocode(latitude, longitude);
        return ok("address", address != null ? address : "-");
    }

    private Object reverse(GpswoxRequest request) {
        GpswoxParams params = request.getParams();
        double latitude = coordinate(params, "lat", "latitude", 90);
        double longitude = coordinate(params, "lng", "lon", 180);
        String address = geocode(latitude, longitude);
        if (address == null) {
            return map("status", 0, "message", "Address not found", "location", null);
        }
        return ok("location", location(latitude, longitude, address));
    }

    @SuppressWarnings("unchecked")
    private Object search(GpswoxRequest request, int limit) {
        String query = request.getParams().getString("q");
        if (query == null || query.isBlank()) {
            throw GpswoxException.required("q");
        }
        if (query.length() > 200) {
            throw GpswoxException.validation("q", "The query is too long.");
        }
        String language = request.getParams().getString("lang", "en");
        List<Map<String, Object>> results;
        try {
            results = client.target(SEARCH_URL)
                    .queryParam("format", "json")
                    .queryParam("addressdetails", "1")
                    .queryParam("limit", limit)
                    .queryParam("q", query)
                    .queryParam("accept-language", language.matches("[a-zA-Z-]{2,10}") ? language : "en")
                    .request()
                    .header("User-Agent", "Traccar")
                    .get(List.class);
        } catch (RuntimeException e) {
            return map("status", 0, "message", "Address search is not available", "location", null);
        }
        List<Map<String, Object>> locations = new ArrayList<>();
        for (Map<String, Object> result : results) {
            Map<String, Object> details = result.get("address") instanceof Map<?, ?> map
                    ? (Map<String, Object>) map : Map.of();
            Map<String, Object> location = map(
                    "id", result.get("osm_id"),
                    "place_id", result.get("place_id"),
                    "lat", result.get("lat"),
                    "lng", result.get("lon"),
                    "address", result.get("display_name"),
                    "country", details.getOrDefault("country", ""),
                    "country_code", details.getOrDefault("country_code", ""),
                    "state", details.getOrDefault("state", ""),
                    "city", details.getOrDefault("city", details.getOrDefault("town", details.getOrDefault(
                            "village", ""))),
                    "road", details.getOrDefault("road", ""),
                    "house", details.getOrDefault("house_number", ""),
                    "zip", details.getOrDefault("postcode", ""),
                    "type", result.get("type"));
            locations.add(location);
        }
        if (limit == 1) {
            return locations.isEmpty()
                    ? map("status", 0, "message", "Address not found", "location", null)
                    : ok("location", locations.get(0));
        }
        return locations;
    }

    private boolean allowed(String address) {
        long now = System.currentTimeMillis();
        requests.entrySet().removeIf(entry -> now - entry.getValue()[0] > WINDOW);
        long[] window = requests.computeIfAbsent(address, key -> new long[] {now, 0});
        synchronized (window) {
            if (now - window[0] > WINDOW) {
                window[0] = now;
                window[1] = 0;
            }
            window[1]++;
            return window[1] <= PUBLIC_LIMIT;
        }
    }

    private Object geoAddress(GpswoxRequest request) {
        if (request.getUserId() == 0
                && !allowed(WebHelper.retrieveRemoteAddress(request.getServletRequest()))) {
            throw new GpswoxException(429, "Too many requests");
        }
        GpswoxParams params = request.getParams();
        double latitude = coordinate(params, "lat", "latitude", 90);
        double longitude = coordinate(params, "lon", "lng", 180);
        String address = geocode(latitude, longitude);
        return address != null ? address : "-";
    }

}
