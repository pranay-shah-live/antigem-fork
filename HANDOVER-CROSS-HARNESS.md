# Handover — Cross-Harness Chat IDs & Context Sharing

**Date:** 2026-12-07 · **Branch:** `merge-test` · **Status:** analysis complete, no code changes

## Task context
Investigate whether every chat/conversation in the AntiGem app (regardless of harness: AGY, Claude Code, Codex, OpenCode, DSH, Local) is assigned an app-specific chat ID, and whether one harness can read another harness's chat by ID when they share a project directory. Source conversation: Codex thread `01a24cdc-60b1-7993-9943-6cc690e0a4b2` (not the Web Sync work chat; `HANDOVER.md` is left intact).

## Findings / decisions
- `Conversation` model (`domain/model/Models.kt`) mints an app-generated `id` (UUID or harness-prefixed) plus `sessionId` at creation time. Every harness's `startNewChat()` creates a `Conversation`, so every chat gets an app-specific ID.
- ID formats differ by harness:
  - AGY: `UUID.randomUUID().toString()`
  - Claude Code: `UUID.randomUUID().toString()` (`sessionId = id`)
  - Codex: `"codex-new-" + UUID.randomUUID()`
  - OpenCode: `newId("ses", …)` → `ses_<hex><random>`
  - DSH: `"session-" + UUID.randomUUID()`
  - Local: `"local-new-" + UUID.randomUUID()`
- History storage is per-harness and isolated: each backend keeps its own `_conversations` list and its own transcript store (Agy `ChatSessionStore`/daemon, Claude/Codex/OpenCode/DSH transcripts, Local `LocalChatStore`).
- `ChatViewModel.allConversations` merges all backends for the sidebar only (`distinctBy { id }`); it does not share history.
- `ChatViewModel.selectConversation(id, agent)` resolves the owning harness via `agentOf(id)`, then dispatches to that single backend's `selectConversation(id)`. No cross-harness lookup occurs.
- `workspaceUri` on a `Conversation` records the project folder but does not expose one harness's chat to another.
- `GlobalContext` is app-wide context shared with every agent, but it is not per-chat history.
- Conclusion: one harness cannot read another harness's chat by ID; there is no built-in import/cross-harness context mechanism. Copying content manually is the only current option.

## Current status
- Analysis and answer delivered in the source conversation.
- Follow-up questions about workarounds/MCPs/tools were raised but not resolved (conversation ended with `/jarvis`).
- No application code or `HANDOVER.md` was modified.

## Research findings (step 2) — workarounds/MCPs/tools for reading other harness chats

### What exists today

1. **App-level unified reader (best workaround): `jarvis_mcp`**
   - Served by `AndroidLocalBridgeServer` at `http://127.0.0.1:<bridge port>/jarvis` (`McpEndpoint.JARVIS`).
   - Tools `jarvis_list_chats`, `jarvis_get_chat`, `jarvis_read_chat`, `jarvis_search_chats` operate over `ChatViewModel.allConversations` and `JarvisController.readChat(id)`, which already dispatches to the owning backend's transcript loader (Claude/OpenCode/Codex/Local/DSH/AGY).
   - Works across harnesses **only when the harness has `jarvis_mcp` configured** (Settings → Jarvis → Setup → "Add the Jarvis MCP server"; Claude/Codex/OpenCode/DSH/AGY each keep their own MCP config). Once configured, an agent in one harness can call `jarvis_list_chats`/`jarvis_read_chat` to read another harness's chat by id.
   - Limitations: read-only-ish (there is also `jarvis_send_to_chat`/`jarvis_new_chat`, but no import/attach); requires the app to be running and the target chat to be loadable by its backend; no automatic injection of another chat's history into the current chat's context.

