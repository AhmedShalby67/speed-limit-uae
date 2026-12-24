package com.shalaboka.speedlimit;

/** Whether the sun is down, from the position and the satellites' clock (the head unit's own can be wrong). */
final class Sun {
    private static final double SUNSET_ALTITUDE = -0.833; // its upper edge, bent by the air
    private static final double DAYS_1970_TO_2000 = 10957.5;

    private Sun() {}

    /** The Astronomical Almanac's short formula, good to about a minute. */
    static boolean isDown(double lat, double lon, long utcMillis) {
        double days = utcMillis / 86_400_000.0 - DAYS_1970_TO_2000;
        double anomaly = Math.toRadians(357.529 + 0.98560028 * days);
        double longitude = Math.toRadians(280.459 + 0.98564736 * days
                + 1.915 * Math.sin(anomaly) + 0.020 * Math.sin(2 * anomaly));
        double tilt = Math.toRadians(23.439);
        double ascension = Math.atan2(Math.cos(tilt) * Math.sin(longitude), Math.cos(longitude));
        double declination = Math.asin(Math.sin(tilt) * Math.sin(longitude));
        double hour = Math.toRadians((18.697374558 + 24.06570982441908 * days) * 15 + lon) - ascension;
        double at = Math.toRadians(lat);
        double altitude = Math.asin(Math.sin(at) * Math.sin(declination)
                + Math.cos(at) * Math.cos(declination) * Math.cos(hour));
        return Math.toDegrees(altitude) < SUNSET_ALTITUDE;
    }
}
