package com.shalaboka.speedlimit;

/** Distance and time since the car last stood for long. */
final class Trip {
    /** Longer than filling up; the next drive is then a new trip. */
    static final long BREAK_MS = 30 * 60_000;
    /** After a gap (a tunnel, no signal) the speed in between is unknown. */
    private static final long GAP_MS = 10_000;

    private double metres;
    private long start;
    private long lastMoving;
    private long lastFix;

    void add(float metresPerSecond, boolean isMoving, long now) {
        if (isMoving && (start == 0 || now - lastMoving > BREAK_MS)) {
            metres = 0;
            start = now;
            lastFix = 0;
        }
        if (isMoving) {
            if (lastFix != 0 && now - lastFix <= GAP_MS) metres += metresPerSecond * (now - lastFix) / 1000.0;
            lastMoving = now;
        }
        lastFix = now;
    }

    int metres() {
        return (int) metres;
    }

    /** Red lights count, the time parked at the end does not. */
    long millis() {
        return start == 0 ? 0 : lastMoving - start;
    }
}
