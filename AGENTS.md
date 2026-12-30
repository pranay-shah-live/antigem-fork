
## For every AI agent (all models)
- Never use emulator in the system for testing(only if user said you in prompt to start and run inside)
- Project notes & deferred fixes live in `notes.md`; check it for known follow-up items and add future deferred-fix notes there when asked.

### Keep the built-in /antigem guide current
- For questions about using a released app, start with the [published app guide](app-guide/README.md). Match the user's version and channel before quoting Settings paths. The release workflow refreshes these copies from the build.
- The Android build packages `skills/antigem/SKILL.md` and its references from `generateSettingsIndex`. Settings labels, hints, keywords and paths come from the existing search tags and page enums. Keep those accurate. Never edit generated assets.
- When adding or changing a user-facing workflow, shortcut, prerequisite or troubleshooting step that the settings index cannot describe, update `app/src/main/guide/app.md` in the same change. Use a short topic heading and concrete steps with the labels users see. Leave out credentials, account data, project paths and personal settings.
- When changing how Settings pages or parents are declared, keep `buildSrc/src/main/kotlin/ai/antigem/guide/GuideWriter.kt` aligned with the search breadcrumbs.

### Eta chat UI reference
- For Eta visual or interaction work, read `docs/eta_ui_guide/PROGRESS.md` and the relevant phase. Compare against the actual [pinned Eta source](https://github.com/Mangi-11/Eta/tree/0fbbd4b0b1a3559815bbc3f2cb830db529775e95) in `.references/Eta/` before choosing measurements, materials, icons or motion. This local checkout is ignored by Git and is for reference only.
- Under `.references/Eta/app/src/main/kotlin/io/github/mangi/eta/ui/`, start with `app/AgentAppShell.kt`, `components/TopBarBackdrop.kt` and `components/AgentModelPicker.kt` for the header. See `components/GlassBackdrop.kt`, `components/chat/AgentChatBody.kt` and `components/chat/AgentChatInputBar.kt` for the empty and populated chat backdrops, footer gradient and input glass.
- Keep AntiGem's project and agent controls and its taller editor as specified in the guide. Record adaptations and source attribution in the phase log.

### Settings design for every page and subpage
- Read [Settings design rules](docs/eta_ui_guide/08-settings/design.md) before changing Settings UI. Follow [8.alpha](docs/eta_ui_guide/08-settings/alpha.md) for Appearance and Chat & navigation. These rules supersede the earlier nested tile and summary designs.
- Match `SettingsHome` at every depth. Use shared card colors, spacing, plain 24 dp outline icons with no tile or colored background, and title-only links with a mirrored chevron. No subtitle, description, value or badge on a link. Keep search context in search.
- Put every option, checkbox, switch, choice, slider, reorder item, action and subsection in a grouped card, including single rows. Use theme roles for controls and actions. Keep previews small, clearly labeled, local to the choice and free of real side effects. Preserve necessary warnings, accessibility, search targets and caller history.

### Settings platform support and ownership
- For each new or changed Settings page, subpage and row, declare or inherit the [supported clients, owner and requirements](docs/multiplatform_guide/SETTINGS.md#platforms-and-owners). Set page defaults and override only exceptions. Distinguish the device displaying Settings from the host, profile, workspace or account affected. Keep local preferences local.
- Apply the same availability rules to the UI, search, shortcuts, restored routes and Jarvis/MCP access. Keep the generated guide aligned with each build's platform support. Bind edits to the original target. Never redirect a failed remote save or infer a grant from a connection.
- Until [phase 21a](docs/multiplatform_guide/21a.md) supplies shared rules, use the existing availability checks and document new defaults or exceptions in the Settings ledger or owning phase. Preserve the search tag syntax below.

### Settings search: tag every new Settings row
Settings has a search (`app/src/main/java/ai/antigem/ui/settings/search/`). Pages are found automatically (the
`SettingsSection` enum and the agents' sub-page enums); a single row is found only when it is tagged.
When you add a row to any Settings page (switch, slider, choice, text field, action button, card title), tag it where
it is written, with the same `L.…` title text the row shows:

```kotlin
SearchableSetting(SettingsSection.TERMINAL, L.a.b.title, hint = L.a.b.description, keywords = "other words") {
    MyRow(title = L.a.b.title, …)
}
// or, when the row takes a modifier:
modifier = Modifier.searchableSetting(SettingsSection.TERMINAL, L.a.b.title)
```

- Arguments must be plain: `SettingsSection.X` (the page that shows the row), `L.a.b.c` texts (no L functions with
  `{placeholders}`, no templates, no variables), string literals for `keywords` / `page` / `jarvis`.
- Claude Code / OpenCode / Codex / DeepSeek Harness sub-pages: section `CLAUDE_PAGE` (`OPENCODE_PAGE`, `CODEX_PAGE`,
  `DSH_PAGE`) plus `page = "ENUM_NAME"`. `jarvis = "key"` only for a key of JarvisMcp's `settings` list (search then
  shows its value, a switch for true/false ones).
- No separate search file and no extra en.json text: the `generateSettingsIndex` build task writes the index from these
  tags and stops the build on a wrong argument (it names the file and line).
- Don't tag rows of user data (each server, theme, plugin) or rows that only open another page. Full notes:
  `ui/settings/search/SettingsSearchApi.kt`.

-- This whole below prompt only applies to you iig you are gemini models
## 3. Communication & User Interaction Rules

- **Answer Questions First**: When the user asks a question, points out an issue, or argues a design point, ALWAYS answer and explain directly to the user in text first.
- **Do Not Stealth-Edit Files**: Never start modifying code in silence instead of answering the user's question or addressing their direct feedback.
- **Format Parity**: Both JSON and binary gRPC return the exact same protobuf schema and fields from the daemon; never assume or claim they return different keys or formats.
- **Scope-Focused Execution**: Focus strictly on the scope of the requested change; do not refactor unrelated modules or rewrite working code unless requested. If adjacent files or signatures require changes, explain them to the user first.

- **Repo & Workspace Guardrails**: Never execute destructive or automatic repository mutations (`git reset --hard`, `git clean -f`, stash drops, rebases, or force pushes). Do not commit or push changes without explicit user approval. Always verify repo status before modifying version control state.

- **Process Deduplication**: Before starting long-running commands, verify running processes to avoid duplicates. Either wait or terminate old instances.

- **No Local Gradle Builds**: Do not run `./gradlew` install or build commands locally (CI on GitHub Actions handles builds; tests run on the OCI VM, §4.9). Compile or syntax checks are permitted only if explicitly needed.

- **Clarify Uncertainties**: Confirm before making major architectural or breaking decisions, while using standard idioms for routine implementation details.

---

## 4. Upstream Import Guardrails (Must-Follow on Every Merge)

1. **Pre-Merge Cleanliness Check**
   - Verify `git status` is clean before merging and confirm `upstream` points to `https://github.com/SantoshKurmi/antigem/`.
   - **Never run destructive commands like `git reset` or `git clean` unless specifically asked to** (nor `git push --force`).

2. **Package ID Lock (`antigem.ai`)**
   - Always keep `antigem.ai` (10 characters, required by `TermuxRelocation`) in:
     - `app/build.gradle.kts` (`defaultConfig.applicationId`)
     - `termux-am-build/build.gradle.kts` (`TERMUX_PACKAGE_NAME`)
     - `app/src/main/java/ai/antigem/data/local/TermuxRelocation.kt` (`RELEASE_PACKAGE`)

3. **Fork-Owned Updater & Links Lock**
   - Preserve `pranay-shah-live/antigem-fork` URLs in `AppUpdateManager.kt`, `AppUpdateDialog.kt`, `CrashActivity.kt`, and `SettingsDialog.kt`.

4. **Critical Fork-Only Features to Protect**
   - **Core Identity & Updater**: `antigem.ai` package ID (`app/build.gradle.kts`, `termux-am-build/build.gradle.kts`, `TermuxRelocation.kt` including `ai.antigem` -> `antigem.ai` rewrite), `pranay-shah-live/antigem-fork` URLs & debug-build updater (`AppUpdateManager.kt`, `AppUpdateDialog.kt`, `CrashActivity.kt`, `SettingsDialog.kt`), telemetry stripped
   - **Web Sync**: `data/websync/*`, `ui/websync/*`, `assets/web-sync/*`, `web-sync-ui/*`
   - **JEV (System-1) Integration**: `data/jev/*`, `data/agent/jev/*`, `TrajectoryEngine.initJevOrchestrator`, `AndroidLocalBridgeServer` `/jev`
   - **Persistent Overlay Window**: `FloatingChatOverlayService.kt`
   - **Jarvis & Voice Call Upgrades**: `allowAgentWhenLocked` (`JarvisPreferences.kt`, `JarvisController.kt`, `JarvisMcp.kt`, `JarvisSettingsScreen.kt`), `JarvisFloating.kt` (`SOFT_INPUT_ADJUST_RESIZE`), `AgyVoiceCall.sendText()` (`UserTranscript` + disconnect feedback), `AgyVoiceCallUi.kt` typed command bar, `AgyVoiceBubble.kt`, two-level language/voice dropdowns (`JarvisVoice.deviceVoiceInfos()`, `JarvisSettingsScreen.kt`)
   - **Jarvis in-chat pipeline (explicit trigger, one serialized turn per chat)**: `ChatViewModel.sendNow` intercept + hidden guest chat filter (`ChatViewModel.kt`, `AgentChats`), `JarvisController.interceptChatCommand`, `JarvisGuest` (`TurnCoordinator` env wiring, `/jarvis-autopilot`), `TurnCoordinator.kt` (per-chat turn, stop latching, explicit `Outcome`), `AutopilotRunner.kt` (truthful finished/stopped/limit/failed rounds), `SlashCommandsCache.kt` autopilot hint. Keep the `[FORK-UNSHACKLE]` markers in these files; `scripts/check_fork_locks.py` enforces them.
   - **Cross-Harness Chat Nesting**: `CrossHarnessLinks.kt` (`.antigem/chat-links.json` storage + `hydrate()`), single-point hydration hook in `ChatViewModel.kt` (`allConversations` combining `CrossHarnessLinks.parentByChild` so UI screens stay untouched), `JarvisMcp.kt` (`addLink` on `taskStart`), `AgyChatBackend.kt` (`refresh`). Enforced by `scripts/check_fork_locks.py`.
   - **Android Automation & Shizuku**: `AndroidAutomation.kt` (`android_run_steps`, `maybeWithTree`, 9 one-shot tools) + `AutomationNotificationListenerService.kt`, `ShizukuShell.kt` (universal Shizuku fork detection)
   - **Claude usage pill**: `ClaudeChatBackend.showFetchedRateLimits` (one source for the 5h/7d chip, like Codex and Antigravity: a fresh `/usage` fetch sets it, the next stream `rate_limit_event` replaces it; never cleared by a fetch) wired from `ChatViewModel` (`claudeAccount.onFreshUsage`), read by `ClaudeChatControls.kt`
   - **Battery-drain fix**: no automatic wake lock or forced screen-on (`WorkPower.kt` `forkDefaults` keeps automatic and keep-screen-on off, `JarvisService.kt` holds no wake lock, `AgyVoiceBubble.kt` no `FLAG_KEEP_SCREEN_ON`)
   - **Phone MCP relay (survives network changes)**: `agy_ide_bridge/pkg/mcprelay` (keeps `127.0.0.1:8767` on the server, saved tool lists while the phone is away), started by `main.go` from `ANTIGEM_MCP_RELAY`, set in `RemoteServerManager.launchScript`; the app then forwards to 8967 (`RELAY_UPSTREAM_PORT`) and retries a failed forward without giving up
   - **UX**: Top-of-page "Restart server" button (`ServersSettingsScreen.kt`), clickable inline code file paths (`MarkdownContent.kt`), user prompts in sidebar inline chat search (`ChatSearchCache.kt`, `ChatHistoryDrawer.kt`)

5. **Conflict Resolution Rule**
   - Whenever any new upstream commit conflicts with or threatens to overwrite any protected fork feature, **inform the user** and find a way to import the new commit without overwriting the fork's feature—combining both so they can coexist.

6. **Staged Verification Before Commit**
   - Always merge with `--no-commit` first (on the import branch, §7).
   - Run `python3 scripts/check_fork_locks.py` before committing — it fails if the `antigem.ai` package ID changed in any locked file or this fork's updater URLs were overwritten. Fix and re-run until it passes, then inspect `git diff --cached` on the package-ID and updater files.

7. **Upstream Remote & Branch Tracking (configure once, survives reinstall)**
   - `upstream` remote: `https://github.com/SantoshKurmi/antigem.git` (fetch only; never pushed to).
   - `origin` remote: `https://github.com/pranay-shah-live/antigem-fork.git` (your fork; you push here after manual approval).
   - Local branches track `upstream/main` only:
     - `merge-test` → `upstream/main`
     - `standalone` → `upstream/main`
   - To re-configure after a reinstall / fresh clone:
     ```bash
     git remote add upstream https://github.com/SantoshKurmi/antigem.git
     git fetch upstream --prune
     git branch --set-upstream-to=upstream/main merge-test
     git branch --set-upstream-to=upstream/main standalone
     ```
   - Bringing upstream changes in is a **manual, non-destructive process you must approve** — on a throwaway import branch, never directly on `merge-test`:
     ```bash
     git fetch upstream
     git tag backup/pre-import-$(date +%Y%m%d-%H%M) merge-test   # rollback point; keep until the import is merged and safely pushed
     git log --oneline HEAD..upstream/main   # review first
     git checkout -b import/upstream-$(date +%Y%m%d) merge-test
     git merge --no-commit --no-ff upstream/main   # resolve conflicts preserving the §4.4 fork features
     python3 scripts/check_fork_locks.py             # must pass before committing (§4.6)
     git add -A && git commit                        # inspect git diff --cached first
     git push origin import/upstream-<date>          # then merge into merge-test via PR after review; never force-push
     ```
   - **Rollback:** import not merged yet → delete the import branch (`git branch -D import/upstream-<date>`); `merge-test` is untouched. Already merged and pushed → `git revert -m 1 <merge-commit>` on `merge-test` and push (the revert push triggers a fresh debug build). Last resort → restore the backup tag with `--force-with-lease` (a deliberate, one-time decision). After a successful import, delete the backup tag.
   - `origin/merge-test` and `origin/standalone` on GitHub are **not** overwritten automatically; merging commits to them is your manual decision.

8. **Development → Final (`merge-test` → `standalone`) and releases**
   - `merge-test` is the development branch: every push builds a debug APK (`debug.yml`) and upstream imports land here (§7). `standalone` is the final branch, not developed on: a fast-forward mirror of the last QC-passed `merge-test` commit.
   - Promote after fetching (from any clone): `git push origin merge-test:standalone`. GitHub accepts only fast-forwards, so a diverged `standalone` refuses the push instead of losing work — that refusal means something was committed on `standalone` by mistake; move it to `merge-test` and retry, never resolve conflicts on `standalone`.
   - A release's version bump and changelog entry are committed on `merge-test` **before** promoting, never on `standalone` (a standalone-only commit breaks the fast-forward). `version.json` may hold a beta name; a beta publishes as a pre-release that is not "Latest" (`release.yml`).
   - Releasing is by manual tag only, never by promoting: after promoting, tag the final tip from the Standalone clone (`git tag vF<version>` then `git push origin vF<version>`). The pushed tag must equal `v` + `scripts/release_version.py name` output — `release.yml` refuses mismatches — and builds/publishes that release when the tag is pushed. The workflow then commits the regenerated `CHANGELOG.md` back to `merge-test` (never to `standalone`, which would break the fast-forward), and the promoted `standalone` must already contain the current `release.yml` for a tag push to trigger it.
   - Re-aligning after an accidental standalone-only commit: `git push origin merge-test:standalone --force-with-lease`, after confirming the current `standalone` tip — a deliberate, one-time decision, not a routine step.

9. **Lessons from the 2026-12-27 `v3.0.0-beta.8` import (apply on every import)**
   - **Selective cherry-pick beats a full merge** when upstream adds telemetry or release metadata: take only the feature/fix commits. Always skip analytics/telemetry commits (telemetry is stripped in this fork), upstream release metadata (`version.json`, `published.json`, `CHANGELOG.md`, `app-guide/beta/*` snapshots — the fork owns its updater feed and versioning), merge commits whose second parent is a release-metadata commit, and policy-default changes that weaken the battery lock (`WorkPowerPolicy` `automaticMinutes` — the fork lock is `WorkPower.kt` `forkDefaults` with automatic + keep-screen-on off). Verify the skip/take set against §4.4 before importing anything.
   - **Dry-run conflicts first:** `git merge-tree --write-tree --name-only merge-test upstream/main`. Resolve every conflict by *combining* (upstream fix + fork hook), never wholesale `--ours`/`--theirs` on the chat backends or `ChatViewModel.kt` — that drops `[FORK-UNSHACKLE]` `sendNow`, `CrossHarnessLinks.hydrate`, Claude `showFetchedRateLimits` + `claudeAccount.onFreshUsage`, and the Jarvis intercept.
   - **No app message queue.** The app message queue is removed from this fork on purpose (16 December; reconfirmed 30 December 2026). Never restore it: skip upstream queue changes, including offline saved messages. Keep only the small shared types in `data/agent/queue/QueueTurn.kt`; agents' own queues and `QueuedMessagesCard` stay. Both check scripts fail if the queue returns.
   - **CI-proven pitfalls (each broke the build once):** concatenating ours+theirs at a signature line duplicates `startPersistentStream` and the nested function swallows the rest of the class (hundreds of "unresolved reference" errors); an `override fun` may not specify default parameter values; upstream hunks reference members the fork may not declare yet (`store.sending`/`onSendCancelled`/`onSendQueued`, `ComposerStart`, `securityManager` visibility, a dropped `val text = content.trim()`). After resolving, grep that every referenced symbol is actually defined.
   - **Compile and test on the OCI VM, never on the Azure VM.** Copy the tree to a new folder there and run `:app:testDebugUnitTest` (Android SDK `/mnt/media/android-sdk`, Go under `/home/ubuntu/ci-tools-20261226/go/bin`). Pushes to `merge-test` still trigger `debug.yml`; read failures with `gh run view <id> --log-failed`.
   - **Lite (`antigem-lite`):** when the delta from lite's base is small (a handful of commits), cherry-pick onto `antigem-lite` instead of re-distilling (`scripts/lite/*`, `docs/antigem-lite.md` are for large jumps). Lite deletions stay deleted: upstream files referencing removed packages (chroot, X11, WebSync, mini-apps, …) must be adapted to drop the reference — never re-add the package — and `python3 scripts/lite/check_lite.py` must pass before pushing. Lite keeps the stripped `ChatViewModel`/minimal queue (no `ComposerSend`, no queue UI); its `debug.yml` is manual-dispatch only, so trigger it with `gh workflow run debug.yml --ref antigem-lite`.
   - **After a green build:** promote with `git push origin merge-test:standalone` (fast-forward only, §8). Versions: `F*` on `merge-test`/`standalone`, `L*` on `antigem-lite` (aligned at 2.8.1 as of 2026-12-27); never edit versions on `standalone`.

10. **Guardrails from the 2026-12-30 import review (that import built green with donation screens back and the message queue half connected)**
   - **No bulk or scripted conflict resolution.** Read every hunk and note in the commit message why it is ours, theirs or combined.
   - **Run the import check before committing:** `python3 scripts/check_import.py --base <commit before the import>`. It fails on conflict markers, files the fork deleted that are back, new mentions of removed features, manifest entries declared twice, repeated text keys and settings pages nothing links to. To take a deleted file back on purpose, add it to `RESTORED` in the script with the reason.
   - **Review what still differs:** run it again with `--drift` (add `--old-upstream <upstream commit of the previous import>`). It compares the whole tree, not only the new commits. For each listed file read `git diff upstream/main -- <file>` and label every difference: fork feature, skipped on purpose, or lost by mistake. Fix the last kind before committing.
   - **Never revert a commit partly.** Go through every file in `git show --stat <sha>`, including texts, guide, docs and images.
   - **Green CI only means it compiles.** Before promoting: `check_fork_locks.py`, `check_import.py` and the unit tests pass, new screens can be reached, and the changed features are tried on a phone.
