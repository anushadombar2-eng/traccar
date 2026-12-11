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

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.ws.rs.core.MultivaluedMap;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Request parameters of the GPSWOX compatible API. Values from the query string, form, multipart and JSON
 * bodies are merged. Keys use the PHP notation of the original API, for example {@code devices[]=1} or
 * {@code polygon[0][lat]=54.9}, and become nested maps.
 */
public final class GpswoxParams {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd H:mm[:ss]");

    /**
     * Range of dates that fit into SQL TIMESTAMP columns on every supported database (MySQL stops at 2038-01-19).
     * One day of margin on both ends covers any time zone and the end-of-day adjustment of expiration dates.
     */
    public static final Date MIN_STORED_DATE = new Date(86400000L);
    public static final Date MAX_STORED_DATE = Date.from(OffsetDateTime.parse("2037-12-31T00:00:00Z").toInstant());

    private final Map<String, Object> values;
    private final ObjectMapper objectMapper;

    public GpswoxParams(Map<String, Object> values, ObjectMapper objectMapper) {
        this.values = values;
        this.objectMapper = objectMapper;
    }

    public static GpswoxParams parse(
            MultivaluedMap<String, String> query, Map<String, String[]> servletParameters,
            String contentType, byte[] body, ObjectMapper objectMapper) {

        GpswoxParams params = new GpswoxParams(new LinkedHashMap<>(), objectMapper);
        query.forEach((key, list) -> list.forEach(value -> params.put(key, value)));

        String type = contentType != null ? contentType.toLowerCase(Locale.ROOT) : "";
        String text = body != null ? new String(body, StandardCharsets.UTF_8).trim() : "";
        if (type.startsWith("multipart/form-data") && body != null) {
            params.parseMultipart(contentType, body);
        } else if (type.contains("json") || text.startsWith("{")) {
            if (!text.isEmpty()) {
                try {
                    params.values.putAll(objectMapper.readValue(text, MAP_TYPE));
                } catch (IOException e) {
                    throw new IllegalArgumentException("Invalid JSON body");
                }
            }
        } else if (!text.isEmpty()) {
            params.parseForm(text);
        } else if (servletParameters != null && type.startsWith("application/x-www-form-urlencoded")) {
            // The servlet container can read the form before the API does
            servletParameters.forEach((key, list) -> {
                if (!query.containsKey(key)) {
                    for (String value : list) {
                        params.put(key, value);
                    }
                }
            });
        }
        return params;
    }

    private void parseForm(String text) {
        for (String pair : text.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int index = pair.indexOf('=');
            String key = index >= 0 ? pair.substring(0, index) : pair;
            String value = index >= 0 ? pair.substring(index + 1) : "";
            put(URLDecoder.decode(key, StandardCharsets.UTF_8), URLDecoder.decode(value, StandardCharsets.UTF_8));
        }
    }

    private void parseMultipart(String contentType, byte[] body) {
        int boundaryIndex = contentType.toLowerCase(Locale.ROOT).indexOf("boundary=");
        if (boundaryIndex < 0) {
            return;
        }
        String boundary = contentType.substring(boundaryIndex + 9).split(";")[0].trim().replace("\"", "");
        String content = new String(body, StandardCharsets.ISO_8859_1);
        for (String part : content.split("--" + Pattern.quote(boundary))) {
            int headerEnd = part.indexOf("\r\n\r\n");
            if (headerEnd < 0) {
                continue;
            }
            String headers = part.substring(0, headerEnd);
            String data = part.substring(headerEnd + 4);
            if (data.endsWith("\r\n")) {
                data = data.substring(0, data.length() - 2);
            }
            String name = headerValue(headers, "name");
            if (name != null && headerValue(headers, "filename") == null) {
                put(name, new String(data.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8));
            }
        }
    }

