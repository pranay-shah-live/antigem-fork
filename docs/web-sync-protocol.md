# AntiGem Web Sync Protocol (v1)

WhatsApp-Web-style desktop browser sync for the AntiGem Android app.
The **Android phone is the primary device** (all agents, files, projects, terminal PTYs, and settings run on the phone). The **desktop browser is a pure UI client** with zero PC-side agentic access, zero PC-side environment, and zero files written to PC disk.

---

## 1. Architecture & Origin Model

- **Single Origin:** `WebSyncServer` runs inside `AntiGemService` (default port `8443`, bound to `0.0.0.0` only while Web Sync is enabled).
- **Network Reachability:**
  - **Same LAN (Wi-Fi ↔ Wi-Fi or Wi-Fi ↔ Ethernet):** Direct connection to phone's Wi-Fi IPv4 address.
  - **Different Networks (Tailscale / WireGuard):** Direct connection to phone's VPN/tunnel IPv4 address (e.g. `100.x.y.z`, `wg0`/`tun0`).
  - **USB (`adb forward tcp:8443 tcp:8443`):** Connect via `http://localhost:8443` (automatic browser Secure Context).
- **Loopback Proxy:** `agy_ide_bridge` (`127.0.0.1:1236`) and `agy` hub (`127.0.0.1:1237`) stay bound to `127.0.0.1`. `WebSyncServer` proxies `/proxy/bridge/*` and `/proxy/hub/*` server-side and injects the phone's `x-ag...` / CSRF headers so raw bridge tokens never reach the browser.

---

## 2. Pairing & Session Authentication

### Flow A: Desktop Generates QR, Phone Scans QR (Primary)
1. Browser loads `GET /` (unauthenticated pairing view) and calls `POST /api/web-sync/pair/init` with `{ "deviceName", "browser", "os" }`.
2. Phone returns `{ "pairSessionId", "challenge", "code", "expiresInSec": 120 }`.
3. **Desktop browser renders a QR code** containing JSON:
   ```json
   { "v": 1, "id": "<pairSessionId>", "challenge": "<challenge>" }
   ```
4. User opens **AntiGem → Settings → Web Sync → Scan QR** on the phone and scans the desktop screen.
5. Phone verifies `challenge` locally and approves `pairSessionId`.
6. Browser (listening on `WS /ws/web-sync-pair?id=<pairSessionId>` or polling `GET /api/web-sync/pair/status?id=<pairSessionId>`) receives `{ "status": "approved", "claimToken": "<one-time-token>" }`.
7. Browser calls `POST /api/web-sync/pair/claim` with `{ "pairSessionId", "claimToken" }`.
8. Server responds `200 OK` with `Set-Cookie: ag_websync=<sessionToken>; HttpOnly; SameSite=Strict; Path=/` and `{ "sessionId", "csrfToken", "deviceName" }`.

### Flow B: 6-Digit Code Fallback (No Camera Required)
1. Browser calls `POST /api/web-sync/pair/init`.
2. Phone's Web Sync screen shows the incoming browser request (`Chrome on Windows · 192.168.1.x`) and its **6-digit `code`**.
3. User types the 6-digit code in the browser (`POST /api/web-sync/pair/verify-code` with `{ "pairSessionId", "code" }`).
4. Max **3 attempts** per pairing session; on 3rd failure, server returns `423 Locked` and invalidates the session.
5. On success, server sets the `HttpOnly; SameSite=Strict` cookie and returns `{ "sessionId", "csrfToken" }`.

### Authenticated Request Rules
- All `/api/web-sync/*` (except `/pair/*` and `/health`), `/ws/web-sync`, `/ws/web-sync/terminal`, and `/proxy/*` require a valid `ag_websync` cookie.
- Mutating HTTP requests (`POST`, `PUT`, `PATCH`, `DELETE`) must also include `X-WebSync-CSRF: <csrfToken>`.
- WebSocket upgrades (`/ws/*`) enforce strict same-origin `Origin` header validation (`Origin` host must match `Host` header).

---

## 3. Unified WebSocket Protocol (`/ws/web-sync`)

### Server → Client Messages
- `hello_ack`: `{ "type": "hello_ack", "seq": 42, "phoneName": "...", "protocolVersion": 1 }`
- `snapshot`: Full initial state (or sent when client's `lastSeq` is older than ring buffer):
  ```json
  {
    "type": "snapshot",
    "seq": 42,
    "activeAgent": "AGY",
    "newChatAgent": "AGY",
    "enabledAgents": ["AGY", "CLAUDE", "OPENCODE", "CODEX", "LOCAL"],
    "conversations": [ ... ],
    "pinnedIds": ["..."],
    "currentConversation": { ... },
    "messages": [ ... ],
    "isStreaming": false,
    "isLoadingConversation": false,
    "conversationError": null,
    "availableModels": [ ... ],
    "selectedModelId": "...",
    "thinkingPreference": "...",
    "pendingApprovals": [ ... ],
    "queuedMessages": [ ... ],
    "attachments": [ ... ],
    "projects": [ ... ],
    "activeProject": { ... },
    "openTabs": [ ... ],
    "activeTabPath": null,
    "settings": [ ... ]
  }
  ```
- `event`: Incremental delta with monotonic `seq`:
  ```json
  { "type": "event", "seq": 43, "topic": "messages_delta|conversations|approvals|projects|tabs|settings|toast|streaming", "payload": { ... } }
  ```
- `ack`: Command acknowledgement:
  ```json
  { "type": "ack", "reqId": "uuid", "ok": true, "error": null, "data": { ... } }
  ```
- `pong`: `{ "type": "pong" }`

### Client → Server Messages
- `hello`: `{ "type": "hello", "lastSeq": 0 }`
- `ping`: `{ "type": "ping" }`
- `cmd`: `{ "type": "cmd", "reqId": "uuid", "action": "<action>", "payload": { ... } }`

#### Supported `cmd` Actions
- **Chats & Agents:** `new_chat`, `select_conversation`, `send_message`, `stop_streaming`, `delete_conversation`, `fork_conversation`, `rename_conversation`, `toggle_pin`, `set_pinned_order`, `set_new_chat_agent`, `select_model`, `set_thinking_preference`, `clear_attachments`
- **Approvals & Choices:** `approve_tool`, `reject_tool`, `approve_all_tools`, `reject_all_tools`, `submit_choices`, `skip_choices`, `cancel_choices`
- **Projects & IDE:** `switch_project`, `add_project`, `remove_project`, `open_tab`, `close_tab`, `select_tab`, `reorder_tabs`
- **Settings:** `update_setting` (`{ "key": "...", "value": ... }`)
- **Notes & Run:** `notes_list`, `notes_save`, `notes_delete`, `run_start`, `run_stop`

---

## 4. Terminal PTY WebSocket (`/ws/web-sync/terminal?sessionId=<id>`)
- Server → Client: `{ "type": "output", "data": "<utf8/ansi>" }`, `{ "type": "sessions", "sessions": [...] }`, `{ "type": "exited", "sessionId": "..." }`
- Client → Server: `{ "type": "input", "data": "..." }`, `{ "type": "resize", "cols": 120, "rows": 36 }`, `{ "type": "create", "cwd": "..." }`, `{ "type": "select", "sessionId": "..." }`, `{ "type": "close", "sessionId": "..." }`
