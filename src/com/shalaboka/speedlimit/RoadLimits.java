package com.shalaboka.speedlimit;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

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
    private static final int NONE = -1, ONEWAY = 1, MINOR = 2;
    // How far a corrected street goes on, each way, and how sharply it may turn at a junction.
    private static final double MAX_STREET_M = 5_000;
    private static final double MAX_TURN = 45;

    /** The driver's own limit for a street: a point on it, the way it runs there, and the limit the map had. */
    static final class Fix {
        final double lat, lon;
        final float heading;
        final int was, limit;

        Fix(double lat, double lon, float heading, int was, int limit) {
            this.lat = lat;
            this.lon = lon;
            this.heading = heading;
            this.was = was;
            this.limit = limit;
        }
    }

    private final ByteBuffer data;
    private final int west, south, cols, rows, segments;
    /** Limits the driver corrected, by the place of the segment in the file. Replaced as a whole, never changed. */
    private volatile Map<Integer, Integer> fixed = new HashMap<>();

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
        int at = nearest(lat, lon, bearing, speedKmh, shown);
        return at == NONE ? UNKNOWN : limit(at);
    }

    /** What {@link #correct} needs to give the street under this position another limit; null when off-road. */
    Fix fix(double lat, double lon, float bearing, float speedKmh, int shown, int limit) {
        int at = nearest(lat, lon, bearing, speedKmh, shown);
        if (at == NONE) return null;
        int[] ends = ends(at);
        double east = Math.cos(Math.toRadians(lat));
        double ax = ends[0] - lon * 1e5, ay = ends[1] - lat * 1e5, dx = ends[2] - ends[0], dy = ends[3] - ends[1];
        double length2 = dx * dx * east * east + dy * dy;
        double t = length2 == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx * east * east + ay * dy) / length2));
        double heading = heading(ends, turn(heading(ends, true), bearing) <= 90); // the way the car goes
        return new Fix((ends[1] + t * dy) / 1e5, (ends[0] + t * dx) / 1e5, (float) heading, mapped(at), limit);
    }

    /**
     * Gives a street its limit, both ways along it until the map's limit changes, the street ends or turns off, or
     * {@link #MAX_STREET_M}. Returns false when the map no longer says what the driver corrected: then the map is
     * newer, and right until the driver says otherwise.
     */
    boolean correct(Fix fix) {
        int start = nearest(fix.lat, fix.lon, fix.heading, 0, UNKNOWN);
        if (start == NONE || mapped(start) != fix.was) return false;
        Map<Integer, Integer> more = new HashMap<>(fixed);
        put(more, start, fix.limit);
        boolean isDrivenFromFirstEnd = turn(heading(ends(start), true), fix.heading) <= 90;
        for (boolean ahead : new boolean[]{true, false}) {
            int at = start;
            boolean fromFirstEnd = ahead == isDrivenFromFirstEnd;
            Set<String> seen = new HashSet<>();
            for (double metres = 0; metres < MAX_STREET_M && seen.add(Arrays.toString(ends(at))); metres += length(at)) {
                int next = next(at, fromFirstEnd, ahead);
                if (next == NONE) break;
                int[] here = ends(at), then = ends(next);
                int x = here[fromFirstEnd ? 2 : 0], y = here[fromFirstEnd ? 3 : 1];
                fromFirstEnd = then[0] == x && then[1] == y;
                at = next;
                put(more, at, fix.limit);
            }
        }
        fixed = more;
        return true;
    }

    /** Where the street goes on past the end of a segment, or {@link #NONE}. {@code ahead} is the way the car goes. */
    private int next(int at, boolean fromFirstEnd, boolean ahead) {
        int[] here = ends(at);
        int x = here[fromFirstEnd ? 2 : 0], y = here[fromFirstEnd ? 3 : 1];
        double heading = heading(here, fromFirstEnd), least = MAX_TURN;
        int best = NONE, roads = 0;
        int col = Math.floorDiv(x - west, CELL), row = Math.floorDiv(y - south, CELL);
        if (row < 0 || row >= rows || col < 0 || col >= cols) return NONE;
        int index = HEADER + 4 * (row * cols + col);
        for (int i = data.getInt(index), end = data.getInt(index + 4); i < end; i++) {
            int other = segments + i * SEGMENT;
            int[] to = ends(other, col, row);
            boolean first = to[0] == x && to[1] == y, last = to[2] == x && to[3] == y;
            if (first == last || Arrays.equals(to, here)) continue;
            roads++;
            boolean isWrongWay = (data.get(other + 9) & ONEWAY) != 0 && first != ahead;
            if (isWrongWay || mapped(other) != mapped(at) || ((data.get(other + 9) ^ data.get(at + 9)) & MINOR) != 0) continue;
            double turn = turn(heading(to, first), heading);
            if (turn < least || best == NONE && roads == 1) {
                least = turn;
                best = other;
            }
        }
        // A bend may be sharp, but only where nothing else joins.
        return roads == 1 || least < MAX_TURN ? best : NONE;
    }

    /** A segment is in the file once for every cell it crosses. */
    private void put(Map<Integer, Integer> limits, int at, int limit) {
        int[] ends = ends(at);
        int lastRow = Math.floorDiv(Math.max(ends[1], ends[3]) - south, CELL), lastCol = Math.floorDiv(Math.max(ends[0], ends[2]) - west, CELL);
        for (int row = Math.max(0, Math.floorDiv(Math.min(ends[1], ends[3]) - south, CELL)); row <= Math.min(rows - 1, lastRow); row++) {
            for (int col = Math.max(0, Math.floorDiv(Math.min(ends[0], ends[2]) - west, CELL)); col <= Math.min(cols - 1, lastCol); col++) {
                int index = HEADER + 4 * (row * cols + col);
                for (int i = data.getInt(index), end = data.getInt(index + 4); i < end; i++) {
                    if (Arrays.equals(ends(segments + i * SEGMENT, col, row), ends)) limits.put(segments + i * SEGMENT, limit);
                }
            }
        }
    }

    private int mapped(int at) {
        return data.get(at + 8) & 0xFF;
    }

    private int limit(int at) {
        Integer own = fixed.get(at);
        return own == null ? mapped(at) : own;
    }

    /** Both ends of a segment, as longitude and latitude in 1e-5 degrees. */
    private int[] ends(int at) {
        int i = (at - segments) / SEGMENT, low = 0, high = cols * rows - 1;
        while (low < high) { // the last cell that starts at or before the segment
            int middle = (low + high + 1) >>> 1;
            if (data.getInt(HEADER + 4 * middle) <= i) low = middle;
            else high = middle - 1;
        }
        return ends(at, low % cols, low / cols);
    }

    private int[] ends(int at, int col, int row) {
        int x = west + col * CELL, y = south + row * CELL;
        return new int[]{x + data.getShort(at), y + data.getShort(at + 2), x + data.getShort(at + 4), y + data.getShort(at + 6)};
    }

    private static double heading(int[] ends, boolean fromFirstEnd) {
        double east = (ends[2] - ends[0]) * Math.cos(Math.toRadians(ends[1] / 1e5)), north = ends[3] - ends[1];
        return Math.toDegrees(fromFirstEnd ? Math.atan2(east, north) : Math.atan2(-east, -north));
    }

    private double length(int at) {
        int[] ends = ends(at);
        return METRES_PER_UNIT * Math.hypot((ends[2] - ends[0]) * Math.cos(Math.toRadians(ends[1] / 1e5)), ends[3] - ends[1]);
    }

    /** The segment under a position, or {@link #NONE}. */
    private int nearest(double lat, double lon, float bearing, float speedKmh, int shown) {
        double x = lon * 1e5, y = lat * 1e5;
        double east = Math.cos(Math.toRadians(lat)) * METRES_PER_UNIT;
        int margin = (int) (MAX_DISTANCE_M / east) + 1;
        double best = REJECTED;
        int nearest = NONE;
        for (int row = cell(y - margin, south); row <= cell(y + margin, south); row++) {
            for (int col = cell(x - margin, west); col <= cell(x + margin, west); col++) {
                if (row < 0 || row >= rows || col < 0 || col >= cols) continue;
                int index = HEADER + 4 * (row * cols + col);
                double px = x - west - col * (double) CELL, py = y - south - row * (double) CELL;
                for (int i = data.getInt(index), end = data.getInt(index + 4); i < end; i++) {
                    int at = segments + i * SEGMENT;
                    int here = limit(at);
                    double score = score(at, px, py, east, bearing, speedKmh) + (here == shown || shown == UNKNOWN ? 0 : CHANGE_PENALTY_M);
                    if (score < best) {
                        best = score;
                        nearest = at;
                    }
                }
            }
        }
        return nearest;
    }

    private double score(int at, double px, double py, double east, float bearing, float speedKmh) {
        double ax = (data.getShort(at) - px) * east, ay = (data.getShort(at + 2) - py) * METRES_PER_UNIT;
        double bx = (data.getShort(at + 4) - px) * east, by = (data.getShort(at + 6) - py) * METRES_PER_UNIT;
        double dx = bx - ax, dy = by - ay, length2 = dx * dx + dy * dy;
        double t = length2 == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / length2));
        double distance = Math.hypot(ax + t * dx, ay + t * dy);
        if (distance > MAX_DISTANCE_M) return REJECTED;

        int flags = data.get(at + 9);
        double angle = turn(Math.toDegrees(Math.atan2(dx, dy)), bearing);
        if ((flags & ONEWAY) == 0 && angle > 90) angle = 180 - angle;
        if (angle > MAX_ANGLE) return REJECTED;

        boolean minor = (flags & MINOR) != 0;
        return distance + angle * METRES_PER_DEGREE_OFF + (minor && speedKmh > FAST_KMH ? MINOR_ROAD_PENALTY_M : 0);
    }

    /** The angle between two headings, 0 to 180. */
    private static double turn(double one, double other) {
        double angle = Math.abs(one - other) % 360;
        return angle > 180 ? 360 - angle : angle;
    }

    private static int cell(double value, int origin) {
        return (int) Math.floor((value - origin) / CELL);
    }
}
