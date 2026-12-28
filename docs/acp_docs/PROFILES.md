# Browse, install and configure agents

[Roadmap ACP06–11](ROADMAP.md#acp06) · [Catalog baseline](INVENTORY.md) · [Account handling](PROTOCOL.md) · [Repair guide](RECOVERY.md)

## Two routes to the same profile

**Guided** · Add agent → Browse → choose an agent → choose where it runs → use an existing installation or review setup → review account and access → connect → start chat. Preselect a compatible installed route when unambiguous. Keep its identity visible. One review can show related choices together, with separate decisions for installation, launch and workspace disclosure. Someone using defaults should never need JSON, a terminal command or an AntiGem provider profile.

**Advanced** · Add agent → Custom → choose existing executable, adapter, package, local manifest or trusted catalog → edit the same structured fields → inspect effective launch → test independently → save as a named profile. Save incomplete configurations as inactive drafts. A failed test never replaces a working profile. Deep links and imported files open a review only.

### Browse without launching

1. Read the [public registry](https://github.com/agentclientprotocol/registry) or a saved snapshot. The public feed is a curated subset. Include separate, clearly sourced manual-directory links and allow unlisted agents. Never scrape an instruction page into a runnable command. Support importing a local index and opt-in private HTTPS catalogs with independent trust and credentials.
2. Show **All**, **Ready here**, **Installed**, **Needs setup**, **Other hosts**, **Saved** and **Updates**. Include a **Directory** view for known unregistered agents using reviewed metadata and a manual setup link. Label the origin and date, retain missing runtime information as unknown and let users add a local entry without publishing it. Search locally by display name, original ID, alias, author, package and adapter. Filter source, target OS/CPU/libc, runtime, license, channel, advertised features and tested status. Include unknown values as a filter. Default All retains incompatible entries. Show why they cannot run and an available alternative. Sort predictably by relevance with exact ID first. Keep favorites, recent selections and comparison private.
3. A detail page shows source and freshness, repository, publisher assertion, terms, version, native or adapter route, underlying CLI requirement, supported targets, integrity evidence, requested arguments, environment keys, sign-in evidence, billing uncertainty, prior local results and current blockers. Mark each fact **catalog**, **detected on host**, **advertised**, **observed** or **unknown**. A missing claim is not a negative result.
4. Compare profiles side by side by target, project, account label, available runtime, protocol, feature evidence and update impact. Distinguish native Codex from Codex ACP and native AGY from Antigravity ACP. Never hijack an installed native session. Group aliases for discovery only. Do not merge IDs, grants, credentials or histories.
5. Cache by source, digest and index version. Use conditional refresh where supported, manual refresh, optional scheduled freshness checks under app policy, backoff, offline age and an atomic last-good pointer. No startup downloads or catalog login probes. Never send installed profiles or search queries to an index. A remote source cannot override a local entry with the same ID.
6. Validate size, nesting, schema, encoding, duplicate keys, URLs, versions and required metadata. Quarantine individual invalid entries. Reject an ambiguous index, unexpected major, inconsistent signature policy, rollback attempt or excessive response as a whole. Retain the prior snapshot, date and recovery action. Preserve unknown future distribution types as inert information. Treat removed, retired, renamed and flagged releases separately. Disappearance from a feed never uninstalls anything.
7. Render untrusted metadata as plain text. Sanitize or rasterize supported icons without scripts, external resources, credentials or tracking. Bound decoding, cache and dimensions. Fall back to a local symbol. Isolate private catalog access from public redirects. Block unexpected local destinations and cross-origin credential forwarding. A registry claim cannot grant execution.
8. Show the exact source and package channel. Support preview packages only from a source that actually publishes them, with independent opt-in and separate cache. Follow the [format](https://github.com/agentclientprotocol/registry/blob/main/FORMAT.md) rather than mixing unrelated client-specific indexes. Never derive ACP protocol version from registry version, package channel or an ID suffix.

## Installation lifecycle

| Route | Required behavior |
| --- | --- |
| Already installed | Pick or locate on the execution host. Show resolved executable, interpreter, ownership, origin, fingerprint, runtime version and arguments. Resolve PATH once and revalidate at dispatch. Distinguish locating from executing a version command. Do not adopt ownership automatically. |
| Binary | Select exact OS, architecture and libc. Support raw executables, ZIP, tar.gz/tgz and tar.bz2/tbz2. Review origin, expected digest, size, destination, command relative to the extracted root, args and env. No installer scripts inferred from file names. |
| npx | Inspect Node and package manager on that host. Preserve scoped names, explicit versions and separate agent arguments. Show the resolved package, entry point, source and dependency/script risk. Prefer a staged pinned local install with a lock and offline reuse. Do not run a mutable latest selector at every launch. |
| uvx | Detect uv and compatible Python or explain their absence. Resolve the package spec, executable and optional extras separately. Pin the resolved environment. Account for first-run interpreter/package downloads and build hooks. Keep per-profile caches isolated. |
| Custom adapter | Specify the translator and underlying CLI separately. Track both versions, login ownership, compatible options and workspace. A successful adapter launch cannot certify the underlying tool. |
| Unsupported route | Explain the mismatch. Offer a supported host, approved local binary, external installation instructions, manual path or inactive save. Never guess an equivalent architecture, shell or alternative provider. |

**Before download** show the exact target and runtime, source, publisher evidence, terms, package version, changes, integrity data, local space and whether setup executes code or contacts a service. Keep trust of index, artifact, package manager, dependencies and first launch distinct. Use normal certificate verification and owner-bound proxy settings. Follow platform distribution and installation restrictions. On a host where managed acquisition is unavailable, allow linking to an operator-installed program.

**While installing** use staging outside all working trees with restrictive permissions, bounded redirects and download sizes, cancellation, safe resumption only against unchanged artifact identity, integrity and signature checks where available. A hash from the same index checks consistency only. Never activate a digest mismatch. If no digest is published, show that gap and require independently verified integrity for managed activation or offer an explicit unmanaged path. Preserve actual missing cases in [the inventory](INVENTORY.md).

Check archive type by bytes, expansion ratio, total extracted bytes, file count, symlinks, links, special files, traversal, drive prefixes, case collisions, Unicode normalization and executable target confinement. Reject ambiguous trees. Stage package managers without workspace config, shell interpolation, inherited secrets or silent network scripts. Where scripts are unavoidable explain and obtain separate trust or stop. Preserve a manifest of owned files. Respect OS security controls.

**Activation** takes a per-target/version lock, validates final identity, journals the transition, runs only a reviewed handshake and switches the active pointer atomically. A failed handshake stays staged. Keep the last working revision. Preserve in-use binaries until sessions release them. Separate check, download, activate, restart and permission review. An update to args, dependencies, origin, scope or account requires a new review. Never migrate a running session on update. Pending staged operations survive restart as inspectable, cancellable work.

**Uninstall** previews active sessions, dependent profiles, files owned by the installer, caches, account records and remaining histories. Offer disable, remove one profile, remove an unused owned version or clear selected private data as separate actions. Preserve user installations, project files, native agent credentials and external histories by default. A rollback may require a matching store backup. Explain irreversible vendor-side operations before submission.

<a id="editor"></a>

## Profile editor and effective settings

Guided controls and raw JSON share one versioned model and one validator. Every field has an owner, origin, scope, default, reset and activation boundary. Let users search names and values locally, see inherited and overridden values, compare saved, draft and effective settings, pin a preset and undo unsaved changes. Show **applies now**, **next prompt**, **new session**, **restart required** or **host-only**. Preserve unknown fields on save, never execute them. App preferences must not imply that a peer accepted a value.

| Group | Advanced controls |
| --- | --- |
| Identity | Stable ID, label, icon, source ID, distribution, version, channel, underlying adapter, notes, enable, favorite, default for this project, duplicate and export |
| Execution | Installation, runtime, OS and architecture, executable picker, interpreter, argument list, explicit working directory, config file path, isolated home/cache/temp where supported, process reuse and startup environment |
| Protocol | Allowed dialects, preferred dialect, compatibility overrides by release, extension mappings, diagnostics level and raw payload retention policy |
| Environment | Start clean or inherit selected names, set, override, unset, empty string, literal, secret reference, typed variable, multi-line text, path list editor, local dotenv import, validation and effective diff |
| Project and context | Approved cwd, additional roots, unsaved-buffer behavior, file disclosure, attachment budgets, workspace presets, instructions, memory sources, role and system-prompt modes |
| Sign-in | Account scope and alias, supported login method, credential storage destination, per-host secret mapping, terminal login access, sign out and clear references |
| Session | Actual options, legacy mode, model, effort, speed, arbitrary advertised selectors and booleans, commands, initial values, required choices and fallback behavior |
| Tools and grants | MCP allowlist by identity and transport, v1 file reads/writes, terminal, command policy, questions, persistent choice policy, network disclosures, child visibility and delegation eligibility |
| Reliability | Separate startup, initialize, sign-in, callback, first output, inactivity, total work, reconnect, cancellation grace and idle unload policies. Distinguish warning, wait, extend once, detach and stop. Show host bounds and effective values. |
| Resources and privacy | Process slots, output tails, context and media limits, replay bytes, storage quota, purge, log retention, cost display, metered-network policy and notification previews. Show which limits AntiGem can actually enforce. |
| Network | Selected proxy and CA configuration, inherited names, offline mode, package mirror, custom agent endpoint when supported, certificate failure guidance. No silent global OS changes or automatic TLS bypass. |
| Maintenance | Pin version, check channel, apply update, last-known-good pointer, repair, export diagnostics, remove profile and uninstall owned files |

### Resolution rules

1. Freeze a typed snapshot of verified host, environment, account, workspace and profile. Compile defaults → selected registry release → reviewed reusable template → profile → workspace → session preset → one-run override. List every contributing layer. Narrower policy always wins for access and hard limits. A project file may suggest changes, never grant itself trust.
2. Resolve paths and variable references at the execution host. Offer a searchable token picker with examples for workspace directory/name, approved additional root, runtime home, agent data directory, host OS/CPU, path separator, explicit environment name, reusable variable, account alias and one-time prompt. No ambient host lookup without selection. Local file references must have an explicit transfer policy for a remote run.
3. Proposed literal tokens use `${workspace.path}`, `${runtime.home}`, `${var.name}`, `${env.NAME}` and `${input.label}`. Provide a literal mode and escape `$$` as a literal dollar in template mode. Parse references before expanding, detect cycles with the exact field chain, enforce depth/byte ceilings and never reinterpret a resulting value as another program or template. Values can be required, optional with a displayable fallback, or prompted on every use. Optional missing values must not accidentally remove an argument.
4. Scalars replace, keyed maps merge by normalized key, arrays replace unless the user explicitly chooses prepend, append or edit by index. Ordered flags and repeated values survive. Preserve spaces, quotes, Unicode and empty arguments. An environment entry can inherit, set empty, replace or remove. Reject NUL, invalid names, duplicate keys within a layer, Windows case collisions and unsupported command lengths. Choose path-list separators on the target. Preserve valid equals signs in values.
5. Present a structured argument editor with Add, Duplicate, Move, Disable, Delete and paste preview. Allow an explicit empty value, positional tokens, repeated switches and `--`. Show token boundaries and a platform-specific read-only illustration. No implicit shell, globbing, command substitution or string concatenation into a command. Prefer an actual interpreter and script vector to shell wrappers. Decline unsafe terminal auth through re-parsing launchers.
6. Import dotenv as **data**. Explain quoting and line numbers, recognize comments and quoted literal text, flag duplicate definitions and ambiguous expansion, and preview conflicts. No sourcing, command execution or live file watching by default. Flag probable credentials for migration to host storage before save. Never put secrets in command arguments, profile JSON, previews, history, URLs, public logs, crash reports or exported presets. Avoid copying values into shared UI state.
7. Resolve a vault alias in the authorized host at launch. Mask the value and expose only origin and availability. Use secret values only in explicitly allowed credential sinks, preserve sensitivity through derived fields and block secret interpolation into unsafe outputs. Explain when a process and its descendants can see an environment secret. Separate agent login, package manager, catalog and MCP credentials.
8. Present a final diff of executable, dependency identity, argv, environment key changes, cwd, roots, policy, account, optional requests and servers. Bind review to the exact public settings plus secret revisions. Revalidate before launch. Detect another window editing the same profile. Offer a three-way diff, save as copy or reload. Never retarget running work.

### Worked example

Proposed **inactive app profile fragment**, using fictional identifiers and a synthetic executable. This describes the editor data model, not an ACP packet or a working command.

```json
{
  "formatVersion": 1,
  "label": "Reviewer",
  "enabled": false,
  "protocol": { "preferred": 2, "allowed": [2, 1] },
  "program": "${runtime.home}/tools/example-agent",
  "cwd": "${workspace.path}",
  "variables": { "style": "normal" },
  "args": ["acp", "--style", "${var.style}", "--label", "Review A", "--tag", "ui", "--tag", "api"],
  "environment": {
    "inherit": ["LANG"],
    "set": { "PROJECT_ROOT": "${workspace.path}", "OPTIONAL_NOTE": "" },
    "secretRefs": { "EXAMPLE_TOKEN": "review-account" },
    "unset": ["EXAMPLE_DEBUG"]
  },
  "mcpServers": [],
  "options": [{ "configId": "example-effort", "choice": "high", "required": true }]
}
```

For a workspace path containing spaces, preserve it as a single cwd and one environment value. With project style `strict`, the third argument is `strict`. The two tags survive in order, `Review A` is one argument, the optional note exists but is empty and debug is absent. A one-time style choice overrides only this launch. A missing vault alias opens **Bind secret on this host**. If the agent drops the required option after a model change, hold the first prompt until the user resolves it.

### Imports, templates and custom configuration

- Allow schema-versioned JSON files, pasted profile objects and supported third-party launch maps with an explicit source format. Offer one template per runtime and a mapping preview for executable, args, env and cwd. Refuse ambiguous shell strings. Keep an unrecognized format editable as inert text. Parse with duplicate-key detection, line/column errors and size limits.
- Export a portable template separately from a private backup. Strip actual credentials, machine IDs, grants, ticket IDs, account data, transcripts, local directories and selected file content. Replace dependencies with named slots. Review remaining literal fields for private content. Import disabled, allocate a new ID, remap paths and secrets, compare conflicts and re-run preflight.
- Provide a safe editor for an explicitly selected agent-owned config file. Show location and owner, compare disk revision, validate known formats, preserve unrelated fields and comments, present a diff, back up and write atomically only when authorized. For unsupported syntax open the original in a suitable editor. Avoid claiming support for undocumented settings. Re-check after external change.
- Allow future, data-only parameter recipes for custom flags and variables with label, type, help, range, choices, required conditions, grouping and exact argument slots. Preview generated tokens. Scope recipes by publisher, profile and supported release. No remote code or automatic access to secrets. Generic numeric, string, list and path controls for recipes must not appear as invented standard ACP wire options.

## Live controls without per-agent patches

Use [v1 options](https://agentclientprotocol.com/protocol/v1/session-config-options), [v2 options](https://agentclientprotocol.com/protocol/v2/session-config-options) and the agent's actual session response. These controls are independent of executable flags or API provider parameters.

| Source | Binding and behavior |
| --- | --- |
| Before a session | Only query `session/options` when available and after launch review. Inspect in the intended cwd, roots and session scope. The peer can start helpers. The query cannot create or resume an agent chat. Mark suggestions provisional. |
| During setup | If options support exists, send unique initial entries in advertised order. Recompute dependencies after changes. Compare returned values to requests. An agent can ignore a well-formed but unavailable value. Do not quietly use a different model, mode or permission level. Hold required mismatches for a decision. |
| v1 | Read `id` and group `group`. Write `configId` with selected value ID or explicit `type: "boolean"` and Boolean value when client support was advertised. Use config options in preference to legacy modes when both exist. Keep a v1-only mode fallback. |
| v2 | Read `configId` and `groupId`. Write an explicit `type` of `id` or `boolean`. Use `configOptions` for modes. Treat the successful setup response as the complete options and commands snapshot, even if events arrived earlier. Missing lists mean none. |
| In chat | Preserve peer order and IDs. Offer search for many choices, group labels, descriptions and keyboard navigation. Recognize mode, model, model_config, speed and thought_level as placement hints. Put uncategorized options in More settings. A new category with a known type works immediately. |
| After a change | Serialize conflicting writes. Show pending, re-read the entire returned list, honor subsequent updates, discard stale generation results and explain removed selections. Reset from authoritative state after rejection. Offer **this session** and **save as profile default** separately. |
| New types | Preserve opaque fields safely. Show non-editable unknown controls with a compatibility reason. Never guess that a numeric-looking string is a number, or submit UI labels instead of IDs. A reviewed extension may support its actual semantics. |

**Commands** · Keep app and peer namespaces visually distinct. Offer dynamic completion, description, input hint, argument editor and send preview. Use [v1 commands](https://agentclientprotocol.com/protocol/v1/slash-commands) and [v2 commands](https://agentclientprotocol.com/protocol/v2/slash-commands). Send an agent command as ordinary prompt content starting in the first text block. Respect whitespace boundaries, attachments and exact spelling. Never run it on selection alone. Preserve leading command text when adding context. Offer literal text and explicit destination on collisions with local commands. Empty command updates clear the menu. Unknown v2 command types stay out of completion. Unknown input types get a plain input fallback for a known command. A command can finish without model use.

**System instructions** · Choose agent default, supported append or separately supported override. Show the exact approved nonempty text blocks, revisions and order. Explain workspace instructions and permission policy remain independent. Never promote untrusted project content into system context automatically. Re-send the reviewed selection on restore when appropriate. On refusal offer editing, a clearly labeled ordinary user message or cancellation. Never silently degrade a required override.

**Connection report** · Preflight without executing checks configuration completeness, known host facts, unresolved slots, review changes and policy. A separately approved Test connection can execute the process, negotiate the dialect, inspect advertised capabilities and query permitted status. Report each result and time separately. Optional active probes for login, session creation, tools and a real prompt declare their external and billing effects before running. Keep temporary history identifiable and offer cleanup only when supported. Show **not tested** if no active probe ran. A connection success never implies that all commands, accounts or tools work.
