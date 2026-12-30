package com.shalaboka.speedlimit;

public final class TripTest {
    public static void main(String[] args) {
        Trip trip = new Trip();
        check(trip.metres() == 0 && trip.millis() == 0, "starts empty");
        long now = 1_000;
        for (int second = 0; second <= 60; second++) trip.add(20, true, now + second * 1_000);
        check(trip.metres() == 1200 && trip.millis() == 60_000, "a minute at 20 m/s");
        trip.add(0.4f, false, now + 90_000);
        check(trip.metres() == 1200 && trip.millis() == 60_000, "standing adds nothing");
        trip.add(20, true, now + 150_000);
        check(trip.metres() == 1200 && trip.millis() == 150_000, "a gap adds time, not a guessed distance");
        trip.add(20, true, now + 150_000 + Trip.BREAK_MS + 1);
        check(trip.metres() == 0 && trip.millis() == 0, "a new trip after a long stop");
        System.out.println("trip ok");
    }

    private static void check(boolean ok, String problem) {
        if (!ok) throw new AssertionError(problem);
    }
}
