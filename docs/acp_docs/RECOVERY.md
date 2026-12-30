# Repair guide and failure tests

[Roadmap](ROADMAP.md) · [Test gates](ACCEPTANCE.md) · [Profile controls](PROFILES.md)

Each row is a product requirement and a reproducible negative test. Inject the condition, assert the displayed cause and safe next action, then confirm the original job, draft and grants after recovery. Add a row for every new failure before closing the issue. For unknown failures use R50. Keep agent-provided text separate from trusted recovery guidance.

## What the user sees

Show a short explanation beside the affected operation, an immediate safe action and **Details**. Keep the affected host, project and agent visible. Explain whether anything may already have happened. Keep the user's edit and return them to the field or step after repair. Avoid repeating dialogs during reconnect.

> **Your message may already have reached the agent.** The laptop disconnected after sending. The draft is saved. Check the original session before sending again.
>
> **Check session** · **Keep for later** · **Details**

> **The selected model changed.** Your saved reasoning level is unavailable with this model. No prompt has been sent.
>
> **Choose a level** · **Restore model**

**Check setup** runs only inert validation against the current snapshot. **Test connection** shows the exact process and may run code. **Try a prompt** requires its own disclosure. **Repair** shows the proposed change, owner, side effects, old revision and rollback first. Never label an action that can install, sign in, resend or delete as a passive check.

### Delivery classes

| Evidence | Permitted default |
| --- | --- |
| Known unsent, validation stopped before launch or write | Keep the original draft, edit and submit deliberately. |
| Read-only observation failed | Bounded backoff and retry while the same grant and generation remain valid. Stop on revocation or identity mismatch. |
| Explicit pre-insertion refusal | Explain rejection and offer a corrected request. Check whether other setup effects occurred. |
| Inserted, running or completed | Restore observation and show receipt. A repeat is a new user decision. |
| Unknown write, upload, cancellation, installation or deletion | Pause, inspect the original owner and reconcile before replay. Do not switch hosts or silently retry. |

## Discovery and installation

| ID | Condition | Repair and expected result |
| --- | --- | --- |
| R01 | Offline, DNS, captive portal, rate limit, proxy or certificate failure | Keep dated catalog and manual entry. Show failing host, trust or proxy settings and retry time. No certificate bypass. |
| R02 | Invalid index, new major, broken entry, duplicate ID or stale source | Quarantine the affected unit, show the previous snapshot and source diff. Preserve installed profiles and custom data. |
| R03 | Agent missing, renamed, withdrawn or impersonating a trusted name | Match source and ID. Show provenance, legacy ID and manual profile option. Never remap active chats by name. |
| R04 | No route for OS, CPU, libc, runtime or policy | Explain exact difference. Offer compatible host, matching build or approved manual path. Preserve the selection until changed. |
| R05 | Node, npx, Python, uvx, interpreter or underlying CLI missing | Identify the missing dependency on the actual host, supported version and operator instructions. Recheck there. No automatic global install. |
| R06 | Download interrupted or insufficient disk | Keep resumable verified partial data only. Recheck identity and free-space estimate. Clean owned staging on cancellation. |
| R07 | Missing checksum, mismatch, signature failure or changed publisher | Explain missing evidence separately from failed integrity. Stop managed activation. Reacquire from trusted source or retain last known version. No bypass for mismatch. |
| R08 | Unsafe archive, expansion limit, blocked executable or missing permissions | Reject unsafe contents and show policy or OS restriction. Offer an approved compatible package. No silent privilege elevation. |
| R09 | Package script, dependency drift or incompatible update | Show changed dependency, program and launch diff. Pin or revert the release. Preserve active sessions and previous manifest. |
| R10 | Another install in progress, locked binary, interrupted activation or partial uninstall | Reconcile the install journal, retain live leases, resume or revert pointer and preview orphan cleanup. Never delete external files. |

## Launch, protocol and accounts

