#!/usr/bin/env python3
"""Remove broken symlinks and empty folders left by a pruned Termux prefix.

Absolute symlinks inside a staged prefix point at the original install
(/data/data/<pkg>/files/usr/...), which still exists on the building phone: a
plain `test -e` would call them valid. This resolves them inside the staged
root instead.

Usage:
  fix_links.py --root stage --prefix /data/data/antigem.ai/files/usr [--apply]
Without --apply it only lists what it would remove.
"""
import argparse
import os
import sys


def resolve(root, prefix, link):
    """The link's final target inside root, or None when it points outside (kept)."""
    current = link
    seen = set()
    while os.path.islink(current):
        target = os.readlink(current)
        if target.startswith("/"):
            if not target.startswith(prefix + "/"):
                return None
            current = os.path.join(root, target[len(prefix) + 1:])
        else:
            current = os.path.normpath(os.path.join(os.path.dirname(current), target))
        if current in seen:
            return current
        seen.add(current)
    return current


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--root", required=True, help="staging folder with usr/")
    ap.add_argument("--prefix", required=True, help="the source install's usr path")
    ap.add_argument("--apply", action="store_true")
    args = ap.parse_args()

    root = os.path.join(os.path.abspath(args.root), "usr")
    prefix = args.prefix.rstrip("/")
    broken = []
    for relative in ("bin", "etc/alternatives"):
        folder = os.path.join(root, relative)
        if not os.path.isdir(folder):
            continue
        for name in sorted(os.listdir(folder)):
            path = os.path.join(folder, name)
            if not os.path.islink(path):
                continue
            target = resolve(root, prefix, path)
            if target is not None and not os.path.exists(target):
                broken.append(path)

    empty_dirs = []
    for folder, dirs, files in os.walk(root, topdown=False):
        if folder == root or files or dirs:
            continue
        if os.path.islink(folder):
            continue
        empty_dirs.append(folder)

    for path in broken:
        print(os.path.relpath(path, os.path.dirname(root)))
        if args.apply:
            os.unlink(path)
    for path in empty_dirs:
        print(os.path.relpath(path, os.path.dirname(root)) + "/")
        if args.apply:
            try:
                os.rmdir(path)
            except OSError:
                pass
    print(f"{len(broken)} broken links, {len(empty_dirs)} empty folders"
          + (" removed" if args.apply else " (dry run)"), file=sys.stderr)


if __name__ == "__main__":
    main()
