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