    private static String headerValue(String headers, String key) {
        String pattern = " " + key + "=\"";
        int start = headers.indexOf(pattern);
        if (start < 0) {
            pattern = ";" + key + "=\"";
            start = headers.indexOf(pattern);
        }
        if (start < 0) {
            return null;
        }
        start += pattern.length();
        int end = headers.indexOf('"', start);
        return end > start ? headers.substring(start, end) : headers.substring(start, start);
    }

    private static List<String> parseKey(String key) {
        List<String> path = new ArrayList<>();
        int bracket = key.indexOf('[');
        if (bracket <= 0 || !key.endsWith("]")) {
            path.add(key);
            return path;
        }
        path.add(key.substring(0, bracket));
        int index = bracket;
        while (index < key.length() && key.charAt(index) == '[') {
            int end = key.indexOf(']', index);
            if (end < 0) {
                break;
            }
            path.add(key.substring(index + 1, end));
            index = end + 1;
        }
        return path;
    }

    @SuppressWarnings("unchecked")
    public void put(String key, Object value) {
        List<String> path = parseKey(key);
        Map<String, Object> container = values;
        for (int i = 0; i < path.size() - 1; i++) {
            String segment = path.get(i).isEmpty() ? String.valueOf(container.size()) : path.get(i);
            Object child = container.get(segment);
            if (!(child instanceof Map)) {
                child = new LinkedHashMap<String, Object>();
                container.put(segment, child);
            }
            container = (Map<String, Object>) child;
        }
        String last = path.get(path.size() - 1);
        container.put(last.isEmpty() ? String.valueOf(container.size()) : last, value);
    }

    public Map<String, Object> getValues() {
        return values;
    }

    public Object get(String key) {
        return values.get(key);
    }

    public boolean has(String key) {
        Object value = values.get(key);
        return value != null && !(value instanceof String text && text.isBlank());
    }

    public boolean contains(String key) {
        return values.containsKey(key);
    }

    public String getString(String key) {
        Object value = values.get(key);
        if (value == null || value instanceof Map || value instanceof Collection) {
            return null;
        }
        if (value instanceof Double number && number == Math.rint(number)) {
            return String.valueOf(number.longValue());
        }
        return String.valueOf(value).trim();
    }

    public String getString(String key, String defaultValue) {
        String value = getString(key);
        return value != null && !value.isEmpty() ? value : defaultValue;
    }

    public Long getLong(String key) {
        Double value = getDouble(key);
        return value != null ? Math.round(value) : null;
    }

    public long getLong(String key, long defaultValue) {
        Long value = getLong(key);
        return value != null ? value : defaultValue;
    }

    public int getInteger(String key, int defaultValue) {
        Long value = getLong(key);
        return value != null ? value.intValue() : defaultValue;
    }

