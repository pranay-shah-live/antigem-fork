# Compatibility and release evidence

[Overview](README.md) · [Roadmap](ROADMAP.md) · [Failure cases](RECOVERY.md) · [Progress](PROGRESS.md)

No application test result is recorded by this plan. Use [app permissions](../../AGENTS.md), [Android comparison rules](../multiplatform_guide/ANDROID.md) and [Device Link workloads](../device_link_guide/ACCEPTANCE.md). Source review, scripted tests, independent process tests, physical devices, live vendor sessions and user studies answer different questions. Do not substitute one for another.

<a id="common"></a>

## Rules for all phases

Every **T00–T23** scenario lives beside its deliverable in [the roadmap](ROADMAP.md). The following are additional obligations. Use deterministic fixtures in a temporary private environment. No credentials, paid endpoints, real downloads, public listeners or installations in normal automated checks. A live-agent trial requires a separate authorized operator environment and explicit scope.

| ID | Repeat when | Assertions |
| --- | --- | --- |
| G01 | All changes | Trace changed requirements to exact handlers, restrictions, test IDs, agents and host claims. Review rollback and open issues. No undocumented permission expansion. |
| G02 | Model, picker, settings, chat and queue | Legacy AGY, Codex, Claude Code, OpenCode, DSH and offline Local still open original chats, drafts, attachment IDs and actions. Disabled ACP cannot capture defaults, consume queue items, enable Local tools or contact a server. |
| G03 | Protocol, process or storage | Run v1 only, preview only, both simultaneously, restart and disabled build. Test two accounts, identical peer IDs, same project names, unsent and uncertain work. Include Go race checks and deterministic event-order tests. |
| G04 | Any privileged action | Deny, revoke, cancel, repeat, switch target and race expiry while pending. No duplicate effects, credential crossover, answer from the wrong actor or second scheduler. |
| G05 | UI surface | Check Android and desktop, process recreation, predictive Back, accessibility, keyboard, RTL, long translations, large fonts, theme, reduced motion, offline and narrow windows. Search, guide, shortcuts, history, Jarvis and MCP agree. |
| G06 | Host, transport, packaging or long chat | Measure relevant A1–A11 and Link cases. Include existing chat references, ACP-off cost, idle manager, long streams, reconnect and actual bridge and agent RSS. |
| G07 | Logs, storage, restore or export | Seed distinct synthetic canaries in credentials, environment, paths, prompt, rich content, error, terminal, private space and child data. Inspect redacted exports, crash records, traces and notification content. Ensure intended private data remains usable only by the right owner. |
| G08 | Package, profile or version change | Interrupt before and after each durable write. Load the old fixture, migrate, switch back using a closed backup and recover without mutating the newer copy. Preserve unavailable profiles. |

Each evidence row records scope, input revision, actual commands or manual actions, expected and observed counts, failures and omissions, date and recovery result. Keep raw sensitive material out of shared evidence. Reproduce failures with the seed or recorded synthetic event sequence. A repeated run cannot hide a race.

## Wire coverage and fixture laboratory

