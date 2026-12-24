"""Explains a log: when the sign came and went and why, then every road driven, the limit shown, the map's, and taps.

Usage: python tools/read_log.py speed-limit-log-….csv gcc-states-latest.osm.pbf    (needs: pip install osmium)
"""
import csv, math, sys
from itertools import groupby
import osmium
from build_roads import MAJOR, MINOR, limit

CELL = 0.002  # degrees, about 200 m


def main(log, source):
    lines = [l for l in open(log, encoding="utf-8") if not l.startswith("#")]
    rows = list(csv.DictReader(lines))
    print("What the sign did:")
    for r in rows:
        if r["event"] not in ("", "limit", "tap"):
            print(f"  {r['time']}  {r['event']}" + (f"  at {r['lat']},{r['lon']}, limit {r['limit']}" if r["lat"] else ""))
    fixes = [r for r in rows if r["lat"] and r["event"] in ("", "limit", "tap")]
    if not fixes:
        sys.exit("No drives in this log: recording was off.")
    near = {(int(float(f["lat"]) / CELL) + i, int(float(f["lon"]) / CELL) + j) for f in fixes for i in (-1, 0, 1) for j in (-1, 0, 1)}
    grid = {}
    for w in osmium.FileProcessor(source).with_locations().with_filter(osmium.filter.KeyFilter("highway")):
        if not w.is_way() or w.tags["highway"] not in MAJOR | MINOR:
            continue
        p = [(n.lat, n.lon) for n in w.nodes if n.location.valid()]
        road = (w.tags.get("name:en") or w.tags.get("name") or w.tags["highway"], w.tags.get("ref", ""),
                w.tags["highway"], limit(w.tags), w.tags.get("oneway") == "yes" or w.tags["highway"] == "motorway")
        for a, b in zip(p, p[1:]):
            steps = int(max(abs(a[0] - b[0]), abs(a[1] - b[1])) / CELL) + 1
            for i in range(steps + 1):
                cell = int((a[0] + (b[0] - a[0]) * i / steps) / CELL), int((a[1] + (b[1] - a[1]) * i / steps) / CELL)
                if cell in near:
                    grid.setdefault(cell, set()).add((a, b, road))

    def road_at(f):
        la, lo, heading = float(f["lat"]), float(f["lon"]), float(f["heading"])
        c, best = math.cos(math.radians(la)), (30, ("off the map", "", "", 0, False))
        for i in (-1, 0, 1):
            for j in (-1, 0, 1):
                for a, b, road in grid.get((int(la / CELL) + i, int(lo / CELL) + j), ()):
                    ax, ay, bx, by = ((a[1] - lo) * c * 111320, (a[0] - la) * 111320, (b[1] - lo) * c * 111320, (b[0] - la) * 111320)
                    dx, dy = bx - ax, by - ay
                    t = max(0, min(1, -(ax * dx + ay * dy) / ((dx * dx + dy * dy) or 1)))
                    turn = abs(math.degrees(math.atan2(dx, dy)) - heading) % 360
                    turn = min(turn, 360 - turn)
                    turn = turn if road[4] else min(turn, 180 - turn)
                    score = math.hypot(ax + t * dx, ay + t * dy) + turn * 0.3
                    if turn <= 40 and score < best[0]:
                        best = score, road
        return best[1]

    print(f"{'time':19}  {'road':42} {'kind':14} sign  map  drove")
    for (road, shown), run in groupby(((f, road_at(f)) for f in fixes), key=lambda x: (x[1][:4], x[0]["limit"])):
        run = [f for f, _ in run]
        name = f"{road[0]} {road[1]}".strip()[:42]
        speeds = [float(f["kmh"]) for f in run]
        taps = [f for f in run if f["event"] == "tap"]
        print(f"{run[0]['time']:19}  {name:42} {road[2]:14} {shown:>4} {road[3]:>4}  {min(speeds):.0f}-{max(speeds):.0f} km/h"
              f"  {run[0]['lat']},{run[0]['lon']}" + (f"  << TAPPED at {', '.join(t['time'][11:] for t in taps)}" if taps else ""))


if __name__ == "__main__":
    main(*sys.argv[1:])
