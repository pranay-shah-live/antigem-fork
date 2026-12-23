# Upstream Merge Rubric & Jarvis Automation Guide

Rules for automated upstream syncs from `upstream/main` (`SantoshKurmi/antigem`) into `antigem-fork` (`pranay-shah-live/antigem-fork`).

## 1. Cadence & Safety Boundary
- Run every 2 to 3 days.
- Always work on a fresh branch: `import/upstream-YYYYMMDD` created from `merge-test`.
- Before merging, create a backup tag: `backup/pre-import-YYYYMMDD-HHMM` pointing at `merge-test`.
- **Never** push directly to `merge-test` or `standalone`, never force-push, never run `git reset --hard` or `git clean -f`.
- Output of every run: a pushed import branch (plus optional draft PR) and a short status report. Human approval merges it into `merge-test`.

## 2. Role Split & Oversight
Split merge, review, and approval so the agent resolving conflicts cannot grade its own work.

1. **Maintainer** (OpenCode)
   - Runs `git fetch upstream` and checks `git log --oneline HEAD..upstream/main`.
   - If empty, exits immediately with "No new upstream commits."
   - Creates `import/upstream-YYYYMMDD` (with backup tag) and runs `git merge --no-commit --no-ff upstream/main`.
   - Resolves conflicts strictly using Section 3.
   - Runs `python3 scripts/check_fork_locks.py` and fixes any failures before handing off.
2. **Reviewer** (independent check)
   - Reviews Maintainer's conflict decisions and `git diff --cached` (or `git diff merge-test...HEAD`).
   - Runs `python3 scripts/check_fork_locks.py`.
   - Verifies every item in Section 4 (checklist) and checks for subtle behavior regressions not caught by string locks (e.g., deleted settings rows, dropped `SearchableSetting` tags, overwritten defaults).
   - Approves the branch or sends specific blockers back to Maintainer.
3. **Jarvis** (oversight & approval gate)
   - Oversees both Maintainer and Reviewer.
   - Summarizes merged features, conflict decisions, lock results, and any Section 5 escalation triggers.
   - Asks the **user** for final approval before anything merges into `merge-test` or `standalone`.

## 3. Conflict Resolution Rubric
Apply these rules in strict order.

### Exception: Version & Release Files (always fork-owned)
- Keep ours for `version.json`, `CHANGELOG.md`, release tags, and fork updater/package-ID files.
- Do not copy upstream version bumps or changelog entries into the fork.

### Rule 1: Preserve Fork Features (highest priority)
- **Coexist first**: Combine both the upstream change and the fork behavior so neither is lost.
- **Re-port on refactor**: If upstream rewrote or moved a file so the old fork patch no longer fits cleanly, accept the new upstream structure and **re-implement the fork behavior** on top of the new design.
- **Never silently drop**: Deleting or disabling a fork feature requires user approval.
- Keep all `// [FORK-UNSHACKLE]` markers and update `scripts/check_fork_locks.py` only when a file intentionally moves (and report the move).

### Rule 2: Maximize Upstream Features
- Take all non-conflicting upstream commits, bug fixes, UI updates, and new features.
- Do not revert unrelated upstream improvements just to avoid resolving a nearby conflict.
- Only skip an upstream commit if it directly destroys a protected fork feature and cannot be adapted cleanly.

