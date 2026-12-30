# ACP client contract and coverage ledger

[Roadmap](ROADMAP.md) · [Reviewed tags and counts](INVENTORY.md) · [Host contract](ARCHITECTURE.md) · [Tests](ACCEPTANCE.md)

These are **implementation requirements and test targets**. No row is a claim of current app support. Read the [v1 specification](https://agentclientprotocol.com/protocol/v1/overview), [v2 Preview](https://agentclientprotocol.com/protocol/v2/overview) and [migration guide](https://agentclientprotocol.com/protocol/v2/migration) alongside the exact tagged schemas. Where current guidance has moved, preserve a fixture for the tagged behavior and track the change separately.

## Connection rules

- One program connection, one selected dialect, one ordered stream. Use [stdio](https://agentclientprotocol.com/protocol/v1/transports) for both versions. A private AntiGem connection to a bridge is a different protocol. Do not implement a proposed ACP HTTP transport by guessing from MCP. Keep a replaceable transport interface for future specifications and explicitly supported custom transports.
- New profiles default to v1 during Preview. Offer **v1 only**, **prefer v2 Preview with v1 allowed** and **require v2 Preview**. Record the actual result. Send the highest enabled version. Read the selected version before decoding version-specific fields. Reject unsupported, higher, invalid or policy-disallowed results. For a v1 selection from a v2 request, do not assume v1 callbacks were advertised. If needed, reconnect with reviewed v1 initialization before opening a session. No downgrade on auth, permission, malformed data, timeout or a broken prompt.
- Serialize initialization. v1 uses `clientInfo`, `clientCapabilities` and `agentInfo`, `agentCapabilities`. v2 requires `info` on both sides and uses one `capabilities` field per side. Send an explicit object for supported client features. Treat omitted capabilities as unavailable, including peers that omit the group entirely. Empty marker objects count as supported only where defined. Test pre-init requests, duplicate initialization, partial capability groups, malformed lists and new fields at every depth. Keep a fresh process as the normal renegotiation path. For v2 peers supporting [repeated initialization](https://agentclientprotocol.com/protocol/v2/initialization), repeat only before other requests and wait for each answer.
- UTF-8, newline-delimited JSON-RPC 2.0 objects. Escape embedded line breaks. Keep diagnostics on stderr. Handle split multibyte sequences, multiple frames per read, invalid Unicode, CRLF, duplicate keys, excessive depth, huge lines, partial final lines, short writes, blocked pipes and EOF. Cap bytes before allocating whole frames. No outbound batches. Reject v2 batches with a single invalid-request error. Preserve numerical precision and ID types. Use fresh opaque string IDs, distinguish `1` and `"1"`, and scope by connection generation and direction. Track the v2 safe integer rule in [current guidance](https://agentclientprotocol.com/protocol/v2/overview) separately from the beta file.
- Requests receive exactly one success or error while connected. Notifications have no response. Never reply to a response. Resolve IDs independently in both directions, even when a peer blocks the current prompt awaiting a nested request. Keep reading while the user decides. Delivery order is significant within a session. Buffer early setup events by verified pending connection and session under tight limits. Never guess the receiving window or execute an unbound callback.
- A safe feature requires compatible wire support, the peer's actual advertisement or a baseline rule, a local implementation, host availability and a current grant. A session or individual item can narrow this further. Record why an action is unavailable. Recompute after reconnect, auth change, workspace change, policy change or a fresh setup result.

## Method inventory

Each row needs a happy path, missing capability, wrong owner or state, malformed shape and transport-loss case where applicable. `→` travels from client to agent, `←` from agent to client. **N** marks a notification. A dash means the method is absent. Numbers in the last column refer to ACP phases and their matching T cases.

| v1 | v2 Preview | Behavior and acceptance boundary | Phase |
| --- | --- | --- | --- |
| → `initialize` | same | Negotiate version, implementation, capabilities and login methods. No other work until success. | 02, 05 |
| → `authenticate` | → `auth/login` | Only an advertised agent-handled method. Terminal methods launch separately. | 09 |
| → `logout` | → `auth/logout` | v1 needs auth.logout. In v2 a nonempty authMethods requires both login and logout, otherwise neither may be called. | 09 |
| → `auth/status` | same | Gate on auth.status. Read-only even before login. | 09 |
| ← `auth/status_update` N | same | Update the scoped account display. Recheck effective identity before dispatch. | 09 |
| → `session/new` | same | Bind cwd, reviewed servers, supported roots, instructions and initial options. Store returned native ID. v1 requires the mcpServers list even when empty. v2 can omit it. | 04–05, 10 |
| → `session/load` | — | v1 loadSession flag, history streamed before success. | 10 |
| → `session/resume` | same | v1 sessionCapabilities.resume reattaches without replay. v2 supports optional replay. | 10 |
| → `session/list` | same | v1 list capability. v2 baseline session group. Filter, page and isolate owners. | 10 |
| → `session/close` | same | v1 close marker. v2 baseline session group. Resolve active work and release resources. | 10 |
| → `session/delete` | same | Explicit delete marker and user confirmation. Show effect on active work, history and peer storage. | 10 |
| → `session/set_title` | same | Title marker. Distinguish peer title from a local alias. Confirm or restore on rejection. | 10 |
| → `session/options` | same | Options marker. Inspect before setup without creating a chat. Advisory results can expire. | 11 |
| → `session/set_mode` | — | v1 only when modes are available. Prefer config options for a duplicated control. | 11 |
| → `session/set_config_option` | same | Apply one advertised setting. Refresh the full returned option list. | 11 |
| → `session/prompt` | same | v1 response ends a turn. v2 response confirms insertion. See lifecycle below. | 04–05 |
| ← `session/update` N | same | Route every variant in the update ledger below, including events outside prompts. | 04–05, 12, 17 |
| → `session/cancel` N | same | Stop foreground work. Include a child only under its current child grant. Await version-specific outcome. | 04–05, 17 |
| ← `session/request_permission` | same | Attribute to session, one live decision, exact option IDs. | 13 |
| ← `elicitation/create` | same | Negotiated form or URL. Correlate by request or session. | 13 |
| ← `elicitation/complete` N | same | Resolve only matching live URL flow. Ignore stale and foreign IDs. | 13 |
| ← `fs/read_text_file` | — | fs.readTextFile. Absolute path, one-based starting line, optional line limit. | 14 |
| ← `fs/write_text_file` | — | fs.writeTextFile. Reviewed full create or replacement. Respect open buffers. | 14 |
| ← `terminal/create` | — | terminal group. Bind program, args, env, cwd, byte cap and session-owned handle. | 15 |
| ← `terminal/output` | — | Return retained tail, truncation and exit status when available. | 15 |
| ← `terminal/wait_for_exit` | — | Wait without blocking the read loop. Cancelling a wait leaves its process alone. | 15 |
| ← `terminal/kill` | — | Stop process while keeping final output and handle for inspection. | 15 |
| ← `terminal/release` | — | End running command, free resources and invalidate handle. | 15 |
| — | → `tool_call/cancel` | Current item cancel marker. Reconcile with subsequent tool state. | 15 |
| — | → `terminal/cancel` | Current terminal cancel marker. Observe termination separately. | 15 |
| ↔ `$/cancel_request` N | same | Match the exact pending request. Ignore unknown or completed IDs. Answer original once. | 02, 13 |

### Capability map

For v1 the agent baseline is new, prompt, cancel and updates. In v2 require `capabilities.session` for chat. Its baseline includes new, list, resume, close, prompt, cancel and updates. No session group means no chat even if authentication works.

| Feature | v1 | v2 Preview |
| --- | --- | --- |
| Agent prompt inputs | `promptCapabilities` flags for image, audio, embeddedContext | `session.prompt` object markers for the same optional inputs |
| Agent MCP | stdio implicit, `mcpCapabilities.http` and `.sse` | `session.mcp.stdio` and `.http` explicit, no legacy SSE |
| Agent session extras | `sessionCapabilities` for list, resume, close, title, delete, options, additionalDirectories and systemPrompt. Separate `loadSession` | `session` markers for title, delete, options, additionalDirectories and systemPrompt. List, resume and close in baseline |
| Agent system instructions | append with systemPrompt, override additionally needs `mode.override` | Same rule under `session.systemPrompt` |
| Client tools | Individual fs flags and terminal Boolean | No client filesystem or terminal execution callbacks |
| Client interaction | `auth.terminal` Boolean. Separate `elicitation.form` and `.url` markers | Terminal auth object marker, form and URL independently marked |
| Client updates | `session.compaction`, `session.notices`, `session.configOptions.boolean`, `plan` and `subagents` markers | Handled by baseline, omit these v1 markers |
| Individual live items | Child cancellation only when offered | Child, tool and terminal cancellation each require their own current capability |

## Update ledger

Apply updates in receive order. Names below are the union of both tagged `SessionUpdate` sets. Each row gets a streaming, replay, cancellation and malformed-input fixture as applicable. Keep references to the native definition for each field, including absent, null and empty cases.

| Update | Versions | Projection and edge cases |
| --- | --- | --- |
| `user_message_chunk`, `agent_message_chunk`, `agent_thought_chunk` | Both | Append ordered blocks. In v1 respect available IDs and boundaries, locally identify anonymous segments. In v2 require messageId. Never deduplicate by text. Keep any agent-supplied thought channel separate and private. |
| `user_message`, `agent_message`, `agent_thought` | v2 | Upsert by session, entity kind and ID. A whole content array replaces earlier chunks. A clear removes content. Preserve first-seen position. |
| `state_update` | v2 | Foreground state, optional outcome and current background items. A snapshot can arrive between requests. |
| `tool_call` | v1 | Register title, kind, status, locations, input and bounded content by toolCallId. |
| `tool_call_update` | Both | Patch the known v1 call. v2 creates on first use, can pause or cancel, and carries item capabilities. Display raw input/output only by deliberate inspection. |
| `tool_call_content_chunk` | v2 | Append to current contents. A later replacement supersedes the accumulated contents. |
| `terminal_update`, `terminal_output_chunk` | v2 | Ordered display-only terminal metadata, size, output snapshots, independently decoded byte chunks and exit. Retain partial characters across chunks. |
| `plan` | v1 | Legacy single-plan replacement. |
| `plan_update`, `plan_removed` | Both | v1 plan capability. Replace the entire indexed plan or remove just that ID. Preserve multiple plans, entry order, priority and status. |
| `available_commands_update` | Both | Replace the list. Empty clears. Never execute on receipt. |
| `current_mode_update` | v1 | Reconcile legacy mode with any equivalent typed option. |
| `config_option_update` | Both | Replace dynamic option set. Invalidate incompatible pending edits. |
| `session_info_update` | Both | Update title, timestamps and reported roots according to field presence. Metadata cannot authorize access. |
| `usage_update` | Both | Render context usage, capacity and optional cumulative cost with original units. Avoid summing snapshots. |
| `notice` | Both | Live-only information. No replay alerts, hidden commands or permanent history entries. |
| `compaction_update`, `compaction_summary_chunk` | Both | Track by compaction ID, replace or append the summary as specified, mark history boundaries and protect original local records. |
| `replay_complete` | v2 | End historical segment for that session. Separate replay completeness from successful attachment. |
| `subagent_update` | Both | Announce before routing child events. Update only the specified fields and parent relationship. |
| `session_message`, `session_message_chunk` | Both | Session-directed messages, participants and cross references. Merge mirrors by identified message, never inject into the composer. |

For v2 patchable fields, omission keeps the previous value, null clears where permitted and a value replaces. Patch `_meta` by top-level key on entities supporting that behavior. Distinguish whole-state and whole-list replacements. Preserve chunk annotations independently. Apply the actual v1 shape on v1 connections. Accept genuinely unknown values where the protocol is extensible. A malformed *known* variant remains invalid. Unknown safe values can render generically. Unknown work states, permission choices and tool statuses cannot imply completion or consent.

### Boundary fixtures for the two codecs

| Input | Required behavior |
| --- | --- |
| Minimal v1 `initialize` reply containing just protocolVersion | Keep baseline session support. Do not require capability groups from a richer peer. |
| v2 reply with info but no session marker | Explain that this connection cannot open a chat. Do not send session requests. |
| v1 `session/new` without servers versus v2 optional arrays | Send an explicit empty list on v1. On v2 allow omission and clear earlier selections on restore unless explicitly reselected. |
| Missing option vs malformed option | Keep unknown types inert. Reject malformed known types, duplicate IDs and impossible values. Respect v2 minimum array lengths, formats and nullability. |
| Two agent replies with the same numerical ID on old and new processes | Discard the old generation. A new writer cannot settle the old receipt. |
| Empty v2 prompt, malformed Base64, relative cwd, conflicting elicitation scope, out-of-range annotation or bad line index | Block invalid outbound objects before user disclosure. Reject malformed requests and isolate invalid notifications without replying to them. |
| Shut down with pending calls | Stop admission, close stdin, drain responses with a deadline and escalate only for an owned process. Outstanding calls fail on connection loss. Keep possible effects unresolved. |

## Turn, interruption and recovery

Read [v1 turns](https://agentclientprotocol.com/protocol/v1/prompt-turn), [v2 lifecycle](https://agentclientprotocol.com/protocol/v2/prompt-lifecycle), [v1 cancellation](https://agentclientprotocol.com/protocol/v1/cancellation) and [v2 cancellation](https://agentclientprotocol.com/protocol/v2/cancellation).

**v1** · Serialize normal prompts per session. Track optimistic input, then stream updates until the matching response. Map `end_turn`, `max_tokens`, `max_turn_requests`, `refusal` and `cancelled` separately. A prompt RPC error can follow effects. Do not call it unsent without evidence. On session cancellation answer pending permission requests for the cancelled turn with `cancelled` immediately. Retain late updates through the original response. A timeout or killed process can leave the outcome uncertain.

**v2** · Persist a submission key before writing a request. On success map the returned `messageId` to insertion, reconcile a user-message update arriving before or after it, and keep the canonical displayed contents. A rejection before insertion is different from an error after insertion. No attachment, media, command or tool is resent merely because output was late.

- Track foreground epochs separately from prompts. A transition into running or requires_action starts one. A transition to idle ends it. Repeated snapshots and state recovery never manufacture another outcome. Unknown suspends confidence. A missing, null or unknown stop reason on idle means foreground ended with outcome unspecified. Handle `error` plus its details and the five v1 outcome kinds. An acknowledgment can arrive after idle. Hold a terminal observation for reconciliation without resetting state.
- Default to one app-queued prompt at a time. Allow explicit in-flight steering where appropriate. Pending prompts may be held and inserted in order, several inputs may contribute to one foreground interval, and the agent may initiate activity alone. Do not assign each idle to an arbitrary message. Show unresolved associations. A delegated assignment should use a dedicated session.
- The `background` list is a snapshot. Empty means none, omitted or null means unreported. Distinguish scheduled, paused, active and completed items. One foreground terminal event does not establish background shutdown or task success. A follow-up initiated by the agent is its own activity. Do not manufacture a user prompt.
- A foreground cancel covers earlier held prompts. Expect `-32800` on uninserted ones. An inserted prompt still gets its message ID. Wait for cancelled idle when foreground work actually stops, accepting a normal finish that won the race. No fresh idle is owed if already idle. Keep unrelated background questions. Dismiss the exact permission or elicitation when the agent cancels that request. Answer once using `cancelled` or `cancel`. Keep processing subsequent updates.
- In both versions request cancellation is best effort. If honored, use the defined cancellation outcome or `-32800`. A normal response can win. Keep an expired-ID fence. Do not let a lost response, a reconnect or reuse of an idempotency key stand in for proof. Preserve the original payload and key for any justified retry. A key may no longer be remembered after reconnect.

### Session management

Use [v1 setup](https://agentclientprotocol.com/protocol/v1/session-setup) and [v2 setup](https://agentclientprotocol.com/protocol/v2/session-setup). Absolute execution-host cwd is the anchor. Include the full intended approved additional directories on restoration when supported. Never broaden roots based on a title, metadata or a replayed tool request.

1. Separate paged local history from remote listing. Respect [v1](https://agentclientprotocol.com/protocol/v1/session-list) and [v2](https://agentclientprotocol.com/protocol/v2/session-list) filters. Cursors are opaque, short lived and never persisted. An empty page can have a next cursor. In v2 an empty string is a cursor. Omitted or null ends paging. Stop loops safely, keep cwd unchanged across pages, refresh on invalid cursor, merge by scoped native ID and do not infer deletion from missing pages. A listed additionalDirectories array replaces the reported roots in full. Empty or absent means none reported. Child sessions come from announcements, never from ordinary session listing.
2. In v1 use load for replay where supported, resume for attachment without history. In v2 omit `replayFrom` only with complete retained state or deliberately no requested history. Otherwise request `{"type":"start"}`. Use one replay per session at a time. Stage replay separately, reset chunked fields before rebuilding, merge history without appending it twice and retire old child capabilities. No historical operation can execute again.
3. For v2 expect one marker per replayed session including announced children, even on empty replay. Track the latest live state after the marker and before successful resume. A marker plus a failed response proves replay only. Failure or loss without a marker is truncated. A successful response without a required marker still confirms replay per current guidance, record the violation and suppress ambiguous live effects. A failed resume of an already active session leaves it active. Reconcile current state and release held live updates by session.
4. Closing the viewer, closing the agent session, deleting agent data and clearing the app cache have separate actions. Resolve active effects and descendant work, show impact before close or delete and reconcile outstanding responses. Treat a missing native session as lost continuation. Keep local records and offer a reviewed fresh start.

## Login and account lifecycle

Follow [v1 authentication](https://agentclientprotocol.com/protocol/v1/authentication) and [v2 authentication](https://agentclientprotocol.com/protocol/v2/authentication). Read v1 descriptor `id`, including legacy agent methods with omitted type. Read typed v2 `methodId`. Send `methodId` to the correct agent-handled method. Disable unknown types with a reason. Handle status `authenticated`, `unauthenticated`, `not_required` and `unknown`. Account names, labels and emails are display data. No account list is proof of login or stable identity. Treat every auth status update as a full snapshot for the connection. It replaces previous account display data. Repeated snapshots do not prove the underlying credentials are unchanged. A configured credential can expire.

A terminal method uses the reviewed base program, its original vector plus appended arguments and merged method environment. Review the delta, especially any loader, startup, proxy or certificate changes. Respect the v1 map and v2 name/value array. Use a separate interactive process without a shell reparse, outside chat and diagnostic capture. Do not translate it into an auth RPC. After a clean zero exit reconnect, initialize and refresh state. Offer operator sign-in for hosts lacking a private interactive terminal. An unsupported terminal capability should be omitted.

On logout show which sessions can be affected. Do not assume they stop or survive. Invalidate account-bound grants, protect drafts and recheck before continuation. Handle switch during streaming, failed sign-in, cancelled browser and missing status. Keep authentication separate from package trust and tool approval.

## Agent-owned subagents

Implement [v1 child sessions](https://agentclientprotocol.com/protocol/v1/subagents) and [v2 child sessions](https://agentclientprotocol.com/protocol/v2/subagents). v1 advertises `subagents: {}` only when the whole client path works. v2 needs no marker. Agents may also perform private delegation with no child events.

- Index a child only after its parent announces it. Detect cycles, attempted reparenting, conflicting existing IDs, excess depth and missing parents. Keep unavailable references as inert placeholders. A later update patches labels, roots, state and item controls. Use the narrower local policy when a child reports different directories. Attribute observations and questions to the actual child.
- Show progress, unknown state and pending approvals per child. Retain sender, recipient and message links without guessing the sender or double counting mirrors. An ancestor's cost includes its children. Display child breakdowns separately. A provider can hide costs or history.
- No direct prompt, config, command, independent close, deletion, resume or assignment to an agent-owned child. Never assume a child inherited the parent model or configuration. Respond to its requests. Allow only current per-child cancellation and, on v2, separately offered tool or terminal cancellation. A parent foreground stop, child foreground stop and parent close have different scopes. Closing the root stops descendants. Mark effects unconfirmed until reconciled.
- On connection loss mark reported state stale. Reacquire through the root. In v1 load, historical child controls before the response give no rights. In v2 track child replay markers separately. Require successful restoration and fresh capability evidence. Do not convert a child's transcript or idle signal into a new assignment result. See [app-owned delegation](EXPERIENCE.md#delegation).

## Error and extension policy

Map [v1 errors](https://agentclientprotocol.com/protocol/v1/error) and [v2 errors](https://agentclientprotocol.com/protocol/v2/error) without relying on English strings. Keep wire code and safe metadata separate from localized [fixes](RECOVERY.md).

| Code | Interpretation and action |
| --- | --- |
| `-32700` / `-32600` | Parse failure or invalid request/order. Return the protocol error where applicable, never loop on responses. Bound repeated faults and isolate connection. |
| `-32601` | Unknown or unadvertised method. Answer requests only. Mark a peer's broken promise for this version and disable that path. |
| `-32602` | Invalid value, omitted requirement, stale option/handle, bad cursor or unsupported scope. Re-read before inviting correction. |
| `-32603` | Internal failure. Preserve request phase and inspect effects. |
| `-32800` | Request cancelled. Keep explicit method-level cancellation results distinct. |
| `-32000` | Authentication required. Offer supported sign-in. Preserve delivery uncertainty. |
| `-32002` | Resource missing. Check the original host, account and session, then offer recovery. |
| `-32022` | v2 negotiation mismatch. Read requested and supported versions. Offer only allowed dialects on new connections. |
| Other | Generic failure with sanitized details. Preserve unknown code, no implicit retry or API fallback. |

Follow [v1 extensions](https://agentclientprotocol.com/protocol/v1/extensibility) and [v2 extensions](https://agentclientprotocol.com/protocol/v2/extensibility). Ignore unknown object fields semantically. Preserve bounded, sanitized unknown payloads where replay or forwarding needs them and policy permits. Mark withheld data. Unknown notifications are safe to ignore. Do not grant authority based on metadata. Honor negotiated vendor methods under the underscore namespace and use owned, namespaced metadata. Expose expert mappings as reviewed data with typed inputs, owner, allowed outputs, expiry, version and effects. No downloaded scripts, arbitrary host method bridges, credential fields or privilege expansion.

### Keeping up with upstream

1. In ACP00 and ACP20 compare the [tagged files](INVENTORY.md), unstable overlays, SDK behavior and normative prose. Create a machine-readable row per direction, method, field path, variant, capability dependency, ordering rule and error. Record fixture, handler, UI, host, pass, exception and fallback. A changed description can change behavior without a shape change.
2. Keep preview protocol, experimental feature, agent package release channel and app build flags independent. For both experimental overlays track `session/fork`, `session/archive`, `session/unarchive`, `session/status`, cursor anchors, suggestions, token usage, `quota/status`, `quota/status_update`, `providers/list`, `providers/set`, `providers/disable`, `mcp/message` and proxy initialization/successor. Track preview-only draft rewind, rewound updates and skill commands or references separately. Each starts disabled until negotiated as defined, tested and authorized. A draft admin or proxy operation needs its own trust review.
3. Run a candidate against pinned v1, pinned v2, a synthetic higher version, two independent peers, missing/lying capabilities, stale saved sessions and hostile inputs. Distinguish compatible additions from new execution semantics. Never treat the next major as v2 by default. New code is necessary for unknown semantics.
4. Promote v2 from opt-in only after upstream stability and an explicit compatibility review. Preserve v1. Maintain old profile readers, a migration preview, a per-version off switch and a public change record. Re-run the review when an agent upgrades or an upstream security advisory affects a supported path.
