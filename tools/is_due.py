#!/usr/bin/env python3
"""Prints true when the limits need a rebuild: a week old, or a correction started or ended since the last one."""
import datetime, json
from pathlib import Path

DATA = Path(__file__).resolve().parent.parent / "data"
MAX_AGE_DAYS = 7


def is_due(built, today, rules):
    changes = [r[key] for r in rules for key in ("since", "until") if key in r]
    age = datetime.date.fromisoformat(today) - datetime.date.fromisoformat(built)
    return age.days >= MAX_AGE_DAYS or any(built < change <= today for change in changes)


if __name__ == "__main__":
    rule = [{"since": "2026-12-29", "until": "2027-03-01"}]
    assert not is_due("2026-12-25", "2026-12-28", rule) and is_due("2026-12-25", "2026-12-29", rule)
    assert not is_due("2026-12-29", "2026-12-30", rule) and is_due("2027-02-27", "2027-03-01", rule)
    assert is_due("2026-12-29", "2027-01-05", rule)
    v = json.loads((DATA / "roads.json").read_text())["version"]
    today = datetime.datetime.now(datetime.timezone.utc).date().isoformat()
    print(str(is_due(f"{v[:4]}-{v[4:6]}-{v[6:8]}", today, json.loads((DATA / "corrections.json").read_text()))).lower())