2. **Harness-native stores (direct file/API access, same machine)**
   - **Codex**: sessions are JSONL under `~/.codex/sessions/YYYY/MM/DD/rollout-*.jsonl` plus `~/.codex/session_index.jsonl`; each row carries `cwd`/`runtime_workspace_roots`, so chats can be filtered by shared project directory. Readable with normal file tools, but needs JSONL parsing.
   - **DeepSeek Harness (DSH)**: chats on disk under `~/.dsh/sessions/<slug of cwd>/<session id>/` as zstd-compressed `session.v<N>.jsonl.zstd`, with a projection in `~/.dsh/storages/session_projcache/sessions/<id>.json`. Bridge reads these directly (Go), even while dsh is stopped.
   - **Claude Code**: no local transcript files in this environment; transcripts are served by the bridge at `/api/claude/sessions/{id}/history` (see `ClaudeBridgeClient.history`). Reachable only through the bridge/HTTP.
   - **OpenCode**: one `opencode serve` per bridge; sessions/history come from its v2 HTTP API relayed by the bridge (`/api/opencode/...`). Reachable only through the bridge.
   - **Antigravity (AGY)**: conversation list via the hub; messages via trajectory steps (`IdeApiClient`/`getCascadeTrajectorySteps`). Stored under the hub/brain, not a shared project folder.
   - **Local**: `LocalChatStore` on the phone only.

3. **Shared project directory is *not* shared history**
   - `Conversation.workspaceUri` records the project folder, and `allConversations` merges lists for the sidebar, but storage stays per-harness. A shared `cwd` does not expose one harness's transcript to another.
   - `GlobalContext` is app-wide text injected into every chat; it is not per-chat history and cannot carry another chat's messages.

### Workarounds summary
- **Best today**: configure `jarvis_mcp` in the harness that needs to read, then use `jarvis_list_chats(project=…)` + `jarvis_read_chat(id=…)`. This is the only unified, cross-harness path already implemented.
- **Codex/DSH only**: read their on-disk session files directly (filter by `cwd`/project slug) when the app/bridge is unavailable; requires format-specific parsing (JSONL / zstd JSONL).
- **Claude/OpenCode/AGY**: go through the bridge HTTP API or `jarvis_mcp`; no direct file access.
- **Manual**: copy/paste content (current fallback).

### Feasibility notes for a future "import/cross-harness context" feature (step 4)
- A read-only adapter already has a template: `JarvisController.readChat(id)` dispatches by `knownAgentOf(id)` / `agentOfChat(id)` and calls each backend's `loadMessages(id)`. New import work should reuse these rather than touching storage internals.
- ID ambiguity: AGY/Claude ids are bare UUIDs while others are prefixed (`codex-new-…`, `ses_…`, `session-…`, `local-new-…`). Distinct-by-id in the merged sidebar already guards Compose keys; prefixing AGY/Claude (step 3) would make ownership unambiguous without changing storage.
- Preserve isolation: adapters must be read-only and must not leak a backend's auth/transport details; cross-harness injection should be explicit (user-chosen chat) rather than automatic, to avoid context blow-up and stale data.

## Relevant paths
- `app/src/main/java/ai/antigem/domain/model/Models.kt` (`Conversation`)
- `app/src/main/java/ai/antigem/data/agent/AgentChatBackend.kt`
- `app/src/main/java/ai/antigem/data/agent/agy/AgyChatBackend.kt`
- `app/src/main/java/ai/antigem/data/agent/claude/ClaudeChatBackend.kt`
- `app/src/main/java/ai/antigem/data/agent/codex/CodexChatBackend.kt`
- `app/src/main/java/ai/antigem/data/agent/opencode/OpenCodeChatBackend.kt`
- `app/src/main/java/ai/antigem/data/agent/dsh/DshChatBackend.kt`
- `app/src/main/java/ai/antigem/data/agent/local/LocalChatBackend.kt`
- `app/src/main/java/ai/antigem/ui/chat/ChatViewModel.kt` (`allConversations`, `agentOf`, `selectConversation`)
- `app/src/main/java/ai/antigem/data/context/GlobalContext.kt`

## Next steps
1. Decide whether to implement cross-harness chat context/import (new feature) or leave as-is.
2. ~~Research workarounds/MCPs/tools for reading other harness chats from a shared project directory~~ — done; see "Research findings (step 2)" above.
3. Consider prefixing AGY/Claude IDs with a harness tag to eliminate theoretical UUID-collision/ambiguity in the merged sidebar.
4. If implementing import, define a read-only adapter per backend transcript store and a UI entry point in `ChatViewModel`/`ChatScreen`.

## Risks / open
- Workarounds/MCP research was not completed.
- Any cross-harness feature must preserve per-harness isolation and not leak storage internals.
