"""Builds the UAE speed-limit file from an OpenStreetMap extract plus data/corrections.json.

Usage: python tools/build_roads.py gcc-states-latest.osm.pbf OUTPUT_DIR      (needs: pip install osmium)
Writes roads.bin, roads.bin.gz and roads.json. Stops if the map lost many of its limits.
Extract: https://download.geofabrik.de/asia/gcc-states-latest.osm.pbf  Data (c) OpenStreetMap contributors, ODbL.

roads.bin, little endian: magic 'UAE1', then int32 west, south, cols, rows (1e-5 degrees / cell counts),
int32 firstSegment[cols*rows+1], then 10-byte segments grouped by cell: int16 x1,y1,x2,y2 (1e-5 degrees
from the cell's south-west corner), uint8 limit in km/h (0 = unknown), uint8 flags (1 oneway, 2 minor road).
Roads without a limit are kept on purpose: they stop a side street from borrowing the highway's limit.

A correction applies inside its box, from its "since" day, and only where the map still has the old value
("was", 0 = none). Once mappers update the road, the map wins and the correction does nothing.
"""
import array, datetime, gzip, hashlib, itertools, json, math, struct, sys
from pathlib import Path
import osmium

DATA = Path(__file__).resolve().parent.parent / "data"

WEST, SOUTH, EAST, NORTH = 5140000, 2260000, 5645000, 2615000
CELL = 1000  # 0.01 degree, about 1 km
COLS, ROWS = (EAST - WEST) // CELL, (NORTH - SOUTH) // CELL
MAJOR = {"motorway", "trunk", "primary", "secondary", "tertiary"}
MAJOR |= {h + "_link" for h in MAJOR}
MINOR = {"unclassified", "residential", "living_street", "service", "road"}
TOLERANCE = 3.0  # 1e-5 degrees, about 3 m


def limit(tags):
    v = tags.get("maxspeed", "")
    return int(v) if v.isdigit() and 5 <= int(v) <= 160 else 0  # "80;60" is ambiguous: unknown


def simplify(p):
    keep, stack = {0, len(p) - 1}, [(0, len(p) - 1)]
    while stack:
        a, b = stack.pop()
        (ax, ay), (bx, by) = p[a], p[b]
        dx, dy = bx - ax, by - ay
        n, far, at = math.hypot(dx, dy), TOLERANCE, None
        for i in range(a + 1, b):
            px, py = p[i][0] - ax, p[i][1] - ay
            d = abs(dx * py - dy * px) / n if n else math.hypot(px, py)
            if d > far:
                far, at = d, i
        if at is not None:
            keep.add(at); stack += [(a, at), (at, b)]
    return [p[i] for i in sorted(keep)]


