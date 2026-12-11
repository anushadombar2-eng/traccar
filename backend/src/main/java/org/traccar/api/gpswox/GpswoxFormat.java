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

import org.traccar.helper.model.UserUtil;
import org.traccar.model.Server;
import org.traccar.model.User;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;

/**
 * Units and time zone of the user, as the GPSWOX API reports them: dates as {@code yyyy-MM-dd HH:mm:ss} in the
 * user time zone, speed in kph or mph, distance in km or mi.
 */
public final class GpswoxFormat {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private static final double KNOTS_TO_KMH = 1.852;
    private static final double KNOTS_TO_MPH = 1.150779;
    private static final double METERS_IN_MILE = 1609.344;
    private static final double METERS_IN_NAUTICAL_MILE = 1852;
    private static final double METERS_TO_FEET = 3.28084;
    private static final double LITERS_IN_GALLON = 3.785411784;

    private final ZoneId zone;
    private final String distanceUnit;
    private final String altitudeUnit;
    private final String volumeUnit;

    public GpswoxFormat(Server server, User user) {
        zone = UserUtil.getTimezone(server, user).toZoneId();
        distanceUnit = UserUtil.getDistanceUnit(server, user);
        String altitude = user.getString("altitudeUnit");
        altitudeUnit = altitude != null ? altitude : server.getString("altitudeUnit", "m");
        volumeUnit = UserUtil.getVolumeUnit(server, user);
    }

    public ZoneId getZone() {
        return zone;
    }

    public String dateTime(Date date) {
        return date != null ? DATE_TIME.format(date.toInstant().atZone(zone)) : null;
    }

    public String date(Date date) {
        return date != null ? DATE.format(date.toInstant().atZone(zone)) : null;
    }

    public static long timestamp(Date date) {
        return date != null ? date.getTime() / 1000 : 0;
    }

    public static double round(double value, int digits) {
        double scale = Math.pow(10, digits);
        return Math.round(value * scale) / scale;
    }

    /**
     * Unit of distance in GPSWOX terms: km, mi or nm.
     */
    public String distanceUnit() {
        return switch (distanceUnit) {
            case "mi" -> "mi";
            case "nmi" -> "nm";
            default -> "km";
        };
    }

    public String speedUnit() {
        return switch (distanceUnit) {
            case "mi" -> "mph";
            case "nmi" -> "kn";
            default -> "kph";
        };
    }

    public double speed(double knots) {
        double value = switch (distanceUnit) {
            case "mi" -> knots * KNOTS_TO_MPH;
            case "nmi" -> knots;
            default -> knots * KNOTS_TO_KMH;
        };
        return round(value, 0);
    }

    public double speedToKnots(double value) {
        return switch (distanceUnit) {
            case "mi" -> value / KNOTS_TO_MPH;
            case "nmi" -> value;
            default -> value / KNOTS_TO_KMH;
        };
    }

    public double distance(double meters) {
        double value = switch (distanceUnit) {
            case "mi" -> meters / METERS_IN_MILE;
            case "nmi" -> meters / METERS_IN_NAUTICAL_MILE;
            default -> meters / 1000;
        };
        return round(value, 2);
    }

    public double distanceToMeters(double value) {
        return switch (distanceUnit) {
            case "mi" -> value * METERS_IN_MILE;
            case "nmi" -> value * METERS_IN_NAUTICAL_MILE;
            default -> value * 1000;
        };
    }

    public String altitudeUnit() {
        return "ft".equals(altitudeUnit) ? "ft" : "mt";
    }

    public double altitude(double meters) {
        return round("ft".equals(altitudeUnit) ? meters * METERS_TO_FEET : meters, 0);
    }

    public String capacityUnit() {
        return "ltr".equals(volumeUnit) ? "lt" : "gl";
    }

    public double volume(double liters) {
        return round("ltr".equals(volumeUnit) ? liters : liters / LITERS_IN_GALLON, 2);
    }

    /**
     * Duration as GPSWOX shows it, for example {@code 2h 5min 3s}.
     */
    public static String duration(long seconds) {
        if (seconds <= 0) {
            return "0s";
        }
        long days = seconds / 86400;
        long hours = seconds % 86400 / 3600;
        long minutes = seconds % 3600 / 60;
        long rest = seconds % 60;
        StringBuilder result = new StringBuilder();
        if (days > 0) {
            result.append(days).append("d ");
        }
        if (hours > 0) {
            result.append(hours).append("h ");
        }
        if (minutes > 0) {
            result.append(minutes).append("min ");
        }
        if (rest > 0 || result.isEmpty()) {
            result.append(rest).append('s');
        }
        return result.toString().trim();
    }

}
