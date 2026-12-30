#!/usr/bin/env python3
"""Check an upstream import for things that came back, broke, or got lost (see AGENTS.md section 4.10).

    python3 scripts/check_import.py --base <commit before the import>            # must pass before committing
    python3 scripts/check_import.py --base <commit before the import> --drift    # also list what still differs from upstream

--ref <commit> checks a commit instead of the working tree. Fails (exit 1) on conflict markers, files this fork
deleted that are back, new mentions of features this fork removed, manifest components declared twice, repeated keys
in en.json, and settings pages nothing links to. It does not compile or prove behaviour: run the unit tests too.
"""

import argparse
import json
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from collections import Counter

# Never allowed back, whatever --base says.
DENIED_PATHS = re.compile(
    r"^(\.github/FUNDING\.yml|published\.json|scripts/(test_)?publish_updates\.py"
    r"|app/src/main/java/ai/antigem/ui/donate/.*|app/src/main/res/.*/upi_donation\..*"
    r"|app/src/(main|test)/java/ai/antigem/data/updater/PublishedUpdates(Test)?\.kt"
    r"|app/src/main/java/ai/antigem/data/agent/queue/(MessageQueueManager|AndroidQueueStorage|QueueFiles|QueueLimits)\.kt"
    r"|app/src/main/java/ai/antigem/ui/(components/(AppQueueCard|OfflineQueueDialog)|chat/OfflineMessages"
    r"|settings/chat/MessageQueueSettings)\.kt"
    r"|app/src/(test|androidTest)/java/ai/antigem/.*/(MessageQueueManager|QueueFiles|QueueArrow)Test\.kt)$"
)

# Files the fork had dropped and then took back on purpose. Add a line only with the reason.
RESTORED = {}

# Features this fork removed. Old stubs mention them, so only a rise over --base fails. "telemetry" is not listed:
# the chat header's usage readout is called that too, and upstream's tracking code all says "analytics".
BANNED = r"donat(e|ion)|\bupi\b|analytics|PublishedUpdates"
BANNED_IN = ["app/src/main", "app/build.gradle.kts", "build.gradle.kts", "gradle", ".github", "README.md"]

MANIFEST = "app/src/main/AndroidManifest.xml"
STRINGS = "app/src/main/assets/i18n/en.json"
SECTIONS = "app/src/main/java/ai/antigem/ui/settings/SettingsSection.kt"
ANDROID = "{http://schemas.android.com/apk/res/android}"


def git(*args, ok=(0,)):
    run = subprocess.run(["git", *args], capture_output=True, text=True, errors="replace")
    if run.returncode not in ok:
        sys.exit(f"git {' '.join(args)}: {run.stderr.strip()}")
    return run.stdout


class Tree:
    """The working tree (ref None) or a commit."""

    def __init__(self, ref):
        self.ref = ref

    def files(self):
        if self.ref:
            return set(git("ls-tree", "-r", "--name-only", self.ref).splitlines())
        listed = set(git("ls-files", "--cached", "--others", "--exclude-standard").splitlines())
        return listed - set(git("ls-files", "--deleted").splitlines())

    def read(self, path):
        if self.ref:
            return git("show", f"{self.ref}:{path}")
        with open(path, encoding="utf-8", errors="replace") as f:
            return f.read()

    def grep(self, pattern, *args, paths=()):
        """[(path, rest of the line)]"""
        where = [self.ref] if self.ref else ["--untracked"]
        cmd = ["grep", "-I", "-P", *args]
        cmd += [*where, "-e", pattern] if not self.ref else ["-e", pattern, *where]
        out = git(*cmd, "--", *paths, ok=(0, 1))
        if self.ref:
            out = "\n".join(line.removeprefix(self.ref + ":") for line in out.splitlines())
        return [tuple(line.split(":", 1)) for line in out.splitlines() if ":" in line]


def conflict_markers(tree):
    return [f"{path}:{rest}: conflict marker" for path, rest in tree.grep(r"^(<{7}|>{7}|\|{7})( |$)", "-n")]


def returned_files(tree, base, old_upstream):
    now = tree.files()
    dropped = set(git("ls-tree", "-r", "--name-only", old_upstream).splitlines()) - base.files()
    bad = {p for p in now if DENIED_PATHS.match(p)} | (dropped & now)
    return [f"{p}: this fork deleted it and it is back" for p in sorted(bad - RESTORED.keys())]


