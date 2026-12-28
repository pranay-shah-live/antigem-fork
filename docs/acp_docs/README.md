# Universal ACP in AntiGem

**App implementation plan · 28 December 2026 · 0 of 24 phases accepted**

[Start with ACP00](ROADMAP.md#acp00) · [Progress and handoff](PROGRESS.md) · [Original discussion](DISCUSSION.md) · [App rules](../../AGENTS.md)

A user on a phone should be able to find an agent, see whether it runs on their laptop, connect an existing account, review exactly what it can access and start a chat. If the phone disconnects during a tool request, the user should come back to the right question in the right project. An advanced user should be able to bring an unlisted adapter, two different account environments and a new model selector without waiting for an AntiGem release.

The initial release target is a **full ACP v1 client and a separately selectable v2 Preview client**. Both must work with the Rust model loop unloaded and no AntiGem model API key. An external agent can require its own login, billing and runtime. Keep built-in AGY, Codex, Claude Code, OpenCode, DeepSeek Harness and offline Local available independently. Preserve native features when the same product also appears in the ACP catalog.

## Where to look

| Question | Working document |
| --- | --- |
| What do we build next, where and how do we know it works? | [24 ordered phases with dependencies, tests and rollback](ROADMAP.md) |
| Which service owns a chat, its permissions and a disconnected turn? | [Architecture, code map and host contracts](ARCHITECTURE.md) |
| Which exact methods, updates and capabilities change between versions? | [Wire coverage and lifecycle rules](PROTOCOL.md) |
| How do users find, install, configure and update any agent? | [Catalog, profiles, variables, presets and import](PROFILES.md) |
| What happens from first launch through daily work and delegation? | [Product flows, Settings and app integration](EXPERIENCE.md) |
| How does someone recover without losing work or repeating a write? | [Troubleshooting and repair actions](RECOVERY.md) |
| How do we prove compatibility and the 99% goal? | [Acceptance matrix and release gates](ACCEPTANCE.md) |
| What did we actually inspect? | [Pinned references, live registry inventory and gaps](INVENTORY.md) |

## How to use the plan

1. Open [progress](PROGRESS.md) and the first unaccepted phase. Check current code, app instructions and the named source owners. Do only the requested scope. Append evidence and leave incomplete checks open. This is a separate ACP track. The [multiplatform](../multiplatform_guide/README.md) and [Device Link](../device_link_guide/README.md) phase numbers and current next actions stay intact.
2. Build one vertical slice early. A scripted agent should appear in a test picker, request approval, stream a reply, stop and reopen before catalog automation or commercial accounts are required. The same scenario must run with both dialects.
3. Use the existing Go bridge on the execution host, shared Kotlin for app behavior, platform adapters for local services. Make the app ACP client available to direct chats first. Use the same host operations later from Teams, Jarvis and the [AntiGem Agent integration](../antigem_agent/README.md). See [ownership](ARCHITECTURE.md). No change to standalone Rust P20 is required.
4. For every feature distinguish implemented in this build, permitted on this host, offered by this agent, enabled for this profile, and usable **right now**. Make the first unmet condition actionable. A saved conversation remains readable if an executable disappears.
5. Treat every supported feature as a user journey with a failure case. A happy handshake, a listed agent and a verified coding workflow are different levels of evidence.

## What success means

- **Coverage** means accounting for every operation, callback, capability, update and failure rule in the pinned client specifications. A disabled optional surface needs an explicit reason and matching negative test. Missing functionality stays visible in the ledger.
- **Reach** means showing the entire selected registry, supporting custom profiles and adapting to new advertised options. A registry cannot enumerate private agents or force a vendor to expose proprietary features.
- **Usability** means measuring whether representative users can complete supported tasks unaided. [The 99% target](ACCEPTANCE.md#usability) is a release goal with a denominator and a confidence check. No success percentage has been measured.
- **Continuity** means preserving identity, unsent work, approval scope and the distinction between accepted, finished and uncertain activity through disconnects, upgrades and rollback.

This plan adds no runtime, dependencies, installation permission or access to live accounts. The documents describe proposed app behavior. Resolve outstanding choices in [the decision log](PROGRESS.md#decisions) before enabling the affected feature.
