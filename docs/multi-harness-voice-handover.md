# Multi-Harness Voice & Delegation Handover (2026-12-19)

For the next agent resuming work in `/home/antigem/Antigem-Fork` (branch `merge-test`).

## 1. Current State
- **Repo**: `/home/antigem/Antigem-Fork` on `merge-test` (tracking `origin/merge-test`, `pranay-shah-live/antigem-fork`).
- **Latest pushed commit**: `ef25ac8a` (`feat(voice): relay harness replies via PreInvocation hook + fix new-chat ID tracking`).
- **CI build**: GitHub Actions run `504934...` passed (10m20s).
- **APK**: `https://github.com/pranay-shah-live/antigem-fork/releases/download/vF2.1.0-debug/AntiGem-Fork-vF2.1.0-debug.apk`
- **Local uncommitted edit**: `docs/multi-harness-voice-blueprint.md` (Section 5 updated with `ef25ac8a` and Stages 1-6).
- **Untracked files (do not touch)**: `docs/agy-voice-architecture.md`, `docs/antigem-lite.md`, `docs/marvis.md`, `scripts/lite/`.
- **Plan doc**: `/home/antigem/Antigem-Fork/docs/multi-harness-voice-blueprint.md`.

## 2. Hard Constraints
- Readbacks **must** use **AGY native voice (Cleo / Gemini Live)**. Never use Android TTS or `JarvisVoice`.
- **No local Gradle builds** (`./gradlew` is CI-only).
- Always run `python3 scripts/check_fork_locks.py` before committing.
- Never commit/push without explicit user approval. Never run destructive git commands.
- Never use `sudo`/`su` without explicit user request.
- Never guess missing phone-side data (e.g., Call log is in-memory during a live call only). Ask the user.
- Hold position on sound tradeoffs; verify logic against actual code each turn.
- Keep responses direct and concise; no em dashes.

## 3. Recent Commits (oldest -> newest)
1. `6dc51fd8`: Fixed readback echo loop (`AgyVoiceCall.sendText(..., forwardToChat = false)`), stripped HTML comments, and guarded `JarvisMcp.kt` (`manager_id: "voice"` rejected unless `isVoiceChatBusy()`).
2. `dd5e2e04`: Added in-process Kotlin `JevMcp.call("jev_yes_no", ...)` input routing (1.5s timeout, fail-open, threshold `0.35`), stripped `<!-- thought -->` and `<details>` blocks, added `bridgeAudioOpenUntilMs` + `Chimes.pulse`, wired `CrossHarnessLinks.refresh()` into `AgyChatBackend.syncAgyConversations()` and `ChatViewModel.onAppForegrounded()`.
3. `e8717d5e`: Added `closeBridgeAudio()` to prevent stale trivia windows leaking filler on routed tasks; passed last 2 chat messages into Jev `state`.
4. `ef25ac8a`: Replaced ignored `sendText()` readback with `PreInvocation` hook relay in `app/src/main/assets/voice-bridge/hooks.json` (inline `python3 -c`, polls `~/.antigem/voice-bridge-ws/reply-<conversationId>.txt` every 0.25s up to 60s, deletes it, injects `systemMessage` for 1 tiny Flash echo turn back to Cleo). Bumped `VOICE_BRIDGE_HOOK_VERSION` to `2` in `AgyChatBackend.kt`. Added `activeChatId(target)` in `HarnessVoiceBridge.kt` to fix `codex-new` / `opencode-new` placeholder ID drops.

## 4. Key Facts (Save Time)
- **`Voice.proto` trap**: `agy` hub ignores `user_transcript` in `VoiceClientMessage`. That is why `sendText()` readbacks never worked and why `ef25ac8a` uses the `PreInvocation` hook relay.
- **OpenCode MCP prefix**: OpenCode requires `<server>_<tool>` prefixes (e.g., `android_automation_mcp_android_torch`). Rule already added to `/home/antigem/.config/opencode/AGENTS.md` (outside repo).
- **Mechanical delegation**: `/home/antigem/bin/delegate` (symlinked at `/home/antigem/.local/bin/delegate`) runs `codex exec` or `opencode run --format json` directly (zero Jarvis) and atomically writes `"<childId>": "<parentId>"` to `/home/antigem/.antigem/chat-links.json`.
- **Linked test chats in `/home/antigem/.antigem/chat-links.json`**:
  - `01a28e1c-7885-7f52-a4f6-99ac6e503bbc` (Codex) -> `2ef5e9c9-1d7a-4fdd-ba23-9b77838b40c8`
  - `ses_d71a20930ffej6kxKRpGfI6CIL` (OpenCode review) -> `2ef5e9c9-1d7a-4fdd-ba23-9b77838b40c8`
- **ADB on VM**: `droidauto tunnel start` connects `127.0.0.1:5555` for fast `adb pull` (`droidauto shell` truncates stdout at 60,000 chars).

## 5. Next Steps (Verify on `ef25ac8a` APK)
1. **Codex readback (existing + `codex-new`)**: confirm Call log shows `Bridge <- CODEX (<modelId>): readback queued (...)` and Cleo speaks the real answer verbatim.
2. **OpenCode readback + prefixed MCP tools**: confirm clean readback (no thought leak) and `android_automation_mcp_android_torch` works in one shot.
3. **Jev routing + audio gate**: trivia (`"What is 2 + 2?"`) stays on Gemini; task right after trivia plays `Chimes.pulse`, calls `closeBridgeAudio()`, and stays silent until readback.
4. **Cross-harness nesting**: confirm `01a28e1c` and `ses_d71a2093` nest under `2ef5e9c9-1d7a-4fdd-ba23-9b77838b40c8` (`[2 ^]`).
5. **Cleanup & promotion (after tests pass)**:
   - Remove temporary `.agents/` test hook files.
   - Add voice-bridge files to `scripts/check_fork_locks.py`.
   - Decide keep/revert on DeepFilterNet (`b24968eb`, +28 MiB APK).
   - Optional: auto-save Call log to disk on call end.
   - Promote `merge-test` -> `standalone`.
