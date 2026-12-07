# Handover — Web Sync Settings (Phases 1–4)

**Workspace:** `/data/user/0/antigem.ai/files/home/Antigem-Fork`  
**Notes Plan:** `a0e67841ae43` (*Web Sync Settings — Multi-Phase Plan*, all 5 items checked)  
**Architecture Principle:** Web Sync is purely a browser UI controller of the Android app—no duplicated native file structures; all reads, writes, toggles, and actions delegate to Android's authoritative managers, preferences, and repositories, with clear Android-only fallback messages for hardware/native-UI actions.

---

## 1. Files Changed & Created

### Android (`app/src/main/java/ai/antigem/data/websync/sync/`)
- `WebSyncPageSchema.kt` (559 lines) — `SettingsPageHandler`, `WebSyncActionResult`, `androidOnly` fallback helpers, and pure-JVM `kotlinx.serialization.json` builders matching `web-sync-ui/shared/protocol.ts` and `Settings.tsx`.
- `WebSyncSettingsPageBuilder.kt` (325 lines) — delegates Phases 1–4, normalizes legacy/alias page IDs (`resolvePageId`, including `COMMANDS` for `agy.permissions`), and builds Android settings pages.
- `WebSyncCommandRouter.kt` (634 lines) — adds `settings_change` and `dispatchSuspend`, `optNonBlankString` JSON null-safety, and propagates `message`, `level`, `openUrl`, and `androidOnlyFallback`.
- `WebSyncStateCoordinator.kt` (327 lines) — launches `dispatchSuspend` off the WebSocket reader loop.
- `Phase1InfoPageHandler.kt` (1,469 lines) — `ABOUT`, `CHANGELOG`, `UPDATES`, `DIAGNOSTICS`, `UTILITIES`, `TROUBLESHOOT`.
- `Phase2ContextPageHandler.kt` (1,967 lines) — `GLOBAL_CONTEXT`, `AGENT_MEMORY`, `AGENT_HISTORY`, `SLASH_COMMANDS`, `PROJECT_CHECKPOINTS`.
- `Phase3AgentsJarvisPageHandler.kt` (4,835 lines) — `AGENTS`, `ANTIGRAVITY` (`AGY_CLI`, `AGY_CLOUD`, `AGY_VOICE`), `OPENCODE` (`OPENCODE_PAGE`), `CODEX` (`CODEX_PAGE`), `JARVIS` (main + 10 sub-pages).
- `Phase4ToolsDevicePageHandler.kt` (3,684 lines) — `MCP`, `SKILLS_PLUGINS`, `WEBVIEW_EXTENSIONS`, `SERVERS`, `GITHUB`, `NETWORK_INTERCEPTOR`, `ANDROID_AUTOMATION`, `ADB_CONNECT`, `REA` (`REA_GROUPS`), `ANDROID_DEV`, `PETS` (`PET_EDIT`, `PET_STORE`).

### Web Sync Frontend (`web-sync-ui/`)
- `web-sync-ui/webview/src/webSyncBridge.ts` — `sendCmd` promise correlation via `reqId` (WS `ack` + HTTP POST fallback even on HTTP 400), `settings_change` routing, duplicate-toast suppression, and `openUrl` / `settingDone` handling.
- `web-sync-ui/tests/webSyncBridge.test.mjs` — 8 Node bridge tests.

### JVM Unit & Integration Tests (`app/src/test/java/ai/antigem/data/websync/`)
- `WebSyncPageSchemaTest.kt` (319 lines, 6 `@Test`s)
- `Phase1InfoPageHandlerTest.kt` (524 lines, 8 `@Test`s)
- `Phase2ContextPageHandlerTest.kt` (816 lines, 7 `@Test`s)
- `Phase3AgentsJarvisPageHandlerTest.kt` (837 lines, 6 `@Test`s)
- `Phase4ToolsDevicePageHandlerTest.kt` (784 lines, 7 `@Test`s)
- `WebSyncSettingsIntegrationTest.kt` (1,219 lines, 6 `@Test`s)

---

## 2. Verification Status

- **Node Bridge Tests (`node --test web-sync-ui/tests/webSyncBridge.test.mjs`):** **8/8 passed, 0 failed** (exit 0).
- **Static Cross-File Audit:** All 14 Kotlin files (18,299 lines, 40 `@Test` methods) syntax-balanced; `Adapter`/`DefaultAdapter` parity verified across all 4 phase handlers; 72 `DetailTone` checks clean; all 12 `SettingItem` kinds aligned with `protocol.ts` and `Settings.tsx`.
- **Protected `AGENTS.md` Files:** `git diff` is empty on `app/build.gradle.kts`, `termux-am-build/build.gradle.kts`, `TermuxRelocation.kt`, and `AppUpdateManager.kt`.
- **Pre-existing Unrelated Workspace State (Left Untouched):** `CodexChatBackend.kt` (+4 lines), `HANDOVER.md`, `HANDOVER-CROSS-HARNESS.md`.

---

## 3. CI (done — runs on every push to `merge-test`)

`.github/workflows/web-sync.yml` (new) has two jobs:

1. **Web Sync UI** — `npm --prefix web-sync-ui ci`, `npm --prefix web-sync-ui run typecheck`,
   `node --test web-sync-ui/tests/webSyncBridge.test.mjs`, `npm --prefix web-sync-ui run build`, then a
   freshness gate: the build must not change `app/src/main/assets/web-sync` (Gradle never builds that bundle,
   so the committed one is what ships).
2. **JVM unit tests** — `./gradlew :app:testDebugUnitTest --tests "ai.antigem.data.websync.*"` (44 tests),
   with the reports uploaded when it fails.

`.github/workflows/debug.yml` now also runs `npm ci && npm run build` for `web-sync-ui` before `assembleDebug`,
so a published APK can never carry a stale Web Sync bundle.

**Status:** green on `merge-test` at `b0a93c8c` (both workflows). Getting there required fixing compile errors
the branch had been carrying (see the `fix(build):` and `test(websync):` commits): `ChatViewModel.messages` was
a `Flow` declared as `StateFlow`, `Phase3` used `resetsAt`/`policy.value`, `AndroidAutomation.uiTree` called a
suspend function, `awaitTorch` assigned a boolean to a `Long`, and the test fakes' properties collided with the
Adapter's Java-style `getX()/setX()` JVM signatures.