1. **Inventory** · Generate two baseline catalogs from [the pinned method maps and schemas](INVENTORY.md), plus separate experimental diffs. Walk all reachable definitions, union branches, required fields, nullability, constraints, errors and nested capability gates. Include prose-only obligations such as replay ordering or no credential return. Review enum and member additions even if generated code compiles.
2. **Ledger** · Each row has a stable key such as `v2/session.resume/replay/child-marker`, version and hash, direction, requirement level, gate, handler, UI or headless behavior, fixture, expected failure, latest build, result and evidence. Enumerate unsupported and declined operations explicitly. Fail the comparison if a row disappears, a new row is unclassified or two sources disagree silently.
3. **Peers** · Use a minimal scripted agent, rich v1 agent, rich preview agent, partial and deliberately inconsistent agents, a slow agent, and a real child process that fragments writes. Run identical traces through the production Go service, shared Kotlin reducer and platform presentation. Cross-check against an independently maintained implementation for each supported dialect. The standalone Rust v1 agent is a useful additional peer when available, with its own limits.
4. **Oracle** · Record expected wire replies, normalized events, one final visible state, pending effects, counts, pages, process lifetime and forbidden emissions. Drive virtual time. Inject launch denial, process death, lost receipt, restart, clock skew, backpressure, resource limits and disconnect before and after each effect.
5. **Scope** · The [upstream TCK](https://agentclientprotocol.com/libraries/testing) exercises agents. A passing peer is useful evidence for that peer. App client conformance needs its own reverse-direction harness. Version and pin all tools. Keep real-world incompatibilities runnable as sanitized fixtures.

### Minimum adversarial traces

| Trace | Input order | Required result |
| --- | --- | --- |
| W01 | Both directions use request number 1, then string "1". A permission arrives while prompt awaits a response. | Three separate correlations. Callback proceeds, one answer and no read-loop deadlock. |
| W02 | Peer selects v1 under preview preference, then asks for an unadvertised file operation. | No file read. Correct method error. Explicit v1 reconnect when needed. A v2-only policy stops. |
| W03 | v1 prompt, child and root approvals, cancel, late update, prompt response cancelled | Cancelled foreground decisions resolved with proper scope, late output retained as permitted, one terminal event. |
| W04 | v2 running, user message, reply, idle, delayed insertion response, duplicate idle | One canonical user message and outcome. No duplicate work or activity restart. Repeat with acknowledgment first. |
| W05 | v2 held prompt, second pending prompt, cancel before insertion, pending permission cancellation | Uninserted requests end with appropriate error. Already inserted input keeps its ID. No double response or unrelated cancellation. |
| W06 | v2 idle with live terminal, item question, item exits, agent starts follow-up itself | Terminal remains accessible until exit. No synthetic prompt, second billing attempt or automatic process reclamation. |
| W07 | Replay parent and nested children, empty replay, marker then error, connection loss without marker, success without marker | Track history, protocol violation and attachment separately. No historical approval, inferred success or double rendering. |
| W08 | Tool chunk, replacement, unknown status, null field, metadata patch, split UTF-8 terminal bytes, plan removal | Exact final entities and positions. No terminal input, dropped character, duplicate tool card or false completion. |
| W09 | Unknown config category, v1 mode duplication, v2 stale list, model changes effort, empty commands | Correct options for each peer. Explain ignored choice. No invented setting or stale command. |
| W10 | Nested child, missing sender, sibling message mirrors, replayed capability, parent cost and child cost | Correct attribution, no extra turn, no double charge or stale child control. |
| W11 | Child result arrives twice after an acknowledgment is lost. Parent switches accounts and later returns. | One scoped pending report, no cross-account transfer, one authorized delivery when eligible. |
| W12 | Known URL completion arrives after logout, unknown command type, injected instructions in title, ESC in terminal, forged system message | No grant, fetch, execution, credential reuse or impersonation. |
| W13 | v1 file-write approval, buffer changes, stale answer. Same request sent to v2. | No stale edit. Show new diff on v1, refuse removed method on v2. |
| W14 | v1 terminal wait cancelled, process exits, output read, release twice | Wait and job lifetimes independent. Correct exit and tail. No process leak or access by recycled handle. |
| W15 | Agent requires auth before insertion, then after insertion, status unknown, account changes | Appropriate sign-in, retained receipt and no automatic second prompt. |
| W16 | Unsupported higher version, unknown regular method, custom notification, draft-only parameter and malicious extension mapping | No guessed dialect or new authority. Existing v1 and preview sessions continue. |

Combine W01–W16 with the [R01–R50 repair cases](RECOVERY.md). Exercise each capability alone, all allowed, all absent and pairwise combinations. Explicitly test higher-risk triples such as replay × child × permission, disconnect × write × account switch and login × pending send × cancellation. Seed randomized interleavings. Require exactly one accepted owner per operation, zero unsolicited side effects and zero leaked synthetic canaries.

## Agent and host matrix

Track **source ID × agent version × adapter version × runtime × host × dialect × account method × operation**. One successful chat does not certify another combination.

| Evidence level | What to record |
| --- | --- |
| Listed | Source, version, target mapping, integrity evidence and discovery date. No execution claim. |
| Installable | Exact package or existing executable and tested runtime. Show dependency and platform gaps. |
| Connected | Actual negotiated dialect, methods and optional capabilities. Include a known unsupported feature. |
| Authenticated or no login needed | Actual flow, scope, restart, expiry and logout where offered. Never include credentials. |
| Chat verified | Prompt, streamed update, user interruption, final state, content types and history behavior. |
| Coding verified | Separately proved tool rendering, decision, scoped file mutation in a disposable project, terminal lifecycle and result. |
| Delegation verified | Dedicated assignment, child activity where exposed, cancellation, report delivery and permission isolation. |
| Recovery verified | Disconnected observer, killed peer, restored session or explicit lost continuation, no repeated effect. |

Maintain one row for every source ID, even unsupported or untested. Exercise all catalog parsing and package mappings with inert fixtures. Sample independent implementations for each version and route, including a binary agent, a Node adapter with a separate CLI, a Python package, a private unlisted agent, an existing native product with an ACP alternative, a no-auth peer and a deliberately minimal one. Candidate names in [the snapshot](INVENTORY.md) imply no supported subscription. Test real transports only where available. Publish the unverified remainder.

**Physical and deployment coverage** · Android ARM64 direct-capable, separate Android x86_64 where supported, low-memory/older phone including 32-bit remote-only, Termux and Linux chroot independently. Test macOS Intel and Apple Silicon, Windows and Linux for each shipped architecture, each supported libc, an attached local bridge and a Go-only headless service. Exercise phone → desktop, desktop → authorized phone environment, both → headless, two simultaneous viewers and the actual other supported directions. For unavailable combinations record a negative availability test and visible explanation. Keep live evidence pending until hardware is authorized.

### Performance and reliability

- Follow matched [A1–A11](../multiplatform_guide/ANDROID.md) and [Device Link](../device_link_guide/ACCEPTANCE.md) workloads. Retain exact baseline, fixture payloads, release flags, host, thermal conditions and natural variation before setting pass limits. Measure mean and tail behavior with enough samples. Track frame misses, time to catalog, session-ready and first rendered text separately from upstream latency.
- Proposed synthetic stress inputs include 10,000 catalog entries, 1,000 options, 100,000 transcript events, a 1M-event paged history, 100 queued assignments with one or two permitted active children, 100 attach/detach cycles, a slow consumer during a terminal flood and 30 minutes of mixed traffic. Freeze actual limits by target before evaluating. Inject storage pressure and a killed owner at each durable boundary.
- Collect Android heap, native allocations, process RSS/PSS, CPU, cold start, idle wakeups, battery, network, threads, open files, persisted bytes and installed size per ABI. Separate Kotlin, Go, external agent, package helper and MCP child. Measure disabled, idle, active, reconnect and after-close. Require bounded retained state independent of total history, no duplicate processes and no new idle polling with ACP off. An unresolved reproducible regression on a supported host blocks that claim.

<a id="usability"></a>

## Testing the 99% goal

Use four visible scorecards. Each shows numerator, denominator, date, tested build and gaps.

1. **Discovery** · Every entry in the frozen index accounted for as browsable or quarantined with a reason. Report installed, unavailable and untested separately. Recompute on refresh.
2. **Protocol** · All applicable baseline obligations pass for each claimed version. Track optional obligations individually and report tested support against the complete optional inventory. Missing optional functionality stays open for the universal target. An accurate negative response alone never counts as implementing that feature.
3. **Interoperability** · Report verified agent/host workflows over the frozen matrix, separately per version. Show failed, skipped, blocked and unknown rows. Never divide only by successful launches.
4. **Unaided completion** · Before recruiting, register representative target population, supported configurations, task definitions, time limits, sample sizes, weighting and exclusions. Count unique users with a preassigned journey reaching its real endpoint without developer help, editing source, undocumented workarounds or intervention. Built-in help and recovery are allowed. Retain abandonment, failures and retries. Include missing prerequisites and unavailable hosts in a separate all-attempts funnel. Do not remove a failed supported journey after the fact.

Test guided installation through first useful answer, adding a private adapter with a variable, changing a model-dependent option, declining a change, reconnecting after an interruption, recovering from login expiry and finding a child result. Include first-time users, technical users, assistive technology, small screens, different languages and slow links. Track time, backtracks, unexplained errors and whether users understood which host would execute a change. Use a consented study or local aggregate counters with no private content.

The aspiration is **at least 99% unaided completion** in the declared population. Publish uncertainty. For a simple independent representative binomial sample, 299 successes out of 299 yield a one-sided exact 95% lower bound of `0.05^(1/299) ≈ 99.003%`. This illustrates how strong the evidence needs to be. Repeated trials by one person or correlated sessions do not count as independent users. For failures or stratified recruitment, compute the appropriate bound for that design. Do not claim 99% for every agent, host or subgroup from a pooled result. Report sparse groups separately. Hold the claim when evidence is insufficient. Any unauthorized execution, data loss or credential disclosure blocks release regardless of score.

## Release record

Use this format for each release and major dependency change.

```text
Target and feature flags
Build, input revision, dependency and notice inventory
Protocol tags, schema hashes, compatibility exceptions
Catalog source, revision, denominator and unsupported rows
Environment, host, architecture, login class, agent and adapter versions
Applicable T, G, W, R, Android and Link cases with results and evidence
Resource baseline, sample counts, distribution and delta
Usability cohort, supported journeys, outcomes and confidence
Pending effects, known gaps, disabled functionality and owner
Rollback rehearsal, backup compatibility and recovery instructions
Decision by target, reviewer, date and next upstream review
```

Keep separate decisions for v1, v2 Preview, each experimental operation, managed installation, remote operations, public distribution and app consumers. Release only the reviewed combinations. Start with explicitly enabled cohorts, observe failures, halt on unsafe behavior or regression and preserve recovery even when launch is disabled. Review registry changes on refresh, protocol and SDK advisories before every release and after a material upstream change. No phase, checklist or score authorizes publication.
