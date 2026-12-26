# Antigem Lite (`L2.8.0`)

Antigem Lite is a separate, smaller, non-debuggable Antigem app (`antigem.lt`) distilled from `standalone` (`vF2.8.0` / `4be84d77`) that installs beside the full app (`antigem.ai`).

## Identity & Ports

| | Full app | Lite app |
|---|---|---|
| `applicationId` | `antigem.ai` | `antigem.lt` |
| Launcher label | AntiGem | Antigem Lite |
| Kotlin namespace | `ai.antigem` | `ai.antigem` |
| Release bridge / hub / browser MCP | `1238` / `1239` / `8767` | `1246` / `1247` / `8777` |
| Debug bridge / hub / browser MCP | `1238` / `1239` / `8767` | `1248` / `1249` / `8778` |
| `isDebuggable` | debug=`true`, release=`false` | always `false` (R8 + AOT) |

## Retained features
- AI harnesses: Antigravity, Claude Code, Codex (including Codex realtime voice), OpenCode, DeepSeek Harness (`DSH`), on-device LLM (`localllm`)
- Dev & workspace: IDE, Terminal, Files, Git, Checkpoints, Run, Connect to PC, SSH remote sessions
- Networking & automation: Netcap (Network Interceptor), Android Automation + Shizuku, NotificationListenerService, JEV, Virtual Screen, Browser/MCP
- Productivity & comms: Notes, widgets/shortcuts, floating chat bubble, Jarvis, Teams, notifications, voice calls & dictation, AGY Cloud (off by default)
- Core vF2.8.0 infra: `devicelink`, `http`, `power`, `foundation`, `navigation`, `mcprelay`
- English-only UI (`app/src/main/assets/i18n/en.json` via `:i18n-core`)

## Removed features
- Ubuntu `chroot`
- Pets / Floating Mascot
- Web Sync (`data/websync`, `ui/websync`, `assets/web-sync`, `web-sync-ui`)
- REA (Reverse Engineering)
- Android Development (`androiddev`)
- Mini Apps (+ SDK & docs)
- STEM rendering (`render`)
- EGM
- Private Space (`ManageSpaceActivity` is kept)
- X11 desktop
- Non-English translation runtime (`LanguageRepo`, `LanguageUpdateCheck`, `LanguageMcp`, `LanguageLocals`, `LocalLanguage`, `LanguageScreen`, `LanguageTextsScreen`, `scripts/i18n`) — `LanguageManager` is a minimal English-only stub.