| ID | Condition | Repair and expected result |
| --- | --- | --- |
| R11 | Executable moved, symlink changed, PATH differs or wrong runtime selected | Show resolved location and target. Rebind explicitly and invalidate old trust. Do not search and execute the first name match. |
| R12 | Invalid argument vector, too long, quote mismatch or Windows script launcher | Highlight the token, show literal argv and platform limits. Offer a reviewed native launcher or interpreter vector. |
| R13 | Unset variable, cycle, duplicate key, empty secret or import conflict | Show the field source and reference chain without values. Resolve, explicitly unset or bind a host secret. Preserve the draft. |
| R14 | Wrong cwd, stale mount, missing project, unsaved file or revoked URI | Re-select or reauthorize on the original host, preview root changes and recover unsaved work. No fallback to home. |
| R15 | Launch timeout, immediate exit, installer waiting for input or hung initialization | Show stage, elapsed time, sanitized exit and missing prerequisites. Offer wait, stop and reviewed separate setup. No silent second launch. |
| R16 | Invalid frames, stdout banner, unexpected protocol, malformed JSON or frame limit | Show frame category and bytes without contents. Point to supported stdio mode or update. Never parse arbitrary console lines as tool requests. |
| R17 | Unsupported version, downgrade or mandatory extension absent | Show requested, selected and available versions. Offer compatible profile, approved reconnect or upgrade. Preserve original binding. |
| R18 | Agent advertises a method then rejects it or returns incompatible fields | Mark exact feature and version degraded. Refresh capabilities once when justified. Retain unrelated functionality and offer a reproducible report. |
| R19 | No auth method, CLI signed out or auth required mid-turn | Offer only available methods or host-managed login. Distinguish pre-insertion rejection from later failure. No duplicate sends. |
| R20 | Terminal sign-in cancelled, failed or unsupported on headless | Show exit category. Let operator complete login privately and reconnect. Keep terminal output out of ordinary logs. |
| R21 | Browser unavailable, callback times out or remote link targets the wrong machine | Verify exact origin, use the correct external browser or vendor-supported device flow, then refresh status. Never copy session secrets through chat. |
| R22 | Vault locked, secret rotated, account switched or sign-out in another session | Freeze affected operations and invalidate old capabilities. Reauthenticate and verify scope before continuing. No silent borrowing from another profile. |

## Session and interaction

| ID | Condition | Repair and expected result |
| --- | --- | --- |
| R23 | Option disappeared, initial choice ignored or model changes available effort | Show requested and actual values. Refresh the complete set and reselect. Block when an essential constraint changed. |
| R24 | Slash-command collision, unknown input, unavailable override or incompatible media | Explain missing support. Offer an explicit target, approved alternative or removal. Keep original input. |
| R25 | Duplicate native ID, stale session generation or early update without known owner | Isolate that connection and request a scoped snapshot. Never attach by latest chat, matching prompt or display title. |
| R26 | No history listing, lost session, corrupt cursor or truncated replay | Offer local read-only history. Refresh listing from the beginning or request supported replay. Explicit fresh chat with reviewed handoff if lost. |
| R27 | Lost send response or UI killed during upload | Keep an unconfirmed receipt. Inspect agent history and host journal. Show possible duplicate risk and explicit resolution options. |
| R28 | v2 acknowledged but no visible output or missing terminal signal | Inspect state, background list and pending questions. Allow wait, limited extension, stop or reconnect. Never label success based on silence. |
| R29 | Cancel races with normal completion or process death | Show requested versus confirmed stop, preserve actual final reason and inspect surviving work. A missing reply cannot prove a command stopped. |
| R30 | Queue stalls, concurrent writers or conflicting edits across windows | Show the current owner, pending decision and next gate. Transfer ownership only after reconciliation. Retain one submission and one terminal event. |
| R31 | Permission changed after display, duplicate answer or decision after expiry | Reject stale tickets. Revalidate exact request and resource before issuing a new decision. No inherited consent. |
| R32 | Question schema unsupported, suspicious URL, lost completion or invalid request scope | Cancel or return the applicable protocol error. Show the failed field or blocked destination. Do not downgrade a secret flow to a form. |
| R33 | Context, request, usage or quota limit reached | Preserve partial output and usage. Offer smaller explicit context, approved compaction, wait or reviewed handoff. No automatic paid fallback. |
| R34 | Stream floods the viewer, invalid resource, giant diff or output truncation | Rate-limit display, fetch bounded details on demand, mark unavailable ranges and resnapshot on gaps. Keep stop and decisions responsive. |

## Tools, devices and long-running work

