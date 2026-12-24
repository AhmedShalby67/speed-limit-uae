package com.shalaboka.speedlimit;

/** When the sign turns red. */
final class Alarm {
    /** Margin that never turns the sign red. */
    static final int OFF = -1;
    // Once red, the speed must drop a little further, or driving right at the line makes the sign blink.
    private static final int CALM_KMH = 2;

    private Alarm() {}

    static boolean isOver(boolean wasOver, int speed, int limit, int margin) {
        if (limit == RoadLimits.UNKNOWN || margin == OFF) return false;
        return speed > limit + margin - (wasOver ? CALM_KMH : 0);
    }
}
