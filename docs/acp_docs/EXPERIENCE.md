# Everyday ACP in AntiGem

[Overview](README.md) · [Setup and variables](PROFILES.md) · [Protocol](PROTOCOL.md) · [Repairs](RECOVERY.md)

The test for each screen is whether a user can tell **who is acting, where, with what access, and what happens next**. Primary actions belong beside the problem they solve. Keep normal chats familiar. Expert detail opens on demand.

## Five reference journeys

| Starting point | Intended interaction | What must survive failure |
| --- | --- | --- |
| New user on a phone with an agent installed on a laptop | Choose Add agent from the picker. Browse using cached metadata. Choose the laptop and project, review the detected path and account, connect, choose the default model and start a chat. | No local toolchain install. If the laptop is offline, save setup, keep the draft and offer reconnect. Never reroute to the phone. |
| User with a private ACP adapter | Choose Custom, select program, add arguments and an environment secret, inspect effective values, test and save. Add a second profile with an isolated account. | An invalid argument highlights the exact token. Fix it in place. No working profile is overwritten or secret copied. |
| Existing AGY user comparing ACP | Search Antigravity. Choose the native service or a separate ACP profile with a capabilities comparison. Open the same project. | No conversion of saved AGY conversations. An expired login affects only its binding. |
| User away during a long edit | Leave the screen. An approval appears once. Reopen the exact file preview and authorize one operation. Reconnect to the ongoing response. | After revocation, expiry or a changed file the old prompt is inert. Retain the task and show whether the effect is known. |
| User asking for another agent's expertise | Choose a reviewer for one assignment or deliberately switch the primary. See the destination and disclosure, keep working, then inspect the report. | No hidden second model call for manual routing. Lost native continuation offers a reviewed new session. A partial result stays labeled. |

## Entry points and ownership

Proposed navigation is **Settings → Agents → ACP** and **Agent picker → Add agent**. Both reach the same setup state. Existing [picker](../../app/src/main/java/ai/antigem/ui/components/AgentPicker.kt), [compact picker](../../app/src/main/java/ai/antigem/ui/components/CompactAgentPicker.kt), [chat](../../app/src/main/java/ai/antigem/ui/chat/ChatViewModel.kt) and [desktop pane](../../desktop/desktopApp/src/main/kotlin/ai/antigem/desktop/shell/DesktopSettingsPane.kt) need one source of availability. Do not ship a parallel chat surface.

| Destination or action | Clients | Owner | Prerequisites |
| --- | --- | --- | --- |
| ACP directory, search, sort, favorites | Android and desktop | LOCAL | Cached entries work offline. Network refresh optional. |
| Catalog sources, import and export | Both | LOCAL, private source secret bound to owner | Authorized file or network access. Revalidate all imports. |
| Profile list, picker visibility, defaults | Both | PROFILE | Selected connection profile and stable agent ID. |
| Executable, packages, runtime and active revision | Both | HOST | Selected host service, compatible environment, separate inspect or change grant. |
| Termux and chroot setup | Android for local setup | HOST | Matching installed environment. Other viewers can inspect only authorized host facts. |
| Account, login, proxy and secret references | Both | ACCOUNT within HOST and PROFILE | Current identity, vault, required login method or operator path. |
| Project overrides, additional roots, context and access | Both | WORKSPACE within PROFILE and ACCOUNT | Workspace owner and granted operations. |
| Model, commands, MCP selection, permissions and child controls | Both | Active binding or named preset | Live session capabilities and exact grants. Explain if restart is required. |
| Notification style, display density, thought visibility, shortcuts | Both where available | LOCAL | OS availability, local privacy and accessibility. |
| History, storage, diagnostics and removal | Both | LOCAL cache or HOST data, explicitly chosen | Exact owner, retention policy and confirmation for destructive actions. |
| Headless setup | Authorized client or operator | HOST | No server UI. Device actions need a named companion and explicit capability. |

Apply [Settings ownership](../multiplatform_guide/SETTINGS.md), [design](../eta_ui_guide/08-settings/design.md) and [8.alpha](../eta_ui_guide/08-settings/alpha.md). Use grouped card surfaces, plain 24 dp outlines, title-only navigation and mirrored chevrons. Place details, detected state and controls on arrival. Separate display device from owner. Preserve target across Back, multi-window, reconnect and rotation. Never open a connection just to render Settings.

- Apply one availability check to all routes, parent sections, search, recent visits, shortcuts, restore, widgets, deep links, Jarvis and MCP. Hide impossible platform-only actions. Explain temporary conditions next to the disabled action. Keep unavailable existing chats accessible read-only.
- During implementation tag static settings using [app instructions](../../AGENTS.md) and [search API](../../app/src/main/java/ai/antigem/ui/settings/search/SettingsSearchApi.kt). Add page IDs, stable rules, localized labels, synonyms and help. Do not index dynamic user rows, credentials or remote names in the generated guide. Update [guide source](../../app/src/main/guide/app.md) with real paths and recovery steps when shipping the UI. Check generated Android and desktop output without hand edits.
- Use logical focus order, TalkBack and desktop screen-reader semantics, keyboard navigation, RTL, large text, reduced motion, high contrast, minimum touch targets and descriptive states. Announce progress by stage, never by token. Preserve selection and scroll during updates. Protect notification previews and app switcher thumbnails in private contexts.

