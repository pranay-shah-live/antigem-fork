#!/usr/bin/env python3
"""Drop the strings of removed features from assets/i18n/en.json.

A key is kept when Kotlin references it as L.<key>, when it is a prefix of such
a key, or when ProtectedTexts lists it. Everything else is dead data (removed
features, old pages) and is removed. The Lite gate (check_lite.py) re-checks the
result, so a wrong removal fails loudly.

Usage:
  prune_strings.py [--apply]     (without --apply it only reports)
"""
import argparse
import json
import os
import re
import subprocess
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
EN = os.path.join(ROOT, "app/src/main/assets/i18n/en.json")
METHOD_SUFFIXES = {"takeIf", "toByteArray", "replace", "let", "run", "also", "apply", "orEmpty", "trim", "ifBlank", "take", "drop"}


def kotlin_text():
    for base in ("app/src/main/java", "app/src/test/java"):
        for folder, _, files in os.walk(os.path.join(ROOT, base)):
            for name in files:
                if name.endswith(".kt"):
                    path = os.path.join(folder, name)
                    # Raw text on purpose: a comment-stripping regex can swallow real code
                    # (a /* inside a string), which would remove a key that is still used.
                    yield path, open(path, encoding="utf-8", errors="ignore").read()


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--apply", action="store_true")
    args = ap.parse_args()

    data = json.load(open(EN, encoding="utf-8"))
    strings = data["strings"]

    referenced = set()
    for _, text in kotlin_text():
        for path in re.findall(r"\bL\.([A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z][A-Za-z0-9_]*)+)", text):
            referenced.add(path)
    protected = open(os.path.join(ROOT, "app/src/main/java/ai/antigem/i18n/ProtectedTexts.kt"), encoding="utf-8").read()
    referenced |= set(re.findall(r'"([a-z][A-Za-z0-9_]*(?:\.[A-Za-z0-9_]+)+)"', protected))

    # a path with a chained method (L.x.y.takeIf) is not a key: also keep the parent
    expanded = set()
    for path in referenced:
        expanded.add(path)
        head, _, tail = path.rpartition(".")
        if tail in METHOD_SUFFIXES:
            expanded.add(head)

    keep = set()
    for key in strings:
        if key in expanded or any(r.startswith(key + ".") for r in expanded):
            keep.add(key)

    removed = [k for k in strings if k not in keep]
    print(f"{len(strings)} strings, {len(keep)} referenced, {len(removed)} dead")
    if not args.apply:
        return
    data["strings"] = {k: v for k, v in strings.items() if k in keep}
    with open(EN, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
        f.write("\n")


if __name__ == "__main__":
    main()
