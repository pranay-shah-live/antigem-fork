# Handover — Web Sync Settings Pages (Phases 1–4)

**Date:** 2026-12-07 · **Branch:** `merge-test` · **Status:** in progress, uncommitted working tree

## Task context
Port the AntiGem Android app's Settings screens into the WhatsApp-Web-style desktop browser client served by Web Sync. Each Android settings page is exposed as a JSON `SettingsPage` over `/ws` (and `POST /api/web-sync/cmd`), built by pure-JVM handlers, with mutations routed back through `ChatViewModel`/repositories. Phone remains source of truth; browser is a pure UI client.

## What changed (uncommitted)
- New handlers: `Phase1InfoPageHandler`, `Phase2ContextPageHandler`, `Phase3AgentsJarvisPageHandler`, `Phase4ToolsDevicePageHandler` (large; each with an `Adapter` interface for pure-JVM testability).
- `WebSyncSettingsPageBuilder` — resolves page ids/aliases, dispatches build/action/change to handlers, Claude fallback, alias table.
- `WebSyncPageSchema` — JSON builders + `SettingsPageHandler` interface.
- `WebSyncCommandRouter` — added `dispatchSuspend` + `settings_get_page`/`settings_action`/`settings_change` cases; sync fallback.
- `WebSyncStateCoordinator` — `cmd` handling now runs on IO coroutine and replies with `ack` (supports suspend handlers).
- Frontend `webSyncBridge.ts` — `settingAction`/`settingChange` now route host-managed pages via `settings_action`/`settings_change`, with toast suppression and `openUrl`/warning handling; many `sendCmd` → `postCmd`.
- Tests: per-phase tests, `WebSyncPageSchemaTest`, `WebSyncSettingsIntegrationTest`, `webSyncBridge.test.mjs`.

## Key decisions
- Handlers are pure JVM with `Adapter` interfaces + fakes in tests (no Robolectric/Android runtime).
- All canonical pages must resolve to exactly one handler (`defaultHandlers` order fixed).
- Schema forbids `kind = "action"` rows; actions are separate.
- Android-only operations return `androidOnlyFallback = true` warning instead of failing.
- Alias resolution covers short names (`agents`, `jarvis`, `claude`, etc.) and parameterized pages (`PET_EDIT:<id>`, `PROJECT_CHECKPOINTS:<path>`).
- Frontend distinguishes host-managed pages (`page !== 'root'` and not `cat:`/`local:`) from local/cat pages.

## Current status
- Frontend node tests: 4/4 pass (`web-sync-ui/tests/webSyncBridge.test.mjs`).
- TypeScript typecheck not run (no `tsc` binary installed).
- Backend Kotlin compile/tests not run (no local Gradle per repo policy).
- Worktree: 3 modified + 13 untracked files on `merge-test`.

## Relevant paths
- `app/src/main/java/ai/antigem/data/websync/sync/` (handlers, builder, schema, router, coordinator)
- `app/src/test/java/ai/antigem/data/websync/` (phase + integration tests)
- `web-sync-ui/webview/src/webSyncBridge.ts`
- `web-sync-ui/tests/webSyncBridge.test.mjs`
- `WEB_SYNC_STATUS.md`, `docs/web-sync-protocol.md`

## Next steps
1. Run `./gradlew :app:compileDebugKotlin :app:testDebugUnitTest` in CI (or locally if SDK available) to validate new handlers.
2. Wire `WebSyncSettingsPageBuilder.defaultHandlers(...)` into real `WebSyncCommandRouter` construction in app (verify adapter bindings to real managers).
3. Run frontend `tsc --noEmit` after installing typescript.
4. Implement remaining command-router gaps from `WEB_SYNC_STATUS.md` (`set_pinned_order`, choices, projects/tabs, `notes_save`, run start/stop).
5. End-to-end device test over LAN/Tailscale/USB; reconnection/resync coverage; auth negative paths.
6. Update `NEXT_BUILD_ROADMAP.md` / user docs for Web Sync.

## Risks / open
- Backend compile unverified; large handlers may have type errors.
- Real adapter implementations for phases 1–4 still need to be confirmed wired (tests use fakes).
- Command-router gaps and TLS story remain open per `WEB_SYNC_STATUS.md`.
