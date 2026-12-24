package com.shalaboka.speedlimit;

import java.time.Instant;

/** When the sign turns red, and when it turns dark. */
public final class SignRulesTest {
    public static void main(String[] args) {
        check(!Alarm.isOver(false, 125, 120, 5), "red at the margin");
        check(Alarm.isOver(false, 126, 120, 5), "not red past the margin");
        check(Alarm.isOver(true, 124, 120, 5), "blinks at the line");
        check(!Alarm.isOver(true, 123, 120, 5), "stays red");
        check(!Alarm.isOver(true, 200, 120, Alarm.OFF), "red although switched off");
        check(!Alarm.isOver(false, 90, RoadLimits.UNKNOWN, 0), "red without a limit");
        // Dubai, local time is UTC+4: sunset about 17:34 on 24 December and 19:12 on 21 June, sunrise 07:01 and 05:29.
        sun("2026-12-24T13:24:00Z", false);
        sun("2026-12-24T13:44:00Z", true);
        sun("2026-12-24T02:51:00Z", true);
        sun("2026-12-24T03:11:00Z", false);
        sun("2026-06-21T15:02:00Z", false);
        sun("2026-06-21T15:22:00Z", true);
        sun("2026-06-21T01:19:00Z", true);
        sun("2026-06-21T01:39:00Z", false);
        System.out.println("sign rules ok");
    }

    private static void sun(String time, boolean down) {
        check(Sun.isDown(25.2, 55.3, Instant.parse(time).toEpochMilli()) == down, "sun at " + time);
    }

    private static void check(boolean ok, String problem) {
        if (!ok) throw new AssertionError(problem);
    }
}
