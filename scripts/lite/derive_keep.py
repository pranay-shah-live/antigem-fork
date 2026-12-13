#!/usr/bin/env python3
"""Resolve the package set of the Antigem Lite bootstrap from a dpkg status file.

It starts from scripts/lite/lite_packages.txt, the Termux base essentials and
every Essential/required package, then follows Pre-Depends and Depends.

It only reads files: it works on an arm64 phone and on a foreign (x86_64)
rootfs alike, because it never runs a binary from the environment.

Usage:
  derive_keep.py --status usr/var/lib/dpkg/status --manifest lite_packages.txt [--mode keep|remove|json]
"""
import argparse
import json
import sys


def parse_status(path):
    """dpkg status -> {package: field dict}. Continuation lines are ignored (only Description uses them)."""
    packages = {}
    current = None
    with open(path, encoding="utf-8", errors="replace") as f:
        for raw in f:
            line = raw.rstrip("\n")
            if not line.strip():
                if current:
                    packages[current["Package"]] = current
                    current = None
                continue
            if line[0] in " \t":
                continue
            if ": " not in line:
                continue
            key, value = line.split(": ", 1)
            if key == "Package":
                current = {"Package": value}
            if current is not None:
                current[key] = value
    if current:
        packages[current["Package"]] = current
    return packages


def is_installed(pkg):
    return "installed" in pkg.get("Status", "")


def dependency_alternatives(expr):
    """'a (>= 1) | b, c:any' -> [['a','b'], ['c']]."""
    for group in (expr or "").split(","):
        group = group.strip()
        if not group:
            continue
        alternatives = []
        for alternative in group.split("|"):
            name = alternative.strip().split(" ")[0].split("(")[0].strip()
            name = name.split(":")[0]
            if name:
                alternatives.append(name)
        if alternatives:
            yield alternatives


def resolve(status_path, manifest_path):
    packages = parse_status(status_path)
    installed = {name for name, pkg in packages.items() if is_installed(pkg)}

    provides = {}
    for name in installed:
        for provided in (packages[name].get("Provides") or "").split(","):
            provided = provided.strip().split(" ")[0].split("(")[0].split(":")[0]
            if provided:
                provides.setdefault(provided, []).append(name)

    seeds = set()
    with open(manifest_path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if line and not line.startswith("#"):
                seeds.add(line)

    # The base every Termux environment needs even if a manifest line is removed.
    base = {
        "apt", "dpkg", "bash", "coreutils", "dash", "debianutils", "termux-tools",
        "termux-keyring", "termux-exec", "ca-certificates", "openssl", "resolv-conf",
        "libandroid-support", "zlib", "ncurses", "readline", "findutils", "grep",
        "sed", "tar", "gzip",
    }

    keep = set()

    def add(name):
        if name in keep:
            return True
        if name in installed:
            keep.add(name)
            return True
        for provider in provides.get(name, []):
            if provider in installed:
                keep.add(provider)
                return True
        return False

    for seed in seeds | base:
        add(seed)

    for name, pkg in packages.items():
        if name in installed and (pkg.get("Essential") == "yes" or pkg.get("Priority") in ("required", "important")):
            keep.add(name)

    queue = list(keep)
    missing = set()
    while queue:
        name = queue.pop()
        pkg = packages[name]
        for field in ("Pre-Depends", "Depends"):
            for alternatives in dependency_alternatives(pkg.get(field)):
                if any(a in keep for a in alternatives):
                    continue
                chosen = next((a for a in alternatives if a in installed), None)
                if chosen is None:
                    chosen = next((p for a in alternatives for p in provides.get(a, []) if p in installed), None)
                if chosen is None:
                    missing.add(" | ".join(alternatives))
                elif chosen not in keep:
                    keep.add(chosen)
                    queue.append(chosen)

    missing_manifest = sorted(
        name for name in seeds
        if name not in installed and not any(p in installed for p in provides.get(name, []))
    )
    return {
        "keep": sorted(keep),
        "remove": sorted(installed - keep),
        "missing": sorted(missing),
        "missing_manifest": missing_manifest,
        "installed": len(installed),
    }


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--status", required=True, help="usr/var/lib/dpkg/status of the source environment")
    ap.add_argument("--manifest", required=True, help="scripts/lite/lite_packages.txt")
    ap.add_argument("--mode", choices=["keep", "remove", "json"], default="keep")
    args = ap.parse_args()

    result = resolve(args.status, args.manifest)
    if args.mode == "keep":
        print("\n".join(result["keep"]))
    elif args.mode == "remove":
        print("\n".join(result["remove"]))
    else:
        print(json.dumps(result, indent=2))
    if result["missing"]:
        print("warning: unresolved dependencies: " + ", ".join(result["missing"]), file=sys.stderr)
    if result["missing_manifest"]:
        print("warning: packages in the manifest that are not installed: " + ", ".join(result["missing_manifest"]), file=sys.stderr)


if __name__ == "__main__":
    main()
