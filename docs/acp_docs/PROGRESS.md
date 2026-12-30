# ACP progress and handoff

[Overview](README.md) · [Roadmap](ROADMAP.md) · [Acceptance](ACCEPTANCE.md) · [App instructions](../../AGENTS.md)

**28 December 2026 · Planning only.** 0/24 phases accepted, 0/72 numbered work items, 0/24 scenario groups and 0/24 exit reviews completed. The plan and research are available. No ACP app implementation, runtime tests, agent launches, installs or live-account checks are claimed.

**Next when implementation is requested** — [ACP00.1](ROADMAP.md#acp00). Re-read the current source and upstream releases, lock both schema revisions and create the field-level compatibility ledger before picking a library. Use the [initial inventory](INVENTORY.md) and [SDK comparison](INVENTORY.md#sdk). The owner allows the latest stable Go toolchain. Evaluate Ironpark first under [ACP00.2](INVENTORY.md#go). Preserve the existing native integrations and other work in progress.

This app track has independent identifiers. Record any actual cross-platform or Device Link work in the [shared log](../multiplatform_guide/PROGRESS.md) under its owning phase too. No app plan entry accepts or reschedules those phases. The standalone Rust agent's release review remains independent.

## Ledger

| Phase | Scope | State | Work | Scenario | Exit |
| --- | --- | --- | --- | --- | --- |
| <a id="acp00"></a>[ACP00](ROADMAP.md#acp00) | Freeze the compatibility contract | Planned | 0/3 | T00 pending | Pending |
| <a id="acp01"></a>[ACP01](ROADMAP.md#acp01) | Preserve identities and existing chats | Planned | 0/3 | T01 pending | Pending |
| <a id="acp02"></a>[ACP02](ROADMAP.md#acp02) | Build the duplex connection | Planned | 0/3 | T02 pending | Pending |
| <a id="acp03"></a>[ACP03](ROADMAP.md#acp03) | Own subprocesses on the execution host | Planned | 0/3 | T03 pending | Pending |
| <a id="acp04"></a>[ACP04](ROADMAP.md#acp04) | First complete v1 chat | Planned | 0/3 | T04 pending | Pending |
| <a id="acp05"></a>[ACP05](ROADMAP.md#acp05) | Run v2 Preview beside v1 | Planned | 0/3 | T05 pending | Pending |
| <a id="acp06"></a>[ACP06](ROADMAP.md#acp06) | Browse the whole catalog | Planned | 0/3 | T06 pending | Pending |
| <a id="acp07"></a>[ACP07](ROADMAP.md#acp07) | Give users precise profile control | Planned | 0/3 | T07 pending | Pending |
| <a id="acp08"></a>[ACP08](ROADMAP.md#acp08) | Install, update and repair | Planned | 0/3 | T08 pending | Pending |
| <a id="acp09"></a>[ACP09](ROADMAP.md#acp09) | Connect accounts and sign in | Planned | 0/3 | T09 pending | Pending |
| <a id="acp10"></a>[ACP10](ROADMAP.md#acp10) | Restore, list and manage sessions | Planned | 0/3 | T10 pending | Pending |
| <a id="acp11"></a>[ACP11](ROADMAP.md#acp11) | Adapt controls to each agent | Planned | 0/3 | T11 pending | Pending |
| <a id="acp12"></a>[ACP12](ROADMAP.md#acp12) | Render complete working conversations | Planned | 0/3 | T12 pending | Pending |
| <a id="acp13"></a>[ACP13](ROADMAP.md#acp13) | Answer approvals and questions safely | Planned | 0/3 | T13 pending | Pending |
| <a id="acp14"></a>[ACP14](ROADMAP.md#acp14) | Serve scoped v1 file requests | Planned | 0/3 | T14 pending | Pending |
| <a id="acp15"></a>[ACP15](ROADMAP.md#acp15) | Manage terminals and running work | Planned | 0/3 | T15 pending | Pending |
| <a id="acp16"></a>[ACP16](ROADMAP.md#acp16) | Connect approved MCP services | Planned | 0/3 | T16 pending | Pending |
| <a id="acp17"></a>[ACP17](ROADMAP.md#acp17) | Show native children and return work | Planned | 0/3 | T17 pending | Pending |
| <a id="acp18"></a>[ACP18](ROADMAP.md#acp18) | Operate across devices and headless hosts | Planned | 0/3 | T18 pending | Pending |
| <a id="acp19"></a>[ACP19](ROADMAP.md#acp19) | Use ACP everywhere in the app | Planned | 0/3 | T19 pending | Pending |
| <a id="acp20"></a>[ACP20](ROADMAP.md#acp20) | Handle extensions and future releases | Planned | 0/3 | T20 pending | Pending |
| <a id="acp21"></a>[ACP21](ROADMAP.md#acp21) | Finish daily use and self-service recovery | Planned | 0/3 | T21 pending | Pending |
| <a id="acp22"></a>[ACP22](ROADMAP.md#acp22) | Prove interoperability and performance | Planned | 0/3 | T22 pending | Pending |
| <a id="acp23"></a>[ACP23](ROADMAP.md#acp23) | Release, maintain and roll back | Planned | 0/3 | T23 pending | Pending |

Keep the numbered checklist in [ROADMAP.md](ROADMAP.md) authoritative. Use Planned, Active, Source complete, Evidence pending, Blocked, Accepted or Reopened. Mark source complete only when all three numbered items are done. Record evidence per target. Keep failed, unrun, blocked and unavailable cases visible. A missing live run cannot be replaced by a fixture. Reopen affected rows if later work invalidates the claim.

<a id="decisions"></a>

## Decisions and proposed defaults

| Topic | Direction for this plan | Still to establish |
| --- | --- | --- |
| User scope | First-class app ACP, v1 and the newer dialect, future extensibility, complete browsing, manual agents and detailed user control | Actual supported combinations, measured usability and release readiness |
| Execution | Following the Go/Kotlin discussion, put app-managed ACP in existing agy_ide_bridge, Kotlin for common app behavior and OS adapters. Keep standalone Rust separate. | ACP00 records exact library and deployment results. Confirm genuinely new or conflicting platform choices before implementation under app rules. |
| Host reach | Target existing Android, Termux, chroot, desktop, linked and headless design. Keep remote-only phone support and offline Local isolation. | Availability per artifact, OS restrictions, signed packaging and authenticated remote operations |
| Go upgrade | Owner approved the latest stable Go release for the bridge on 28 December 2026. The reviewed candidate is 1.27.5. | Confirm the stable patch at ACP00.2 and qualify the build matrix. SDK selection remains open. |
| Versions | v1 enabled by default, v2 Preview explicitly selectable, experimental extensions separately gated | Confirm current upstream stability and move defaults only with compatibility evidence |
| Catalog and installation | Public registry, manual entry and reviewed custom sources. Proposed managed installs where permitted, pin versions and preserve existing installations. | Channel policies, trust anchors, integrity gap handling, dependency licensing and live package trials |
| Permissions | Least access, owner approval, no credential borrowing, exact grants, protected history and local-only diagnostics by default | Retention limits and measured resource defaults by target |
| Delegation | Prefer notify-only when a trusted continuation path is unavailable. Preserve one owner for delivery. | Budgeted parent continuation and native or Rust integration require their own host evidence |

## Handoff history

### 28 December 2026 · Toolchain clarification

The owner permits updating Go. The candidate comparison now starts with Ironpark on the latest stable release. The module directive and release settings remain unchanged during planning. Reviewed the tagged method and update names, registry IDs, roadmap counts, local links and example profile syntax. No implementation acceptance or executable test results.

### 28 December 2026 · Documentation baseline

The [original proposal](DISCUSSION.md) is preserved. The [architecture](ARCHITECTURE.md) links the app services inspected. [Protocol coverage](PROTOCOL.md) and [the research record](INVENTORY.md) distinguish the tagged schemas, unstable overlays, registry metadata and actual runtime behavior. The [editor](PROFILES.md), [user journeys](EXPERIENCE.md), [repair cases](RECOVERY.md) and [evidence gates](ACCEPTANCE.md) describe target behavior. No runtime changes or phase acceptance. No changes to the other repository or migration totals.

### Future handoff template

- Date, phase, step IDs, scope, state and counts.
- Source revision, changed surfaces, decisions and expected behavior.
- Actual checks and results per version and host. Include exact gaps and recovery evidence.
- Open issues, owner, rollback or safe restart point and next useful step.
- Link the corresponding compatibility record, release review and any overlapping app phase.
