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
package org.traccar.alert;

import org.traccar.model.ApiRecord;
import org.traccar.model.Position;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Custom events defined with the GPSWOX API: a protocol and a list of conditions on position values, for example
 * {@code {"tag": "battery", "type": "3", "tag_value": "11.5"}}. All conditions must match.
 */
public final class CustomEventRules {

    public static final String TYPE_EQUALS = "1";
    public static final String TYPE_GREATER = "2";
    public static final String TYPE_LESS = "3";
    public static final String TYPE_NOT_EQUALS = "4";
    public static final String TYPE_CONTAINS = "5";

    private static final double KNOTS_TO_KMH = 1.852;

    private CustomEventRules() {
    }

    public static Map<String, String> conditionTypes() {
        Map<String, String> result = new LinkedHashMap<>();
        result.put(TYPE_EQUALS, "Equals to (=)");
        result.put(TYPE_GREATER, "Greater than (>)");
        result.put(TYPE_LESS, "Less than (<)");
        result.put(TYPE_NOT_EQUALS, "Not equal (!=)");
        result.put(TYPE_CONTAINS, "Contains");
        return result;
    }

    private static Object value(Position position, String tag) {
        return switch (tag) {
            case "speed" -> position.getSpeed() * KNOTS_TO_KMH;
            case "altitude" -> position.getAltitude();
            case "course" -> position.getCourse();
            case "latitude" -> position.getLatitude();
            case "longitude" -> position.getLongitude();
            case "valid" -> position.getValid();
            case "protocol" -> position.getProtocol();
            default -> position.getAttributes().get(tag);
        };
    }

    private static Double number(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof Boolean bool) {
            return bool ? 1.0 : 0.0;
        }
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        if (text.equalsIgnoreCase("true")) {
            return 1.0;
        } else if (text.equalsIgnoreCase("false")) {
            return 0.0;
        }
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static boolean same(Object actual, String expected) {
        Double first = number(actual);
        Double second = number(expected);
        if (first != null && second != null) {
            return Math.abs(first - second) < 1e-9;
        }
        return String.valueOf(actual).trim().equalsIgnoreCase(expected.trim());
    }

    public static boolean compare(Object actual, String type, String expected) {
        Double first = number(actual);
        Double second = number(expected);
        return switch (type) {
            case TYPE_EQUALS -> same(actual, expected);
            case TYPE_NOT_EQUALS -> !same(actual, expected);
            case TYPE_GREATER -> first != null && second != null && first > second;
            case TYPE_LESS -> first != null && second != null && first < second;
            case TYPE_CONTAINS -> String.valueOf(actual).toLowerCase(Locale.ROOT)
                    .contains(expected.toLowerCase(Locale.ROOT));
            default -> false;
        };
    }

    public static boolean matches(ApiRecord record, Position position) {
        String protocol = record.getString("protocol");
        if (protocol != null && !protocol.isEmpty() && !protocol.equals(position.getProtocol())) {
            return false;
        }
        Object conditions = record.getAttributes().get("conditions");
        if (!(conditions instanceof List<?> list) || list.isEmpty()) {
            return false;
        }
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> condition) || condition.get("tag") == null) {
                return false;
            }
            Object actual = value(position, String.valueOf(condition.get("tag")));
            Object expected = condition.get("tag_value");
            if (actual == null || !compare(actual, String.valueOf(condition.get("type")),
                    expected != null ? String.valueOf(expected) : "")) {
                return false;
            }
        }
        return true;
    }

}
