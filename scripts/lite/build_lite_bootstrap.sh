#!/usr/bin/env bash
# Builds the prebuilt Antigem Lite bootstrap (usr + home) as one zip.
#
# It never runs anything from the source environment: the prefix is pruned with
# dpkg's own file lists (prune_prefix.py), so an x86_64 rootfs can be pruned on
# this arm64 phone too.
#
# Usage:
#   build_lite_bootstrap.sh --abi arm64 --out /sdcard/Download/antigem/lite-bootstrap-arm64.zip
#   build_lite_bootstrap.sh --abi x86_64 --source /path/to/full-x86_64-rootfs.zip --source-prefix /data/data/antigem.ai/files/usr --out ...
#
# Options:
#   --source DIR|ZIP     environment to prune (default: this app's environment)
#   --source-prefix P    usr path as written in the source's dpkg lists (default: this app's prefix)
#   --source-home P      home path as written in the source's dpkg lists (default: this app's home)
#   --out FILE           output zip (required)
#   --work DIR           staging folder (default: $TMPDIR/lite-bootstrap)
#   --no-home            ship an empty home folder
#   --in-place           the source is already a disposable copy: prune it instead of copying
#   --dry-run            only resolve and print the package count
#
# Disk: it copies the whole environment first (about 6 GB here), so keep ~12 GB
# free. The final zip is much smaller.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
MANIFEST="$HERE/lite_packages.txt"
HOME_KEEP="$HERE/home_keep.txt"

SOURCE=""
SOURCE_PREFIX="${PREFIX:-/data/data/antigem.ai/files/usr}"
SOURCE_HOME="${HOME:-/data/user/0/antigem.ai/files/home}"
OUT=""
WORK=""
KEEP_HOME=1
IN_PLACE=0
DRY_RUN=0
ABI="arm64"

while [ $# -gt 0 ]; do
    case "$1" in
        --source) SOURCE="$2"; shift 2 ;;
        --source-prefix) SOURCE_PREFIX="$2"; shift 2 ;;
        --source-home) SOURCE_HOME="$2"; shift 2 ;;
        --out) OUT="$2"; shift 2 ;;
        --work) WORK="$2"; shift 2 ;;
        --abi) ABI="$2"; shift 2 ;;
        --no-home) KEEP_HOME=0; shift ;;
        --in-place) IN_PLACE=1; shift ;;
        --dry-run) DRY_RUN=1; shift ;;
        -h|--help) sed -n '2,30p' "$0"; exit 0 ;;
        *) echo "unknown option: $1" >&2; exit 2 ;;
    esac
done

[ -n "$OUT" ] || { echo "--out is required" >&2; exit 2; }
# The staging folder must be outside usr/ and home/, or the copy would include itself.
if [ -z "$WORK" ]; then
    WORK="$(dirname "$SOURCE_HOME")/lite-work"
    if ! mkdir -p "$WORK" 2>/dev/null; then
        # a source from another install (x86_64 rootfs): its prefix is not writable here
        WORK="${TMPDIR:-/data/user/0/antigem.ai/files/usr/tmp}/lite-bootstrap"
    fi
