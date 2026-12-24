package com.shalaboka.speedlimit;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Finds the speed limit of the road under a GPS fix. Reads assets/roads.bin (see tools/build_roads.py). */
final class RoadLimits {
    static final int UNKNOWN = 0;

    private static final int CELL = 1000;
    private static final int HEADER = 20;
    private static final int SEGMENT = 10;
    private static final double METRES_PER_UNIT = 1.1132;
    // Calibration: road width plus typical GPS error, and how far a heading may be off the road's line.
    private static final double MAX_DISTANCE_M = 30;
    private static final double MAX_ANGLE = 40;
    private static final double METRES_PER_DEGREE_OFF = 0.3;
    // Nobody drives a side street at this speed: prefer the highway running beside it.
    private static final int FAST_KMH = 65;
    private static final double MINOR_ROAD_PENALTY_M = 20;
    // A ramp beside the road must be clearly closer before the sign changes, or it flickers at every exit.
    // An empty sign has nothing to hold on to: it takes the nearest road at once.
    private static final double CHANGE_PENALTY_M = 7;

    private static final double REJECTED = 1e9;

    private final ByteBuffer data;
    private final int west, south, cols, rows, segments;

    RoadLimits(ByteBuffer source) {
        data = source.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        if (data.getInt(0) != 0x31454155) throw new IllegalArgumentException("not a UAE1 road file");
        west = data.getInt(4);
        south = data.getInt(8);
        cols = data.getInt(12);
        rows = data.getInt(16);
        segments = HEADER + 4 * (cols * rows + 1);
        int count = data.getInt(segments - 4);
        if (cols <= 0 || rows <= 0 || count <= 0 || data.limit() != segments + (long) count * SEGMENT) {
            throw new IllegalArgumentException("incomplete road file");
        }
    }

    /** Limit in km/h, or {@link #UNKNOWN} when off-road or on a road without a mapped limit. */
    int find(double lat, double lon, float bearing, float speedKmh, int shown) {
        double x = lon * 1e5, y = lat * 1e5;
        double east = Math.cos(Math.toRadians(lat)) * METRES_PER_UNIT;
        int margin = (int) (MAX_DISTANCE_M / east) + 1;
        double best = REJECTED;
        int limit = UNKNOWN;
        for (int row = cell(y - margin, south); row <= cell(y + margin, south); row++) {
            for (int col = cell(x - margin, west); col <= cell(x + margin, west); col++) {
                if (row < 0 || row >= rows || col < 0 || col >= cols) continue;
                int index = HEADER + 4 * (row * cols + col);
                double px = x - west - col * (double) CELL, py = y - south - row * (double) CELL;
                for (int i = data.getInt(index), end = data.getInt(index + 4); i < end; i++) {
                    int at = segments + i * SEGMENT;
                    int here = data.get(at + 8) & 0xFF;
                    double score = score(at, px, py, east, bearing, speedKmh) + (here == shown || shown == UNKNOWN ? 0 : CHANGE_PENALTY_M);
                    if (score < best) {
                        best = score;
                        limit = here;
                    }
                }
            }
        }
        return limit;
    }

    private double score(int at, double px, double py, double east, float bearing, float speedKmh) {
        double ax = (data.getShort(at) - px) * east, ay = (data.getShort(at + 2) - py) * METRES_PER_UNIT;
        double bx = (data.getShort(at + 4) - px) * east, by = (data.getShort(at + 6) - py) * METRES_PER_UNIT;
        double dx = bx - ax, dy = by - ay, length2 = dx * dx + dy * dy;
        double t = length2 == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / length2));
        double distance = Math.hypot(ax + t * dx, ay + t * dy);
        if (distance > MAX_DISTANCE_M) return REJECTED;

        int flags = data.get(at + 9);
        double angle = Math.abs(Math.toDegrees(Math.atan2(dx, dy)) - bearing) % 360;
        if (angle > 180) angle = 360 - angle;
        if ((flags & 1) == 0 && angle > 90) angle = 180 - angle;
        if (angle > MAX_ANGLE) return REJECTED;

        boolean minor = (flags & 2) != 0;
        return distance + angle * METRES_PER_DEGREE_OFF + (minor && speedKmh > FAST_KMH ? MINOR_ROAD_PENALTY_M : 0);
    }

    private static int cell(double value, int origin) {
        return (int) Math.floor((value - origin) / CELL);
    }
}