def cells(x1, y1, x2, y2):
    """Cells whose square the segment's sampled path enters."""
    steps = max(1, int(max(abs(x2 - x1), abs(y2 - y1)) / 200) + 1)
    seen = {((x1 + (x2 - x1) * i // steps - WEST) // CELL, (y1 + (y2 - y1) * i // steps - SOUTH) // CELL)
            for i in range(steps + 1)}
    return [(c, r) for c, r in seen if 0 <= c < COLS and 0 <= r < ROWS]


def load_corrections(today):
    rules = json.loads((DATA / "corrections.json").read_text())
    for r in rules:
        assert r["source"].startswith(("https://", "driver report")) and 5 <= r["limit"] <= 160 and ("name" in r) != ("ref" in r), r["id"]
        assert r["box"][0] < r["box"][2] and r["box"][1] < r["box"][3], r["id"]
    return [r for r in rules if r["since"] <= today < r.get("until", "9999")]


def matches(rule, tags):
    if "ref" in rule:
        return rule["ref"] in tags.get("ref", "").replace(" ", "").split(";")
    return rule["name"].lower() in (tags.get("name:en", "").lower(), tags.get("name", "").lower())


def corrected(rules, value, a, b):
    x, y = (a[0] + b[0]) / 2e5, (a[1] + b[1]) / 2e5
    for r in rules:
        w, s, e, n = r["box"]
        if value in r["was"] and w <= x <= e and s <= y <= n:
            return r["limit"], r["id"]
    return value, None


def km(a, b):
    return math.hypot((b[0] - a[0]) * math.cos(math.radians(a[1] / 1e5)), b[1] - a[1]) * 1.1132e-3


def main(source, target):
    now = datetime.datetime.now(datetime.timezone.utc)
    rules = load_corrections(now.date().isoformat())
    grid, fixed, known = {}, dict.fromkeys((r["id"] for r in rules), 0.0), 0.0
    ways = osmium.FileProcessor(source).with_locations().with_filter(osmium.filter.KeyFilter("highway"))
    for w in ways:
        if not w.is_way() or w.tags["highway"] not in MAJOR | MINOR:
            continue
        kind, oneway = w.tags["highway"], w.tags.get("oneway")
        p = [(round(n.lon * 1e5), round(n.lat * 1e5)) for n in w.nodes if n.location.valid()]
        if len(p) < 2 or not any(WEST <= x < EAST and SOUTH <= y < NORTH for x, y in p):
            continue
        if oneway == "-1":
            p.reverse()
        one = oneway in ("yes", "1", "true", "-1") or kind == "motorway" or w.tags.get("junction") == "roundabout"
        flags = (1 if one else 0) | (2 if kind in MINOR else 0)
        value = limit(w.tags)
        mine = [] if kind.endswith("_link") else [r for r in rules if matches(r, w.tags)]
        legs = []
        for a, b in zip(p, p[1:]):
            v, rule = corrected(mine, value, a, b) if mine else (value, None)
            if rule:
                fixed[rule] += km(a, b)
            if v:
                known += km(a, b)
            legs.append((v, a, b))
        for v, run in itertools.groupby(legs, key=lambda leg: leg[0]):
            run = list(run)
            line = simplify([run[0][1]] + [leg[2] for leg in run])
            for (x1, y1), (x2, y2) in zip(line, line[1:]):
                # Split very long straights so offsets fit int16.
                parts = max(abs(x2 - x1), abs(y2 - y1)) // 20000 + 1
                q = [(x1 + (x2 - x1) * i // parts, y1 + (y2 - y1) * i // parts) for i in range(parts + 1)]
                for (a, b), (c, d) in zip(q, q[1:]):
                    for col, row in cells(a, b, c, d):
                        ox, oy = WEST + col * CELL, SOUTH + row * CELL
                        grid.setdefault(row * COLS + col, bytearray()).extend(
                            struct.pack("<4h2B", a - ox, b - oy, c - ox, d - oy, v, flags))
    index, body = array.array("i", [0]), bytearray()
    for cell in range(COLS * ROWS):
        body += grid.get(cell, b"")
        index.append(len(body) // 10)

    before = json.loads((DATA / "roads.json").read_text()) if (DATA / "roads.json").exists() else None
    if before and known < before["kmWithLimit"] * 0.9:
        sys.exit(f"only {known:.0f} km with a limit, was {before['kmWithLimit']} km: not publishing")
    packed = b"UAE1" + struct.pack("<4i", WEST, SOUTH, COLS, ROWS) + index.tobytes() + body
    zipped = gzip.compress(packed, 9, mtime=0)
    stamp = osmium.io.Reader(source).header().get("osmosis_replication_timestamp") or now.isoformat()
    out = Path(target)
    out.mkdir(parents=True, exist_ok=True)
    (out / "roads.bin").write_bytes(packed)
    (out / "roads.bin.gz").write_bytes(zipped)
    info = {"version": now.strftime("%Y%m%d%H%M"), "date": stamp[:10], "sha256": hashlib.sha256(zipped).hexdigest(),
            "segments": index[-1], "kmWithLimit": round(known),
            "corrections": {name: round(length, 1) for name, length in fixed.items()}}
    (out / "roads.json").write_text(json.dumps(info, indent=2) + "\n")
    print(json.dumps(info, indent=2))


if __name__ == "__main__":
    main(*sys.argv[1:])
