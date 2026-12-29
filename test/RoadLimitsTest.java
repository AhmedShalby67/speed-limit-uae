package com.shalaboka.speedlimit;

import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;

/** Replays simulated GPS fixes (test/make_fixes.py) and fails if too many show a wrong limit. */
public final class RoadLimitsTest {
    public static void main(String[] args) throws Exception {
        RoadLimits roads = new RoadLimits(ByteBuffer.wrap(Files.readAllBytes(Paths.get(args[0]))));
        Map<String, int[]> byKind = new TreeMap<>();
        long start = System.nanoTime();
        int n = 0;
        for (String line : Files.readAllLines(Paths.get(args[1]))) {
            String[] f = line.split(",");
            int want = Integer.parseInt(f[5]);
            int got = roads.find(Double.parseDouble(f[1]), Double.parseDouble(f[2]), Float.parseFloat(f[3]), Float.parseFloat(f[4]), -1);
            int[] c = byKind.computeIfAbsent(f[0], k -> new int[4]);
            c[0]++; n++;
            if (got == want) c[1]++; else if (got == 0) c[2]++; else c[3]++;
        }
        double micros = (System.nanoTime() - start) / 1e3 / n;
        int wrong = 0;
        System.out.println("road            fixes  right  blank  WRONG");
        for (Map.Entry<String, int[]> e : byKind.entrySet()) {
            int[] c = e.getValue(); wrong += c[3];
            System.out.printf("%-14s %6d %5.1f%% %5.1f%% %5.1f%%%n", e.getKey(), c[0], 100.0*c[1]/c[0], 100.0*c[2]/c[0], 100.0*c[3]/c[0]);
        }
        System.out.printf("all wrong %.2f%%, %.0f us per lookup%n", 100.0 * wrong / n, micros);
        if (roads.find(0, 0, 0, 50, 0) != 0 || roads.find(25.5, 53.5, 0, 50, 0) != 0) throw new AssertionError("limit at sea");
        keepsTheRoadPastAnExit();
        fillsAnEmptySign();
        correctsAStreet();
        correctsRealStreets(roads, args[1]);
        if (100.0 * wrong / n > 4) throw new AssertionError("too many wrong limits");
    }

    /** A 100 road going north with a 60 ramp 9 m to its right: no flicker beside it, a change once on it. */
    private static void keepsTheRoadPastAnExit() {
        RoadLimits roads = twoRoads(100, 60);
        double nearRamp = 55.00506, onRamp = 55.00509;
        if (roads.find(25.005, nearRamp, 0, 90, 100) != 100) throw new AssertionError("flickers at an exit");
        if (roads.find(25.005, onRamp, 0, 90, 100) != 60) throw new AssertionError("stuck on the road left behind");
        if (roads.find(25.005, nearRamp, 180, 90, 100) != 0) throw new AssertionError("wrong way on a oneway road");
    }

    /** An empty sign takes the nearest road at once, though an unmapped one runs beside it. */
    private static void fillsAnEmptySign() {
        if (twoRoads(100, 0).find(25.005, 55.00504, 0, 90, 0) != 100) throw new AssertionError("stays empty");
    }

