#!/usr/bin/env python3
"""Prune a staged Termux prefix down to a keep list of dpkg packages.

Works by reading dpkg's own file lists, so it never executes anything from the
staged environment: the same script prunes an arm64 prefix on this phone and an
x86_64 rootfs on this phone.

What it does:
  * deletes every file of a removed package that no kept package also owns
  * drops the removed packages' dpkg metadata and rewrites var/lib/dpkg/status
  * clears apt lists/archives, logs, tmp and caches
  * keeps files that no package owns (the harness installs, user config, …)

Usage:
  prune_prefix.py --root stage --prefix /data/data/antigem.ai/files/usr \
                  --home /data/user/0/antigem.ai/files/home --keep-file keep.txt [--dry-run]
"""
import argparse
import os
import shutil
import sys


def parse_status(path):
    stanzas = []
    current = []
    with open(path, encoding="utf-8", errors="replace") as f:
        for raw in f:
            line = raw.rstrip("\n")
            if not line.strip():
                if current:
                    stanzas.append(current)
                    current = []
                continue
            current.append(line)
    if current:
        stanzas.append(current)
    out = {}
    for stanza in stanzas:
        fields = {}
        for line in stanza:
            if line[0] in " \t":
                continue
            if ": " in line:
                key, value = line.split(": ", 1)
                fields[key] = value
        if "Package" in fields:
            out[fields["Package"]] = (fields, stanza)
    return out


def aliases(base):
    """/data/data/<pkg> and /data/user/0/<pkg> are the same folder; dpkg lists may use either."""
    base = base.rstrip("/")
    out = {base}
    for old, new in (("/data/user/0/", "/data/data/"), ("/data/data/", "/data/user/0/")):
        if base.startswith(old):
            out.add(new + base[len(old):])
    return out


def to_relative(path, prefix, home):
    """A dpkg absolute path -> path under the staging root, or None when it is outside usr/home."""
    path = path.rstrip("/")
    for base, top in ((prefix, "usr"), (home, "home")):
        for alias in aliases(base):
            if path == alias:
                return top
            if path.startswith(alias + "/"):
                return top + "/" + path[len(alias) + 1:]
    return None


def read_list(info_dir, package):
    path = os.path.join(info_dir, package + ".list")
    if not os.path.isfile(path):
        return []
    with open(path, encoding="utf-8", errors="replace") as f:
        return [line.strip() for line in f if line.strip()]


def remove_path(path):
    try:
        if os.path.islink(path) or os.path.isfile(path):
            os.unlink(path)
            return 1
        if os.path.isdir(path):
            try:
                os.rmdir(path)
                return 1
            except OSError:
                return 0
    except OSError:
        pass
    return 0


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--root", required=True, help="staging folder holding usr/ and home/")
    ap.add_argument("--prefix", required=True, help="the source environment's usr path (as written in dpkg's lists)")
    ap.add_argument("--home", required=True, help="the source environment's home path")
    ap.add_argument("--keep-file", required=True, help="one kept package per line (derive_keep.py --mode keep)")
    ap.add_argument("--dry-run", action="store_true")
    args = ap.parse_args()

    root = os.path.abspath(args.root)
    info_dir = os.path.join(root, "usr/var/lib/dpkg/info")
    status_path = os.path.join(root, "usr/var/lib/dpkg/status")
    if not os.path.isfile(status_path):
        sys.exit("no dpkg status at " + status_path)

    with open(args.keep_file, encoding="utf-8") as f:
        keep = {line.strip() for line in f if line.strip() and not line.startswith("#")}

    status = parse_status(status_path)
    installed = {name for name, (fields, _) in status.items() if "installed" in fields.get("Status", "")}
    unknown = keep - installed
    if unknown:
        print("warning: kept packages not installed: " + ", ".join(sorted(unknown)), file=sys.stderr)
    keep &= installed
    removed = installed - keep

    owned_by_keep = set()
    for package in keep:
        for path in read_list(info_dir, package):
            relative = to_relative(path, args.prefix, args.home)
            if relative:
                owned_by_keep.add(relative)

    deleted = 0
    for package in sorted(removed):
        for path in read_list(info_dir, package):
            relative = to_relative(path, args.prefix, args.home)
            if not relative or relative in owned_by_keep:
                continue
            target = os.path.join(root, relative)
            if args.dry_run:
                deleted += 1
            else:
                deleted += remove_path(target)

    if not args.dry_run:
        # dpkg metadata of removed packages
        for name in os.listdir(info_dir):
            package = name.split(".")[0]
            if package in removed:
                try:
                    os.unlink(os.path.join(info_dir, name))
                except OSError:
                    pass
        # status: only kept stanzas
        with open(status_path, "w", encoding="utf-8") as f:
            for package in sorted(keep):
                f.write("\n".join(status[package][1]) + "\n\n")
        for extra in ("status-old", "available", "updates", "lock"):
            try:
                os.unlink(os.path.join(root, "usr/var/lib/dpkg", extra))
            except OSError:
                pass
        # caches, logs and temporary files
        for relative in ("usr/var/lib/apt/lists", "usr/var/cache/apt/archives", "usr/var/cache", "usr/var/log", "usr/tmp", "usr/.cache", "home/.cache"):
            target = os.path.join(root, relative)
            if os.path.isdir(target) and not os.path.islink(target):
                shutil.rmtree(target, ignore_errors=True)
            elif os.path.exists(target):
                remove_path(target)
        for relative in ("usr/var/lib/apt/lists", "usr/var/cache/apt/archives", "usr/var/log", "usr/tmp"):
            os.makedirs(os.path.join(root, relative), exist_ok=True)

    print(f"kept {len(keep)} packages, removed {len(removed)}, deleted {deleted} files"
          + (" (dry run)" if args.dry_run else ""))


if __name__ == "__main__":
    main()