fi
case "$WORK" in
    "$SOURCE_PREFIX"/*|"$SOURCE_HOME"/*) echo "the work folder must be outside $SOURCE_PREFIX and $SOURCE_HOME" >&2; exit 2 ;;
esac
mkdir -p "$(dirname "$OUT")" "$WORK"
OUT="$(cd "$(dirname "$OUT")" && pwd)/$(basename "$OUT")"
WORK="$(cd "$WORK" && pwd)"

if [ -z "$SOURCE" ]; then
    SOURCE="$(dirname "$SOURCE_PREFIX")"
    echo "source: this environment ($SOURCE)"
fi

echo "[1/6] Unpacking the source..."
SRC="$SOURCE"
if [ -f "$SOURCE" ]; then
    SRC="$WORK/source"
    rm -rf "$SRC"
    mkdir -p "$SRC"
    unzip -q "$SOURCE" -d "$SRC"
    # a zip wrapped in a zip: descend while there is exactly one folder and no usr/
    while [ ! -d "$SRC/usr" ] && [ "$(find "$SRC" -maxdepth 1 -mindepth 1 | wc -l)" -eq 1 ]; do
        only="$(find "$SRC" -maxdepth 1 -mindepth 1)"
        if [ -d "$only" ]; then SRC="$only"; else break; fi
    done
fi
[ -d "$SRC/usr" ] || { echo "source has no usr/: $SRC" >&2; exit 1; }

if [ "$IN_PLACE" = 1 ]; then
    STAGE="$SRC"
    echo "      pruning in place: $STAGE"
else
    STAGE="$WORK/stage"
    echo "[2/6] Copying to the staging folder (this takes a while)..."
    rm -rf "$STAGE"
    mkdir -p "$STAGE/usr" "$STAGE/home"
    # The chroot's proot-distro rootfs holds bind-mounted system folders that can't be read:
    # it is not part of Lite and is left out of the copy.
    if command -v rsync >/dev/null 2>&1; then
        rsync -aH --exclude='var/lib/proot-distro' "$SRC/usr/" "$STAGE/usr/"
        if [ -d "$SRC/home" ]; then rsync -aH "$SRC/home/" "$STAGE/home/"; fi
    else
        cp -a "$SRC/usr" "$STAGE/usr"
        if [ -d "$SRC/home" ]; then cp -a "$SRC/home" "$STAGE/home"; fi
    fi
fi

echo "[3/6] Resolving the Lite package set..."
python3 "$HERE/derive_keep.py" --status "$STAGE/usr/var/lib/dpkg/status" --manifest "$MANIFEST" --mode json > "$WORK/derive.json"
python3 - "$WORK/derive.json" "$WORK/keep.txt" <<'EOF'
import json, sys
data = json.load(open(sys.argv[1]))
open(sys.argv[2], "w").write("\n".join(data["keep"]) + "\n")
print(f"      {len(data['keep'])} packages to keep, {len(data['remove'])} to remove")
if data["missing"]:
    print("      unresolved dependencies: " + ", ".join(data["missing"]))
if data["missing_manifest"]:
    print("      manifest packages not installed in the source: " + ", ".join(data["missing_manifest"]))
    print("      install them first (pkg install …) or take them out of lite_packages.txt")
    raise SystemExit(1)
EOF
if [ "$DRY_RUN" = 1 ]; then
    echo "dry run: nothing was changed"
    exit 0
fi

echo "[4/6] Pruning the prefix (about 3.5 GB of files)..."
python3 "$HERE/prune_prefix.py" --root "$STAGE" --prefix "$SOURCE_PREFIX" --home "$SOURCE_HOME" --keep-file "$WORK/keep.txt"

if [ "$KEEP_HOME" = 1 ]; then
    echo "[5/6] Pruning home to the bootstrap whitelist..."
    python3 "$HERE/prune_home.py" --root "$STAGE" --patterns "$HOME_KEEP"
else
    rm -rf "$STAGE/home"
    mkdir -p "$STAGE/home"
fi

# Never ship host keys, chroot containers or package-manager leftovers.
rm -f "$STAGE"/usr/etc/ssh/ssh_host_* 2>/dev/null || true
rm -rf "$STAGE/usr/var/lib/proot-distro" 2>/dev/null || true
# Only Antigravity ships in the package: drop the other harnesses' launchers and data
# (they are not dpkg-owned, so the prefix prune would keep them).
rm -f "$STAGE/usr/bin/claude" "$STAGE/usr/bin/opencode" "$STAGE/usr/bin/codex" 2>/dev/null || true
rm -rf "$STAGE/home/.claude" "$STAGE/home/.codex" "$STAGE/home/.opencode" \
       "$STAGE/home/.npm-global" "$STAGE/home/.bun" 2>/dev/null || true
# Antigravity's data folder holds sign-in and history: keep the binary only.
rm -rf "$STAGE/home/.gemini" 2>/dev/null || true
rm -rf "$STAGE/home/.local/share/claude" 2>/dev/null || true
# Unowned leftovers of stripped features (the prefix prune only removes dpkg-owned files).
rm -f "$STAGE/usr/bin/rea-mcp" "$STAGE/usr/bin/rea-shell" 2>/dev/null || true
rm -rf "$STAGE/usr/share/antigem-rea" 2>/dev/null || true
# Alternatives left pointing at pruned packages (vim → nvim, java → openjdk): broken links are removed.
find "$STAGE/usr/bin" -maxdepth 1 -type l 2>/dev/null | while read -r link; do
    target="$(readlink "$link")"
    case "$target" in
        *alternatives*|../*|*/usr/bin/*) [ -e "$link" ] || rm -f "$link" ;;
    esac
done
rmdir "$STAGE/usr/libexec/nvim" "$STAGE/usr/libexec/proot" 2>/dev/null || true
rm -rf "$STAGE/usr/tmp"/* 2>/dev/null || true
mkdir -p "$STAGE/usr/tmp"

echo "[6/6] Packing and checking..."
PARTIAL="$OUT.partial"
rm -f "$PARTIAL"
(
    cd "$STAGE"
    zip -r -y -q "$PARTIAL" usr home -x 'usr/tmp/*' '*/.cache/*' '*.sock'
)
if ! unzip -tqq "$PARTIAL" > /dev/null 2>&1; then
    echo "the archive is damaged, nothing was saved" >&2
    rm -f "$PARTIAL"
    exit 1
fi
# (to a file: grep -q would close the pipe early and pipefail would read that as a failure on a big zip)
unzip -Z1 "$PARTIAL" > "$WORK/entries.txt" 2>/dev/null || true
if ! grep -qx -e "usr/bin/bash" -e "usr/bin/sh" "$WORK/entries.txt"; then
    echo "the archive has no usr/bin/bash or usr/bin/sh, nothing was saved" >&2
    rm -f "$PARTIAL"
    exit 1
fi
sync "$PARTIAL" 2>/dev/null || sync
mv -f "$PARTIAL" "$OUT"

echo "done ($ABI):"
echo "  $OUT"
echo "  size:   $(du -h "$OUT" | cut -f1)"
echo "  sha256: $(sha256sum "$OUT" | cut -d' ' -f1)"
