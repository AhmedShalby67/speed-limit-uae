"""Simulated drives: random points on real UAE roads, with GPS error (5 m) and heading error (5 degrees)."""
import math, random, sys
from pathlib import Path
import osmium
sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "tools"))
from build_roads import MAJOR, MINOR, limit
random.seed(7)
W, S, E, N = 51.4, 22.6, 56.45, 26.15
CRUISE = {"motorway": 110, "trunk": 90, "primary": 70, "secondary": 55, "tertiary": 45}
legs = {}
for w in osmium.FileProcessor(sys.argv[1]).with_locations().with_filter(osmium.filter.KeyFilter("highway")):
    if not w.is_way() or w.tags["highway"] not in MAJOR | MINOR: continue
    p = [(n.lon, n.lat) for n in w.nodes if n.location.valid()]
    if w.tags.get("oneway") == "-1": p.reverse()
    two = w.tags.get("oneway") not in ("yes", "-1") and w.tags["highway"] != "motorway"
    for a, b in zip(p, p[1:]):
        if W < a[0] < E and S < a[1] < N: legs.setdefault(w.tags["highway"], []).append((a, b, limit(w.tags), two))
with open(sys.argv[2], "w") as out:
    for kind, all_legs in legs.items():
        k = [math.hypot(b[0] - a[0], b[1] - a[1]) for a, b, _, _ in all_legs]
        for a, b, lim, two in random.choices(all_legs, k, k=5000 if len(all_legs) > 500 else 200):
            t, c = random.random(), math.cos(math.radians(a[1]))
            if two and random.random() < .5: a, b = b, a
            brg = math.degrees(math.atan2((b[0] - a[0]) * c, b[1] - a[1])) + random.gauss(0, 5)
            lon = a[0] + (b[0] - a[0]) * t + random.gauss(0, 5) / 111320 / c
            lat = a[1] + (b[1] - a[1]) * t + random.gauss(0, 5) / 111320
            v = lim * .95 or CRUISE.get(kind.replace("_link", ""), 35)
            out.write(f"{kind},{lat:.6f},{lon:.6f},{brg % 360:.1f},{v:.0f},{lim}\n")