| ID | Condition | Repair and expected result |
| --- | --- | --- |
| R35 | File outside approved roots, sensitive path, changed buffer or symlink race | Stop the operation and show the actual target. Request an explicit root decision or a fresh diff, preserving the old checkpoint. |
| R36 | Disk full or process crash during write | Inspect before/after revisions and journal. Preserve both versions for conflict review. Retry only a known unapplied change. |
| R37 | Terminal unsupported, blocked command, missing shell, high output or orphan process | Show actual host and command, retained tail, handle and last observed state. Offer authorized kill, release or host inspection. Never rerun to reconstruct output. |
| R38 | MCP transport mismatch, unreachable server, duplicate name or wrong account | Show which server and which stage failed. Rebind, review or remove the declaration. Do not silently omit a required tool. |
| R39 | Paired peer offline, old bridge, changed key or revoked grant | Keep the original ID and explain reconnect, upgrade or reauthorize separately. No automatic re-pairing or local execution. |
| R40 | Host sleeps, phone backgrounded, buffer overrun or bridge generation changes | Attach with cursor, fetch a bounded snapshot on gap, refresh decisions and restore observation. No repeated notification for historic events. |
| R41 | Two reviewers respond, terminal login requires a viewer or reverse callback is unavailable | Accept one still-live authenticated answer. Reject the rest, or hold until expiry. Give headless operators a scoped inspection route. |
| R42 | Agent-created child is opaque, disappears or never reports a result | Keep the last observation labeled stale. Reconnect through the parent. Never invent child control, results, cost or completion. |
| R43 | Delegation loops, excessive fan-out, budget exhausted or conflicting writers | Reject admission with exact constraint. Offer fewer assignments, read-only scope, serialized writing or a reviewed isolated workspace. |
| R44 | Parent ended, five reports arrive together or parent is also continuing itself | Persist receipts and group eligible reports once. Respect notify-only and budget settings. No duplicate turn, approval or model charge. |
| R45 | Provider refuses work, blocks a tool, reports ambiguous billing or loses authorization | Preserve the outcome and estimate separately. Show account-specific guidance and limits on observability. A different account requires explicit review. |
| R46 | App storage quota, damaged journal, incompatible schema or backup restore | Pause effects, preserve files, offer read-only export and restore a compatible backup separately. Never downgrade a live store in place. |
| R47 | New release breaks a supported feature or profile format | Disable the precise release or feature. Restore compatible profile and package versions, preserving newer data for recovery. |
| R48 | Suspicious agent content, injected instructions, malicious URI or leaked credential concern | Render inert text, stop transfers, revoke grants and provide redacted inspection. Direct the owner to rotate affected credentials at the issuer if needed. |
| R49 | Disabled agent still appears in a shortcut, widget, restored pane or Jarvis tool | Recompute target availability at invocation. Explain the stale link and return to the owner selection without dispatching. |
| R50 | Unclassified failure | Preserve the last confirmed phase, submission, narrow redacted cause and available recovery actions. Stop unsafe retries. Offer private inspection and optional export. Add a specific regression when understood. |

## Diagnostics and escalation

Use a per-profile timeline of stage, monotonic duration, host class, app and bridge versions, dialect and package version, supported/declined capability names, counts, last applied event, receipt class and sanitized error code. Distinguish component failure from dependency failure and host denial. Let users compare with the last successful setup and jump to a highlighted setting or missing prerequisite. Keep user-visible explanations localized and detailed diagnostic codes stable.

| View | Allowed by default | Kept out |
| --- | --- | --- |
| Quick health | Known state, redacted version information, outstanding actions, last contact and setup gaps | New network requests, launches, account probes and secret values |
| Advanced inspector | Direction, method, ephemeral local label, duration, byte counts, safe structured error, truncation and retry eligibility | Raw payloads, auth URLs, private thoughts, headers, paths, tokens and commands with arguments |
| Export | User-selected redacted fields with a final local preview, manifest of omissions, release versions and synthetic reproduction when available | Private prompts and replies, raw tool contents, environment, device IDs, real directory names, account data, stored permissions and ticket contents |

Keep trace collection off by default. A locally requested diagnostic window has an expiry, byte cap, delete action and independent access controls. Redact before writing. Never record a raw auth exchange. Avoid including any raw peer payload whose sensitivity cannot be established. Clear old traces on revocation as policy permits. No automatic uploads, public links or issue posting.

If a support case remains unresolved, let the user copy a safe summary containing the failing phase, platform, relevant version pair, expected result, observed result and reproduction with dummy inputs. A repair offered to a real user must have the same authorization, review and rollback rules as the normal action.
