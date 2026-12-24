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
            int got = roads.find(Double.parseDouble(f[1]), Double.parseDouble(f[2]), Float.parseFloat(f[3]), Float.parseFloat(f[4]));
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
        if (roads.find(0, 0, 0, 50) != 0 || roads.find(25.5, 53.5, 0, 50) != 0) throw new AssertionError("limit at sea");
        if (100.0 * wrong / n > 4) throw new AssertionError("too many wrong limits");
    }
}