## 4. Protected Fork Features Checklist
1. **Identity & Updater**: `antigem.ai` package ID in `app/build.gradle.kts` (`defaultConfig.applicationId`), `termux-am-build/build.gradle.kts` (`TERMUX_PACKAGE_NAME`), `TermuxRelocation.kt` (`RELEASE_PACKAGE`, incl. `ai.antigem`→`antigem.ai` rewrite). Fork updater URLs `pranay-shah-live/antigem-fork` (never upstream `SantoshKurmi/antigem`) in `AppUpdateManager.kt`, `AppUpdateDialog.kt`, `CrashActivity.kt`, `AboutHelp.kt` — note AGENTS §4.4 names `SettingsDialog.kt`, which does not exist; `AboutHelp.kt` is the real file. Telemetry stripped: Donate pages + `.github/FUNDING.yml` removed.
2. **Web Sync**: `data/websync/*` (WebSyncManager + `server/` + `sync/`), `ui/websync/WebSyncScreen.kt`, `assets/web-sync/*`, `web-sync-ui/*`. Start/stop hooks in `AntiGemService.kt` (`WebSyncManager.startIfEnabled`, `WebSyncManager.stop()`).
3. **JEV (System-1)**: `data/jev/JevMcp.kt` (`fun call(`, `/jev` endpoint), `data/agent/jev/*` (`JevEngine`, `JevMcpSeeder`, `JevOrchestrator`, `JevResult`, `JevToolSchema`), `AndroidLocalBridgeServer.kt` (`path == "/jev"`, `JevMcp.call(`), wiring in `AgyChatBackend.kt` (`JevOrchestrator`). — AGENTS §4.4's `TrajectoryEngine.initJevOrchestrator` does not exist in this version; orchestration is wired via `AgyChatBackend`/`JevOrchestrator`.
4. **Jarvis In-Chat Pipeline**: all `// [FORK-UNSHACKLE]` markers — `TurnCoordinator.kt`, `AutopilotRunner.kt`, `JarvisGuest.kt`, `JarvisController.kt`, `ChatViewModel.kt` (sendNow intercept), `SlashCommandsCache.kt`, `JarvisManagers.kt`, `JarvisMcp.kt`, `JarvisPreferences.kt`, `JarvisSkill.kt`, `JarvisTasks.kt`, `JarvisDriver.kt`, `JarvisEvents.kt`, `MissionExecutor.kt`, `JarvisChatNotes.kt`, `JarvisContext.kt`, `JarvisForkDefaults.kt`, `MessageBubble.kt`, `MainActivity.kt`, `JarvisTeams.kt`. Enforced by `scripts/check_fork_locks.py` marker minimums.
5. **Cross-Harness Chat Nesting**: `CrossHarnessLinks.kt` (`.antigem/chat-links.json` storage + `hydrate()` / `parentByChild`), single-point hydration in `ChatViewModel.kt` (`allConversations`), link persistence in `JarvisMcp.kt` (`addLink`), refresh in `AgyChatBackend.kt` (`refresh`). Enforced by `scripts/check_fork_locks.py`.
6. **Jarvis & Voice Tweaks**: `allowAgentWhenLocked` in `JarvisPreferences.kt`, `JarvisController.kt`, `JarvisMcp.kt`, `JarvisDisplaySettings.kt` — AGENTS §4.4 names `JarvisSettingsScreen.kt`, which exists but does not carry the flag; `JarvisDisplaySettings.kt` is the real file. `JarvisFloating.kt` (`SOFT_INPUT_ADJUST_RESIZE`). `AgyVoiceCall.kt` (`fun sendText(`, `UserTranscript(`) + `AgyVoiceCallUi.kt` (typed command bar). `AgyVoiceBubble.kt`, `DirectTaskBridge.kt`, `AgyVoicePreferences.kt`. — AGENTS §4.4's `JarvisVoice.deviceVoiceInfos()` / `JarvisVoice.kt` and two-level dropdowns are not present in this version.
7. **Android Automation & Shizuku**: `AndroidAutomation.kt` (`android_run_steps`, `fun maybeWithTree(`, 9 one-shot tools), `AutomationNotificationListenerService.kt`, `ShizukuShell.kt` (`com.krishna.omnishizuku.permission.API_V23` universal Shizuku fork detection). — AGENTS §4.4's `FloatingChatOverlayService.kt` does not exist; `AutomationNotificationListenerService.kt` is the fork's service.
8. **UX Tweaks**: top-of-page "Restart server" button in `ServerControl.kt` (`LocalServerManager.restartServer(`) — AGENTS §4.4 names `ServersSettingsScreen.kt`, which does not exist; `ServerControl.kt` is the real file. Clickable `file://` inline-code paths in `MarkdownContent.kt`. User prompt sidebar search in `ChatSearchCache.kt` (`fun promptsOf(`) and `ChatHistoryDrawer.kt` (`fun startSearch()`).
9. **Removed / fork-divergent behavior**: message queue deleted (`data/agent/queue/*`, `AppQueueCard.kt`, `MessageQueueSettings.kt`), `FloatingBubbleView.kt` removed, Donate pages removed. `ChatHistoryDrawer.kt` retained for sidebar inline chat search.
10. **Battery-drain fix**: no automatic wake lock or forced screen-on. `WorkPower.kt` `forkDefaults` keeps automatic and keep-screen-on off, `JarvisService.kt` holds no wake lock, `AgyVoiceBubble.kt` has no `FLAG_KEEP_SCREEN_ON`. Enforced by `scripts/check_fork_locks.py`.

Submodules: `termux-am` (v0.8.1) and `termux-terminal-emulator` (v0.118.1) are **identical** between `merge-test` and `upstream/main` — no submodule fork differences exist to protect.

## 5. Escalation Triggers (Pause & Notify User)
Stop merging and ask the user only when:
- Upstream replaces or removes the core architecture behind a protected fork feature and re-porting is risky or ambiguous.
- A fork feature cannot coexist with a major upstream feature and one must be dropped.
- `python3 scripts/check_fork_locks.py` still fails after two repair attempts.
- A conflict touches security, permissions, package ID, or signing/release configuration.
- More than one conflict spans the same critical file (`ChatViewModel.kt`, `JarvisMcp.kt`, `AgyChatBackend.kt`, `AndroidLocalBridgeServer.kt`) with unclear behavior.