## A normal chat

1. **Choose** · The picker shows saved agents first, with ACP route, account alias, host and project. Offer search, favorites, profile switch, connection report and explicit Add agent. Show the reason for an unavailable saved selection. Changing the default affects new chats only.
2. **Compose** · Preserve drafts, paste, selection, multi-line input, queue, stop, resend review and history navigation. Clearly separate local commands from [agent commands and options](PROFILES.md). Place frequent model, mode and effort controls in the existing header or overflow. Flag a changed effective model before the first message. A mention resolves to an exact role or agent, with disambiguation. Ignore mentions in pasted code and agent replies as control signals.
3. **Review context** · Show system, project instructions, explicit memory, files, selected text, prompt and MCP destinations in order. Apply prompt expansion once. Honor app opt-outs and protected projects. Preview uploads and costs if known. No background summary request for a manual switch. Keep titles, system overrides and one-time user instructions separate.
4. **Send content** · Support text and resource links, plus advertised image, audio and embedded text or blob resources. Preserve MIME, URI, sizes, order, annotations and safe metadata. Verify actual encoding, length and target readability. For unsupported input offer remove, reviewed conversion, selected text or a different compatible agent. No silently missing attachment. A phone path is unusable on a laptop until a separate approved transfer or accessible reference exists.
5. **Follow activity** · Show queued, sent awaiting confirmation, working, user action needed, background activity, stopped, incomplete, failed or uncertain. Keep original prompt visible during retries. Show live plans, active steps, tool cards, previews, usage and elapsed time. Use tool IDs, not changing labels. Let users stop one supported item, the foreground work or an owned task separately.
6. **Read and inspect** · Window long transcripts. Preserve selection, anchors, code blocks, line references, bounded logs, tool input and output, collapsed diffs, command exit status, plan changes, citations, copy and error details. Explain when a preview is truncated and whether more is retained. Distinguish observed file changes from peer claims. A displayed diff never applies a patch.
7. **Return** · Recover the correct owner, terminal state and outstanding decisions. Show what the peer could restore, what the app retained and any missing range. Separate archive/hide, export, delete local, delete upstream and close active work. Exports default to user-visible text with review and redaction. Preserve existing search, pinning, checkpoints, private chat restrictions and per-project opt-outs.

### Safe display

