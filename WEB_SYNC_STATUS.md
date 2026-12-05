# Web Sync (WhatsApp-Web feature) — Done / Left

> Scope: WhatsApp-Web-style desktop-browser sync for the AntiGem Android app.
> Phone is the primary device; desktop browser is a pure UI client (no PC-side agents/files).
> Source of truth: `docs/web-sync-protocol.md` (Protocol v1) + `app/.../data/websync/*` + `app/src/main/assets/web-sync/*`.

---

## ✅ Done

### Server & transport
- `WebSyncServer` single-origin gateway (default port `8443`, binds `0.0.0.0` only while enabled).
- Static web client bundle served from `assets/web-sync/` (`index.html`, `app.js`, `qr.js`, `styles.css`) with SPA fallback + MIME + path-traversal guard (`serveStaticAsset`).
- Loopback proxy for `/proxy/bridge/*` and `/proxy/hub/*` with server-side header injection (raw bridge tokens never reach browser) — `WebSyncProxy`.
- WebSocket codec (`WebSyncWsCodec`) + unit tests.
- Same-origin `Origin` validation for `/ws/*` upgrades.

### Pairing & auth
- Flow A: QR pairing (`pair/init` → QR `{v,id,challenge}` → phone scan → `claimToken` → `pair/claim`).
- Flow B: 6-digit code fallback with 3-attempt limit, `423 Locked` on 3rd failure, `410` on expiry.
- `HttpOnly; SameSite=Strict` `ag_websync` cookie + `X-WebSync-CSRF` enforcement on mutating requests.
- Session store (`WebSyncSessionStore`) + pairing manager (`WebSyncPairingManager`) with tests.

### State sync
- `WebSyncStateCoordinator`: snapshot + incremental `event` deltas with monotonic `seq` and ring buffer.
- `hello_ack` / `snapshot` / `event` / `ack` / `pong` server→client; `hello` / `ping` / `cmd` client→server.
- Phone settings UI: `WebSyncScreen` wired into `SettingsDialog`; lifecycle via `WebSyncManager` (start/stop, port prefs) invoked from `AntiGemService`.

### Command router (handled `cmd` actions)
`new_chat`, `select_conversation`, `send_message`, `stop_streaming`, `delete_conversation`, `fork_conversation`, `rename_conversation`, `toggle_pin`, `set_new_chat_agent`, `select_model`, `set_thinking_preference`, `clear_attachments`, `approve_tool`, `reject_tool`, `approve_all_tools`, `reject_all_tools`, `switch_project`, `close_tab`, `select_tab`, `reorder_tabs`, `update_setting`, `notes_list`, `notes_delete`.

### Terminal
- PTY WebSocket relay (`WebSyncTerminalRelay`): `output` / `sessions` / `exited` server→client; `input` / `resize` / `create` / `select` / `close` client→server.

### Tooling / CI
- Mock server (`docs/web-sync-mock-server.mjs`) + pairing unit tests (Phase 5).
- CI: `compileDebugKotlin` + `testDebugUnitTest` gate on merge-test; setup-java v5.

---

## ⏳ Left / To confirm

### Command router gaps (in protocol v1 but not yet in `WebSyncCommandRouter`)
- `set_pinned_order`
- `submit_choices`, `skip_choices`, `cancel_choices`
- `add_project`, `remove_project`, `open_tab`
- `notes_save`
- `run_start`, `run_stop`
> Verify whether any are handled inside `WebSyncStateCoordinator` before implementing; otherwise add handlers + client buttons.

### Cleanup / correctness
- Stale "Phase 3 / Phase 4" comments: `WebSyncServer.kt:628` placeholder text said UI "will be mounted in Phase 4" though assets are already served — wording updated to "is mounted". `WebSyncManager.kt:13` had no Phase 4 wording (only a KDoc reference).
- `WebSyncManager` KDoc references an "upcoming" settings UI that already exists (`WebSyncScreen`).

### Hardening / not yet evidenced
- End-to-end device test on real LAN / Tailscale / USB (`adb forward`) — only mock + unit tests present.
- Reconnection / `lastSeq` resync behaviour under packet loss (ring-buffer overflow path) not covered by tests.
- Auth negative-path tests (CSRF missing, cross-origin WS reject, cookie tampering).
- Rate-limiting / lockout persistence across server restarts for pairing.
- Production TLS/`wss` story (currently plain `http`/`ws` on LAN) — decide if needed.

### Docs
- Update `NEXT_BUILD_ROADMAP.md` (still F2.0.3 floating-window content) or add a dedicated Web Sync roadmap.
- Document actual network-reachability setup steps (Tailscale/USB) for end users.