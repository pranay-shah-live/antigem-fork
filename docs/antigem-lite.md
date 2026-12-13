# Antigem Lite

Antigem Lite is a separate, smaller Antigem app that installs beside the full
one. This branch (`antigem-lite`) builds only Lite.

## Identity

| | Full app | Lite app |
|---|---|---|
| applicationId | `antigem.ai` | `antigem.lt` |
| Launcher label | AntiGem | Antigem Lite |
| Icon | the Antigem icon | the same icon |
| Kotlin namespace | `ai.antigem` | `ai.antigem` (shared code) |

Both IDs are exactly 10 bytes, the length of `com.termux`: the Linux environment
is rewritten byte for byte to the running app's package name, so the two apps can
coexist with independent data folders and independent Linux environments.

The `antigem.ai` package-ID lock in `AGENTS.md` applies to the full app. The Lite
branch is a deliberate exception; it must not be merged back into the full
branch without restoring that ID and the removed features.

## Retained features

AI harnesses: Claude Code, Codex, OpenCode, Antigravity.
Dev & workspace: IDE, Terminal, Files, Git, Checkpoints, Run.
PC & web: Connect to PC, Web Sync, WebView and custom plugins, Browser MCP tools.
Android & automation: Android Automation + Shizuku, JEV, Virtual Screen.
Productivity: Notes, home-screen widgets and shortcuts, floating chat bubble.
Also kept: agent memory and global context, skills and MCP servers, search,
voice calls and dictation, SSH remote sessions, English UI strings.

Kept for now: Jarvis and Teams (Marvis groundwork, see `docs/marvis.md`) and AGY
Cloud (off by default in its settings).

## Removed

Netcap, REA, Mini Apps, Pets, STEM rendering, EGM, in-app translation tooling
(English only), on-device local LLM, Private Space, X11, DeepSeek Harness,
Ubuntu chroot.

## Bootstrap

The Lite bootstrap is a prebuilt zip between the minimal Termux base (~33 MB)
and the full rootfs (~350 MB): only the packages the retained features need,
the rest installable later with `pkg install`. It is built for arm64 by
`scripts/lite/build_lite_bootstrap.sh` (see `scripts/lite/README.md`) and hosted
as a fork GitHub release asset, pinned with URL, size and sha256. x86_64 is not
shipped for now.

## Updating

Lite reads its own version metadata on this branch and downloads a Lite-named
APK. The updater checks the downloaded APK's package ID before installing, so
Lite can never install the full app beside itself (or the reverse).
