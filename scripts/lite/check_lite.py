#!/usr/bin/env python3
"""Static checks for the Antigem Lite build.

Run from anywhere:  python3 scripts/lite/check_lite.py

It fails (exit 1) on:
  * a reference to a Kotlin package that Lite removed
  * a SettingsSection.X used but not declared in SettingsDialog's enum
  * an L.<key> used in Kotlin that is not in assets/i18n/en.json
  * a manifest component whose class does not exist

No Gradle and no Android SDK are needed. CI runs it before the build.
"""
import json
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
os.chdir(ROOT)

# Kotlin packages/modules that are not part of Lite.
REMOVED = [
    "data.agent.dsh", "data.localllm", "data.egm", "data.miniapps", "data.privatespace",
    "data.rea", "data.websync", "data.x11", "ui.dsh", "ui.local", "ui.miniapps",
    "ui.netcap", "ui.privatespace", "ui.websync", "ui.components.pet",
    "data.androiddev", "ui.settings.chroot", "data.local.chroot",
]

# A trailing method call after an L accessor (L.x.y.takeIf { ... }).
METHOD_SUFFIXES = {"takeIf", "toByteArray", "replace", "let", "run", "also", "apply", "orEmpty", "trim", "ifBlank", "take", "drop"}

errors = []


def kotlin_files(*dirs):
    out = []
    for d in dirs:
        for folder, _, files in os.walk(d):
            out += [os.path.join(folder, f) for f in files if f.endswith(".kt")]
    return out


def strip_comments(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text = re.sub(r"//[^\n]*", "", text)
    return text


# ---- removed packages -------------------------------------------------------------------------
main_files = kotlin_files("app/src/main/java")
for f in kotlin_files("app/src/main/java", "app/src/test"):
    text = open(f, encoding="utf-8", errors="ignore").read()
    for pkg in REMOVED:
        if f"ai.antigem.{pkg}." in text:
            errors.append(f"removed package ai.antigem.{pkg} referenced in {f}")

# ---- SettingsSection --------------------------------------------------------------------------
dialog = open("app/src/main/java/ai/antigem/ui/settings/SettingsDialog.kt", encoding="utf-8").read()
enum_body = dialog.split("enum class SettingsSection", 1)[1].split("\n}", 1)[0]
declared = set(re.findall(r"^\s{4}([A-Z0-9_]+)\s*[({]", enum_body, flags=re.M))
used = set()
for f in kotlin_files("app/src/main/java", "app/src/test"):
    used |= set(re.findall(r"SettingsSection\.([A-Z0-9_]+)", open(f, encoding="utf-8", errors="ignore").read()))
for name in sorted(used - declared):
    if name == "X":  # a KDoc example
        continue
    errors.append(f"SettingsSection.{name} is used but not declared")

# ---- L string keys ----------------------------------------------------------------------------
keys = set(json.load(open("app/src/main/assets/i18n/en.json", encoding="utf-8"))["strings"])
for f in kotlin_files("app/src/main/java"):
    text = strip_comments(open(f, encoding="utf-8", errors="ignore").read())
    for path in re.findall(r"\bL\.([A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z][A-Za-z0-9_]*)+)", text):
        if path in keys or any(k.startswith(path + ".") for k in keys):
            continue
        head, _, tail = path.rpartition(".")
        if tail in METHOD_SUFFIXES and (head in keys or any(k.startswith(head + ".") for k in keys)):
            continue
        errors.append(f"L.{path} is not in en.json (used in {f})")

# ---- manifest components ----------------------------------------------------------------------
ANDROID = "{http://schemas.android.com/apk/res/android}"
NS = ANDROID + "name"
tree = ET.parse("app/src/main/AndroidManifest.xml")
for tag in ("activity", "activity-alias", "service", "receiver", "provider"):
    for node in tree.iter(tag):
        # an activity-alias has no class of its own: it points at one with targetActivity
        name = node.get(ANDROID + "targetActivity") if tag == "activity-alias" else node.get(NS)
        if not name or name.startswith("${") or not (name.startswith(".") or name.startswith("ai.antigem")):
            continue
        cls = name[1:] if name.startswith(".") else name
        simple = cls.rsplit(".", 1)[-1]
        found = subprocess.run(
            ["grep", "-rlE", rf"(class|object|interface) {simple}\b", "app/src/main/java"],
            capture_output=True, text=True
        ).stdout.strip()
        if not found:
            errors.append(f"manifest <{tag} android:name=\"{name}\"> has no class")

# ---- report -----------------------------------------------------------------------------------
if errors:
    print(f"{len(errors)} Lite check(s) failed:", file=sys.stderr)
    for e in errors:
        print("  - " + e, file=sys.stderr)
    sys.exit(1)
print("Lite checks passed")