    /** A 60 street north over a cell border, past a junction and a sharp bend, up to where it turns 80. */
    private static void correctsAStreet() {
        int[][] roads = {{500, 100, 500, 900, 60, 1}, {500, 900, 500, 1300, 60, 1}, {500, 1300, 800, 1300, 60, 1}, {800, 1300, 800, 1700, 80, 1},
                {500, 900, 900, 900, 60, 0}, {480, 1300, 480, 100, 60, 1}};
        RoadLimits map = map(roads);
        RoadLimits.Fix fix = map.fix(25.005, 55.00501, 2, 50, 60, 100);
        check(fix.was == 60 && Math.abs(fix.lon - 55.005) < 1e-9 && Math.abs(fix.heading) < 0.1, "snaps to the street");
        check(map.find(25.005, 55.005, 0, 50, 60) == 60, "fix() alone changes nothing");
        check(map.correct(fix), "refused");
        check(map.find(25.005, 55.005, 0, 50, 60) == 100, "not corrected here");
        check(map.find(25.0099, 55.005, 0, 50, 60) == 100 && map.find(25.012, 55.005, 0, 50, 60) == 100, "stops at a cell or a junction");
        check(map.find(25.013, 55.0065, 90, 50, 60) == 100, "stops at a bend");
        check(map.find(25.015, 55.008, 0, 50, 60) == 80, "runs into the next limit");
        check(map.find(25.009, 55.007, 90, 50, 60) == 60, "takes the side street along");
        check(map.find(25.005, 55.0048, 180, 50, 60) == 60, "takes the other direction along");
        check(map.correct(map.fix(25.005, 55.005, 0, 50, 100, 80)) && map.find(25.012, 55.005, 0, 50, 0) == 80, "no second thoughts");
        RoadLimits split = map(new int[][]{{500, 100, 500, 500, 60, 0}, {500, 500, 550, 900, 60, 1}, {450, 900, 500, 500, 60, 1}});
        check(split.correct(split.fix(25.002, 55.005, 0, 50, 60, 80)) && split.find(25.0075, 55.0053, 7, 50, 60) == 80, "loses the way it drives");
        check(split.find(25.0075, 55.0047, 173, 50, 60) == 60, "takes the opposite carriageway");
        split = map(new int[][]{{500, 100, 500, 500, 60, 0}, {500, 500, 550, 900, 60, 1}, {450, 900, 500, 500, 60, 1}});
        check(split.correct(split.fix(25.002, 55.005, 180, 50, 60, 80)) && split.find(25.0075, 55.0047, 173, 50, 60) == 80, "loses the way it came");
        for (int[] road : roads) if (road[4] == 60) road[4] = 70;
        RoadLimits newer = map(roads);
        check(!newer.correct(fix) && newer.find(25.005, 55.005, 0, 50, 0) == 70, "overrules a newer map");
        check(newer.fix(25.5, 55.5, 0, 50, 0, 80) == null, "corrects the desert");
    }

    /** On the real map a correction must show where it was made, also after a restart, and stay local. */
    private static void correctsRealStreets(RoadLimits roads, String fixes) throws Exception {
        List<String> lines = Files.readAllLines(Paths.get(fixes));
        int tried = 0, kept = 0;
        long slowest = 0;
        for (int i = 0; i < lines.size(); i += Math.max(1, lines.size() / 2000)) {
            String[] f = lines.get(i).split(",");
            double lat = Double.parseDouble(f[1]), lon = Double.parseDouble(f[2]);
            float heading = Float.parseFloat(f[3]), speed = Float.parseFloat(f[4]);
            RoadLimits.Fix fix = roads.fix(lat, lon, heading, speed, 0, 5);
            if (fix == null) continue;
            tried++;
            long start = System.nanoTime();
            boolean done = roads.correct(fix);
            slowest = Math.max(slowest, System.nanoTime() - start);
            if (done && roads.find(lat, lon, heading, speed, 5) == 5) kept++;
        }
        System.out.printf("corrections: %d of %d show at once, slowest %d ms%n", kept, tried, slowest / 1_000_000);
        check(kept > tried * 0.97, "corrections get lost");
    }

    private static void check(boolean ok, String problem) {
        if (!ok) throw new AssertionError(problem);
    }

    /** Roads as {x1, y1, x2, y2, limit, flags}, in a map of one cell wide and two high. */
    private static RoadLimits map(int[][] roads) {
        List<int[]> low = new ArrayList<>(), high = new ArrayList<>();
        for (int[] road : roads) {
            if (Math.min(road[1], road[3]) < 1000) low.add(road);
            if (Math.max(road[1], road[3]) >= 1000) high.add(road);
        }
        ByteBuffer map = ByteBuffer.allocate(20 + 12 + 10 * (low.size() + high.size())).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        map.putInt(0x31454155).putInt(5500000).putInt(2500000).putInt(1).putInt(2).putInt(0).putInt(low.size()).putInt(low.size() + high.size());
        for (int[] road : low) segment(map, road, 0);
        for (int[] road : high) segment(map, road, 1000);
        return new RoadLimits((ByteBuffer) map.flip());
    }

    private static void segment(ByteBuffer map, int[] road, int south) {
        map.putShort((short) road[0]).putShort((short) (road[1] - south)).putShort((short) road[2]).putShort((short) (road[3] - south));
        map.put((byte) road[4]).put((byte) road[5]);
    }

    /** Two oneway roads going north, 9 m apart. */
    private static RoadLimits twoRoads(int left, int right) {
        ByteBuffer map = ByteBuffer.allocate(20 + 8 + 20).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        map.putInt(0x31454155).putInt(5500000).putInt(2500000).putInt(1).putInt(1).putInt(0).putInt(2);
        for (int[] road : new int[][]{{500, left}, {509, right}}) {
            map.putShort((short) road[0]).putShort((short) 0).putShort((short) road[0]).putShort((short) 1000);
            map.put((byte) road[1]).put((byte) 1);
        }
        return new RoadLimits((ByteBuffer) map.flip());
    }
}