    public Double getDouble(String key) {
        Object value = values.get(key);
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        String text = getString(key);
        if (text == null || text.isEmpty()) {
            return null;
        }
        try {
            return Double.parseDouble(text.replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public Boolean getBoolean(String key) {
        Object value = values.get(key);
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value instanceof Number number) {
            return number.doubleValue() != 0;
        }
        String text = getString(key);
        if (text == null) {
            return null;
        }
        return switch (text.toLowerCase(Locale.ROOT)) {
            case "1", "true", "on", "yes" -> true;
            case "0", "false", "off", "no", "", "null" -> false;
            default -> null;
        };
    }

    public boolean getBoolean(String key, boolean defaultValue) {
        Boolean value = getBoolean(key);
        return value != null ? value : defaultValue;
    }

    @SuppressWarnings("unchecked")
    private List<Object> toList(Object value) {
        List<Object> result = new ArrayList<>();
        if (value == null) {
            return result;
        }
        if (value instanceof Collection<?> collection) {
            result.addAll(collection);
        } else if (value instanceof Map<?, ?> map) {
            result.addAll(((Map<String, Object>) map).values());
        } else {
            String text = String.valueOf(value).trim();
            if (text.startsWith("[")) {
                try {
                    result.addAll(objectMapper.readValue(text, List.class));
                } catch (IOException e) {
                    throw new IllegalArgumentException("Invalid list value");
                }
            } else if (!text.isEmpty()) {
                for (String item : text.split(",")) {
                    if (!item.isBlank()) {
                        result.add(item.trim());
                    }
                }
            }
        }
        return result;
    }

    public List<Object> getList(String key) {
        return toList(values.get(key));
    }

    public List<String> getStrings(String key) {
        List<String> result = new ArrayList<>();
        for (Object item : getList(key)) {
            if (item != null && !(item instanceof Map)) {
                String text = item instanceof Double number && number == Math.rint(number)
                        ? String.valueOf(number.longValue()) : String.valueOf(item).trim();
                if (!text.isEmpty()) {
                    result.add(text);
                }
            }
        }
        return result;
    }

    public List<Long> getIds(String key) {
        List<Long> result = new ArrayList<>();
        for (String item : getStrings(key)) {
            try {
                long id = Math.round(Double.parseDouble(item));
                if (id > 0 && !result.contains(id)) {
                    result.add(id);
                }
            } catch (NumberFormatException e) {
                // ignore values that are not ids
            }
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    public GpswoxParams getMap(String key) {
        Object value = values.get(key);
        if (value instanceof Map<?, ?> map) {
            return new GpswoxParams((Map<String, Object>) map, objectMapper);
        }
        if (value instanceof String text && text.trim().startsWith("{")) {
            try {
                return new GpswoxParams(objectMapper.readValue(text, MAP_TYPE), objectMapper);
            } catch (IOException e) {
                throw new IllegalArgumentException("Invalid object value");
            }
        }
        return new GpswoxParams(new LinkedHashMap<>(), objectMapper);
    }

    @SuppressWarnings("unchecked")
    public List<GpswoxParams> getMaps(String key) {
        List<GpswoxParams> result = new ArrayList<>();
        for (Object item : getList(key)) {
            if (item instanceof Map<?, ?> map) {
                result.add(new GpswoxParams((Map<String, Object>) map, objectMapper));
            }
        }
        return result;
    }

    /**
     * Date or date and time in the user time zone, or an ISO-8601 timestamp.
     */
    public Date getDate(String key, ZoneId zone) {
        String text = getString(key);
        return parseDate(text, zone);
    }

    /**
     * Date that is saved into a TIMESTAMP column. Out of range values are rejected with a validation error instead
     * of failing in the database.
     */
    public Date getStoredDate(String key, ZoneId zone) {
        return parseStoredDate(key, getString(key), zone);
    }

    public static Date parseStoredDate(String field, String text, ZoneId zone) {
        Date date;
        try {
            date = parseDate(text, zone);
        } catch (IllegalArgumentException e) {
            throw GpswoxException.validation(field, "The " + field.replace('_', ' ') + " is not a valid date.");
        }
        if (date != null && (date.before(MIN_STORED_DATE) || date.after(MAX_STORED_DATE))) {
            throw GpswoxException.validation(field,
                    "The " + field.replace('_', ' ') + " must be a date between 1970-01-02 and 2037-12-31.");
        }
        return date;
    }

    public static Date parseDate(String text, ZoneId zone) {
        if (text == null || text.isEmpty() || text.startsWith("0000")) {
            return null;
        }
        try {
            if (text.matches("\\d{9,}")) {
                return new Date(Long.parseLong(text) * 1000);
            }
            if (text.length() <= 10) {
                return Date.from(LocalDate.parse(text).atStartOfDay(zone).toInstant());
            }
            if (text.contains("T")) {
                if (text.endsWith("Z") || text.matches(".*[+-]\\d{2}:?\\d{2}$")) {
                    return Date.from(OffsetDateTime.parse(text).toInstant());
                }
                return Date.from(LocalDateTime.parse(text).atZone(zone).toInstant());
            }
            return Date.from(LocalDateTime.parse(text, DATE_TIME).atZone(zone).toInstant());
        } catch (DateTimeParseException | NumberFormatException e) {
            throw new IllegalArgumentException("Invalid date: " + text);
        }
    }

}
