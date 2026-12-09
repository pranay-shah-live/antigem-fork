# Lite bootstrap

Builds the prebuilt bootstrap shipped with Antigem Lite: a Termux environment
between the minimal base (~33 MB) and the full rootfs (~350 MB), holding only the
packages the retained features need. Everything else installs later with
`pkg install`.

## Pieces

| File | What it does |
|---|---|
| `lite_packages.txt` | apt packages to keep (the manifest) |
| `home_keep.txt` | home files that may travel in the zip (harness binaries, shell rc) |
| `derive_keep.py` | resolves the manifest + base + hard dependencies against a dpkg status file |
| `prune_prefix.py` | deletes the other packages using dpkg's file lists, rewrites the status |
| `prune_home.py` | whitelists home and refuses credentials |
| `build_lite_bootstrap.sh` | copies, prunes, packs and checks one ABI |

Nothing from the source environment is executed: the prefix is pruned by
reading dpkg's own database. That is why an x86_64 rootfs can be pruned on this
arm64 phone.

## Build

```bash
# arm64, from this app's environment (the only ABI shipped for now)
bash scripts/lite/build_lite_bootstrap.sh --abi arm64 \
  --out /sdcard/Download/antigem/lite-bootstrap-arm64.zip
```

The script can prune a rootfs of another ABI (`--source`, `--source-prefix`,
`--source-home`), but no x86_64 artifact is built or shipped.

Requirements: `bash`, `python3`, `dpkg`, `zip`, `unzip`, and `rsync` (only to
copy the source without the chroot's unreadable proot mounts). The manifest's
packages must be installed in the source environment; the script stops and
names any that are missing.

Staging needs about 12 GB free (`--work` picks the folder; it must be outside
`usr/` and `home/`): the script copies the whole source environment first.

`--dry-run` only resolves and prints the package counts. `--no-home` ships an
empty home folder. `--in-place` prunes a source that is already a disposable
copy.

## What ends up inside

- Every package of `lite_packages.txt`, its `Depends`/`Pre-Depends` closure,
  Termux's base essentials and Essential/required packages.
- Only the Antigravity harness binary (`agy`), named in `home_keep.txt`; no
  configs, tokens, sessions, chats or history. Claude Code, Codex and OpenCode
  install later from the app.
- No host SSH keys, no apt lists/archives, no logs, no caches, no proot-distro
  containers.

## After building

1. Check the printed sha256 and size.
2. Upload the zip as a GitHub release asset on the fork.
3. Pin URL, size and sha256 per ABI in the app (`BootstrapSource.Lite`).
4. Install it once through the app on a clean install and run the retained
   features (terminal, git, harnesses, automation) as the smoke test.