def banned_mentions(tree, base):
    def count(t):
        paths = [p for p in BANNED_IN if any(f == p or f.startswith(p + "/") for f in t.files())]
        return Counter(path for path, _ in t.grep(BANNED, "-i", "-n", paths=paths))

    before, now = count(base), count(tree)
    return [f"{p}: {n} lines mention a removed feature, {before[p]} before the import"
            for p, n in sorted(now.items()) if n > before[p]]


def repeated_components(tree):
    app = ET.fromstring(tree.read(MANIFEST)).find("application")
    names = Counter(c.get(ANDROID + "name") for c in app
                    if c.tag in ("activity", "activity-alias", "service", "receiver", "provider"))
    return [f"{MANIFEST}: {name} declared {n} times" for name, n in names.items() if n > 1]


def repeated_strings(tree):
    repeated = []

    def pairs(items):
        repeated.extend(k for k, n in Counter(k for k, _ in items).items() if n > 1)
        return dict(items)

    json.loads(tree.read(STRINGS), object_pairs_hook=pairs)
    return [f"{STRINGS}: key {k} appears twice" for k in repeated]


def orphan_pages(tree, base):
    """Settings pages that exist but nothing outside SettingsSection.kt names. Old ones are left alone."""
    def orphans(t):
        entries = set(re.findall(r"^    ([A-Z][A-Z0-9_]+)\(", t.read(SECTIONS), re.M))
        used = {m for path, line in t.grep(r"\b[A-Z][A-Z0-9_]{2,}\b", "-n", paths=["app/src/main/java"])
                if path != SECTIONS for m in re.findall(r"\b[A-Z][A-Z0-9_]{2,}\b", line)}
        return entries - used

    return [f"{SECTIONS}: nothing shows or links to {p}" for p in sorted(orphans(tree) - orphans(base))]


def drift(tree, base, upstream, old_upstream):
    """Shared files that differ from upstream. Each needs a reason: fork feature, skipped on purpose, or a mistake."""
    ours = tree.files()
    theirs = set(git("ls-tree", "-r", "--name-only", upstream).splitlines())
    right = [tree.ref] if tree.ref else []
    changed_upstream = set(git("diff", "--name-only", old_upstream, upstream).splitlines())
    touched = set(git("diff", "--name-only", base.ref, *right).splitlines()) | (ours - base.files())
    rows = []
    new = set(git("ls-files", "--others", "--exclude-standard").splitlines()) if not tree.ref else set()
    for path in sorted(new & theirs):  # git diff reads files not yet added as deleted
        if tree.read(path) != git("show", f"{upstream}:{path}"):
            rows.append(("NOT ADDED", 0, 0, path))
    for line in git("diff", "--numstat", "--no-renames", upstream, *right).splitlines():
        added, lost, path = line.split("\t")
        if path in ours - new and path in theirs and added != "-":
            state = "imported" if path in touched else "UNTOUCHED" if path in changed_upstream else "older"
            rows.append((state, int(lost), int(added), path))
    print("\nStill different from upstream (upstream lines missing here / lines only here):")
    for state, lost, added, path in sorted(rows, key=lambda r: (r[0], -r[1])):
        print(f"  {state:12} -{lost:<5} +{added:<5} {path}")
    for path in sorted((changed_upstream & theirs) - ours):
        print(f"  {'MISSING':12} {'':13} {path}")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--base", required=True, help="last commit before the import")
    parser.add_argument("--upstream", default="upstream/main")
    parser.add_argument("--old-upstream", help="upstream commit of the previous import (default: merge base)")
    parser.add_argument("--ref", help="check this commit instead of the working tree")
    parser.add_argument("--drift", action="store_true", help="also list files that differ from upstream")
    args = parser.parse_args()

    old = args.old_upstream or git("merge-base", args.base, args.upstream).strip()
    tree, base = Tree(args.ref), Tree(args.base)
    failures = (conflict_markers(tree) + returned_files(tree, base, old) + banned_mentions(tree, base)
                + repeated_components(tree) + repeated_strings(tree) + orphan_pages(tree, base))
    if args.drift:
        drift(tree, base, args.upstream, old)
    if failures:
        print("\nImport check FAILED:")
        for failure in failures:
            print(f"  - {failure}")
        return 1
    print("\nImport check OK. Unit tests and a read through the --drift list are still needed.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
