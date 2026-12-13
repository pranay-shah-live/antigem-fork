WEB SYNC SETTINGS — REVIEW NOTES
================================

Date: 2026-12-07
Reviewer: Maintainer
Scope: Phases 1–5 implementation (HANDOVER-WEBSYNC-SETTINGS.md + codebase)

================================================================
PART 1: TECHNICAL IMPLEMENTATION NOTES
================================================================

1. Thread blocking on settings commands
   File: WebSyncCommandRouter.kt — dispatch()
   Problem: Settings commands (get page, action, change) use runBlocking(Dispatchers.IO)
   with a 60-second timeout. The WebSocket reader thread blocks for the entire
   duration. If the command is slow (e.g., daemon IPC), the browser appears frozen.
   Fix: Route all settings commands through dispatchSuspend() which is already
   called from onClientMessage via scope.launch(Dispatchers.IO). Remove the
   synchronous dispatch() path for settings commands entirely.

2. Nested runBlocking in snapshot builder
   File: WebSyncStateCoordinator.kt — buildSnapshotJson()
   Problem: Calls kotlinx.coroutines.runBlocking { settingsRegistry.exportAllJson() }
   inside a method that may be invoked from a coroutine context. Nested runBlocking
   on the same dispatcher is a deadlock risk.
   Fix: Make buildSnapshotJson() a suspend function. Update callers
   (onClientConnected, "hello" handler) to call it within their existing
   scope.launch blocks.

3. Page routing prefix bug
   File: WebSyncPageSchema.kt — SettingsPageHandler.supports()
   Problem: prefix.endsWith(":*") && pageId.startsWith(prefix.removeSuffix("*"))
   removes only "*" leaving ":". So pageId must start with ":" which is never true.
   Fix: Change removeSuffix("*") to removeSuffix(":*").

4. Preference flows without defaults
   File: WebSyncSettingsRegistry.kt — read lambdas
   Problem: Uses flow.first() which suspends indefinitely if the flow never emits.
   Affected: commandAutoExecutionPolicy, defaultApprovalScope, and any other
   preference read using first().
   Fix: Use firstOrNull() with a sensible default value, or provide a
   timeout with withTimeoutOrNull.

5. WebSocket send thread safety
   File: WebSyncStateCoordinator.kt — onClientMessage "cmd" handler
   Problem: client.sendText() is called from scope.launch(Dispatchers.IO).
   If WsClient.sendText is not thread-safe, concurrent acks could corrupt.
   Fix: Verify WsClient implementation. If not thread-safe, synchronize
   or post to a single-threaded dispatcher.

6. State coordinator scope
   File: WebSyncStateCoordinator.kt
   Note: Uses Dispatchers.IO for all coroutines including ViewModel observation.
   ViewModel flows should ideally be collected on Dispatchers.Main.immediate
   or the ViewModel's own scope to avoid unnecessary thread hops. Low risk
   but worth noting for performance.

7. Missing Phase 5 in handover document
   The HANDOVER-WEBSYNC-SETTINGS.md originally covered only Phases 1–4.
   Phase 5 (Phase5CommandsPageHandler.kt, 452 lines) was added in commit
   c7869571 but was not documented. Document has been updated.

================================================================
PART 2: PRODUCT LANGUAGE SUGGESTIONS
================================================================

1. "Android-only fallback" messaging
   Current: "X is only available in the AntiGem Android app: [detail]"
   Suggestion: Make it actionable. Instead of just stating unavailability,
   offer a deep link or QR code to open the setting on the phone.
   Example: "This setting requires the Android app. Tap to open on your phone →"

2. Security preset labels
   Current: "Default — ask every time", "Full machine — files outside the
   workspace are open", "Turbo — run commands and read files on its own"
   Suggestion: Add risk indicators. Users scanning presets should immediately
   see which are safe vs. permissive.
   Example: "Default (Safe) — asks before every command"
            "Full machine (Moderate) — access outside workspace"
            "Turbo (Permissive) — runs commands autonomously"

3. Approval scope options
   Current: ONCE, SESSION, PROJECT, ALWAYS
   Suggestion: Rename for clarity. "SESSION" is ambiguous (session of what?).
   Consider: "This time only", "This conversation", "This project", "Always"

4. Command auto-execution policy
   Current: OFF, AUTO, EAGER
   Suggestion: These terms are developer-facing. Consider user-facing labels:
   "Never (always ask)", "Auto (ask risky commands)", "Eager (run everything)"

5. Android-only fallback tone
   Current: level = "warning"
   Suggestion: Use "info" instead of "warning" for expected limitations.
   Users shouldn't feel alarmed that a feature needs the app — that's by design.

6. Settings page titles
   Current page IDs: ABOUT, CHANGELOG, UPDATES, DIAGNOSTICS, etc.
   Suggestion: These are internal identifiers. Ensure the displayed titles
   are human-friendly (e.g., "About AntiGem", "What's New", "Diagnostics").

7. Preset tile descriptions
   The "presets" item kind exists but the Phase 5 handler's preset tiles
   should include a "recommended" badge on the Default preset to guide
   new users toward the safe option.

8. Empty states
   Several list items have emptyText parameters. Ensure all empty states
   have helpful guidance (e.g., "No projects yet. Add one from the Android app.")

9. Toast suppression
   The bridge already suppresses duplicate toasts. Consider adding a
   "don't show again" option for androidOnlyFallback messages so users
   aren't repeatedly told the same limitation.

10. Settings change acknowledgment
    Current: Returns ok/message/level but no confirmation of what changed.
    Suggestion: Include the updated value in the ack so the UI can
    optimistically update without a full page refresh.

================================================================
SUMMARY
================================================================

Architecture: Sound. Clean separation of concerns, testable design.
Blocking issues: 3 (items 1–3 in technical section).
Product polish: 10 suggestions for improved UX messaging.
Overall: Ready for merge after addressing blocking items.