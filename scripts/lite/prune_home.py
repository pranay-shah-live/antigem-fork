#!/usr/bin/env python3
"""Prune a staged home folder to the patterns in scripts/lite/home_keep.txt.

The bootstrap is shared with other phones, so the default is a whitelist:
anything not matched is left out (chats, projects, history, credentials).
Harness configs and auth files are never kept, even if a pattern matches.

Usage:
  prune_home.py --root stage --patterns home_keep.txt [--dry-run]
"""
import argparse
import fnmatch
import os
import sys


# Never travels in a bootstrap, whatever the whitelist says.
DENY = [
    "**/auth.json", "**/auth.json.lock", "**/auth.lock", "**/*oauth*", "**/*token*",
    "**/.credentials.json", "**/hosts.yml", "**/.git-credentials", "**/.netrc",
    "**/*.pem", "**/*.key", "**/id_rsa*", "**/id_ed25519*", "**/.ssh/**",
    "**/.bash_history", "**/.zsh_history", "**/.python_history", "**/.node_repl_history",
    "**/*.old",
]


def matches(path, patterns):
    return any(fnmatch.fnmatchcase(path, pattern) for pattern in patterns)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--root", required=True, help="staging folder holding home/")
    ap.add_argument("--patterns", required=True, help="scripts/lite/home_keep.txt")
    ap.add_argument("--dry-run", action="store_true")
    args = ap.parse_args()

    home = os.path.join(os.path.abspath(args.root), "home")
    if not os.path.isdir(home):
        sys.exit("no home folder at " + home)

    with open(args.patterns, encoding="utf-8") as f:
        patterns = [line.strip() for line in f if line.strip() and not line.startswith("#")]

    kept = removed = 0
    for folder, dirs, files in os.walk(home, topdown=True):
        # symlinked folders are entries to prune too, but never descended into
        linked_dirs = [d for d in dirs if os.path.islink(os.path.join(folder, d))]
        for name in files + linked_dirs:
            full = os.path.join(folder, name)
            relative = os.path.relpath(full, home)
            keep = matches(relative, patterns) and not matches(relative, DENY)
            if keep:
                kept += 1
                continue
            removed += 1
            if not args.dry_run:
                try:
                    os.unlink(full)
                except OSError:
                    pass
        dirs[:] = [d for d in dirs if d not in linked_dirs]

    if not args.dry_run:
        # drop folders left empty
        for folder, dirs, files in os.walk(home, topdown=False):
            if folder == home:
                continue
            try:
                os.rmdir(folder)
            except OSError:
                pass

    print(f"kept {kept} home entries, removed {removed}" + (" (dry run)" if args.dry_run else ""))


if __name__ == "__main__":
    main()