Use the [content rules](https://agentclientprotocol.com/protocol/v2/content) and [security guidance](https://agentclientprotocol.com/protocol/v2/security). Treat every peer string, filename, command, diff, link, title and rich card as untrusted. Respect fields that are plain text. Sanitize Markdown, prevent automatic links or active content from launching, reveal invisible characters in consequential text, display real URL targets and require consent for external actions. Keep existing Mini Apps or other executable content behind their own explicit action and trust boundary.

Prefer inline image data. No automatic fetching of remote resource links, previews or apparent local paths. Agent-supplied icons, if fetched, allow only approved HTTPS or data sources, PNG and JPEG support, no credentials or changed origin or scheme across redirects. Bound bytes, dimensions, recursion, thumbnail memory and decoding time. Show placeholders for unknown formats. No clipboard or escape-sequence side effects. Handle patch-less binary files, directory changes, symlinks and renames. Use v1 old/new text or v2 patch text and structured changes as supplied.

## Approvals and questions

Use [v1 tool calls](https://agentclientprotocol.com/protocol/v1/tool-calls), [v2 tool calls](https://agentclientprotocol.com/protocol/v2/tool-calls), [v1 forms](https://agentclientprotocol.com/protocol/v1/elicitation) and [v2 elicitation](https://agentclientprotocol.com/protocol/v2/elicitation).

- Put the pending item in the chat and a shared inbox keyed by session and exact RPC. Show trusted profile, host, workspace, affected account, parent and child, requested action, exact arguments or diff, destination, persistent impact, expiry and requester-supplied explanation. A notification opens the authenticated original. No granting via notification text, replay, model instructions or a second device racing the first.
- v1 uses the supplied tool-call details. v2 renders title, description and optional subject. Treat tool subjects as updates and show a command's actual vector, absolute cwd and associated items. Absent or unknown subjects receive a generic prompt with uncertainty visible. When policy needs details and cannot verify them, decline.
- Return only an offered option ID. Distinguish allow once, reject once, allow always and reject always. Explain which system remembers a permanent choice and how to change it if known. Never widen a grant silently or preselect approval. Offer cancel even when no explicit rejection exists. Withdraw a stale card, record the winner, reject late replies and follow [dialect-specific cancellation](PROTOCOL.md).
- For elicitation check explicit mode and exactly one scope. Match a pending outbound request ID and its type for non-session flows, or a live session with optional tool reference. Do not confuse a sign-in question with a current chat. Require the user to review and edit before submitting. Handle accept, decline and cancel distinctly.
- Support flat form objects with labeled, optional and required strings, lengths, formats, integer/number bounds, Boolean, named or plain single- and multi-select values, arrays, item limits, defaults, errors and keyboard navigation. Validate safely with bounded work, including v1 patterns only where supported. v2 removes string pattern. Do not stringify numbers or turn absent optional values into false. Reject an unrenderable required schema with an appropriate protocol error. Never request credentials in a form.
- For URL interaction show the complete URL, highlight actual host, warn on suspicious destinations and open in a secure external context only after consent. No prefetch, tracking or scraping. Opening a URL does not prove completion. Handle browser cancellation, return to app, late completion, missing notification and multiple flows by exact scoped ID. No transferring tokens through chat.

<a id="delegation"></a>

## Direct chat, handoff and delegation

| User intent | Execution | Data returned |
| --- | --- | --- |
| Choose a new ACP profile | Start its own session with its own login. No mandatory parent model. | The peer's ordinary streamed chat. |
| Change model with this agent | Request an offered option at a safe boundary. | Confirmed options and any changed capabilities. |
| Continue this chat with another agent | Keep a stable visible thread and separate native sessions. | Attributed turns and the reviewed missing context only. |
| Ask another agent for one task | Create an app-owned assignment using the same host service and a separate context. | A bounded result, progress, decisions and optional references. |
| Inspect an agent's own subagent | Follow [child session rules](PROTOCOL.md). | Only activity the parent agent exposes, with controls as currently offered. |

**Switching** · Require a safe boundary and review open decisions, uncertain writes, active background jobs and queued input. Pin accepted work to its original owner. Preview destination, account, host, model, tools, estimated context, omissions and exact content. Offer smart, selected, reviewed summary, full eligible or fresh. Keep private reasoning, raw tool state, secrets and unapproved media out. Do not call an exhausted model to summarize. Confirm delivered positions per destination, including gaps. On return revalidate actual session continuity and provide only approved missing context. If the peer cannot attest to continuation, offer a fresh reviewed session. Never impersonate a user or re-execute copied tool calls.

**Delegation** · An owner can choose an agent directly or a permitted caller can request a role. Default to task only. Include selected instructions, approved context and acceptance criteria. Validate model and workspace, reserve limits, preview external costs, prevent cycles and use read-only or isolated work by default. Serialize conflicting writes or use a reviewed separate workspace and diff. Do not assume reliable cost limits for an opaque process. A provider-created child cannot be turned into a new ACP target.

**Results** · Store an outcome, assignment ID, timestamps, bounded public response, truncation, evidence, changed paths, tests, risks, optional artifact references, unresolved decisions, usage and uncertainty. Label each item host-observed, worker-reported or unknown. Never infer tests passed from exit of an unrelated command or assume a file changed from a proposed diff. Empty result and failure are distinct. Full transcript and tool detail remain owner-scoped where retained. Default parent context excludes raw logs, private thought blocks, unapproved attachments, credentials and artifact bodies. Allow explicit further retrieval when supported and authorized.

**How a parent finds out** · Use an event and result receipt rather than another model call to poll. The service records one completion for a dedicated assignment after the relevant work and effects settle. A v2 idle with unresolved background effects is insufficient. The app exposes three user policies.

| Policy | Delivery contract |
| --- | --- |
| Wait | Park a scoped wait, wake on completion, fetch the authorized report. Timeout detaches the wait only. |
| Background | Persist one pending report keyed by assignment and original parent. Deliver at a supported boundary. If the parent has ended, a new turn needs an explicitly enabled and budgeted continuation policy. Batch sibling results. |
| Notify only | Show the completed report and offer **Send to parent**. No automatic inference or new provider transfer. Use when the destination cannot securely receive a follow-up. |

Route the receipt to one scheduler only. Suppress replay duplicates and follow-ups already performed by the peer. Never inject into an unrelated chat, invent a user message or silently cross accounts. Disclose when another model request will consume quota. If the parent is unavailable retain a pending result. Keep elapsed, queued and actually delivered states distinct.

### Existing and future consumers

- **Teams** · Adapt [task delivery](../../app/src/main/java/ai/antigem/data/teams/tasks/TaskEngine.kt) and [scheduler](../../app/src/main/java/ai/antigem/data/teams/mail/Scheduler.kt). Preserve caller scopes, limits, held work and existing report grouping. Let the explicit ACP receipt end a turn. Avoid both the old idle heuristic and a second completion path for one ACP session.
- **Jarvis** · Bind agent, host and project at invocation. A voice answer cannot authorize a different action. Suppress private spoken content and require authenticated review for sensitive decisions. Preserve the same task receipt after app restart.
- **Native subscriptions** · A signed-in native AGY or Codex chat remains independent. For a compatible parent, explicitly authorized MCP tools may request an app-owned ACP worker. An agent without tool access can still be selected manually. Each external service keeps its own account and limits.
- **Rust** · Offer the reviewed target, stream, stop and result service to the future coordinator through a single host adapter. Avoid launching a second client for an app-owned binding. The standalone client remains usable independently. Require separate evidence for native integration, automatic continuation and any expansion of currently restricted MCP reports. An ACP transcript cannot prove a portable delivery cursor. No changes to the Rust repository are part of this plan.
