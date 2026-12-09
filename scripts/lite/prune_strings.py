#!/usr/bin/env python3
"""Drop the strings of removed features from assets/i18n/en.json.

Only whole namespaces are removed (the first segment of the key), never by
guessing references: code often aliases a string object first
(`val T = L.settings.troubleshoot`, then `T.waitingForStart`), so a reference
scan would remove keys that are still used.

Usage:
  prune_strings.py --namespaces netcap,dsh,pets [--apply]
Without --apply it only reports.
"""
import argparse
import json
import os

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
EN = os.path.join(ROOT, "app/src/main/assets/i18n/en.json")


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--namespaces", required=True, help="comma-separated first segments, e.g. netcap,dsh,pets")
    ap.add_argument("--apply", action="store_true")
    args = ap.parse_args()

    namespaces = {n.strip() for n in args.namespaces.split(",") if n.strip()}
    data = json.load(open(EN, encoding="utf-8"))
    strings = data["strings"]

    counts = {}
    for key in strings:
        first = key.split(".", 1)[0]
        if first in namespaces:
            counts[first] = counts.get(first, 0) + 1
    total = sum(counts.values())
    print(f"{len(strings)} strings, {total} in removed namespaces, {len(strings) - total} left")
    for name in sorted(counts):
        print(f"  {name}: {counts[name]}")
    if not args.apply:
        return
    data["strings"] = {k: v for k, v in strings.items() if k.split(".", 1)[0] not in namespaces}
    with open(EN, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
        f.write("\n")


if __name__ == "__main__":
    main()
