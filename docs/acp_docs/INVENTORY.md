# Research record and compatibility denominators

[Overview](README.md) · [Client coverage](PROTOCOL.md) · [Evidence format](ACCEPTANCE.md)

## Reviewed on 28 December 2026

The document review read the following public inputs. SHA-256 values refer to the downloaded file bytes. The schema tags are reproducible source references. The CDN URL changes over time. Capture and license-check a fresh snapshot as part of ACP00. No vendor code, credentials, package contents or real prompts were needed for this inventory.

| Input | Source | SHA-256 |
| --- | --- | --- |
| ACP 1 schema | [v1.39.1](https://github.com/agentclientprotocol/agent-client-protocol/blob/schema-v1.39.1/schema/v1/schema.json) | `4bf14eeff3828526f8024a0eb6f008bda50133858bea238450102286d6a61c94` |
| ACP 1 method map | [meta.json](https://github.com/agentclientprotocol/agent-client-protocol/blob/schema-v1.39.1/schema/v1/meta.json) | `b3e1d9bd2338503472ffb964cba2e26f7d553bbccf0034590c50601c6655374f` |
| ACP 2 preview schema | [v2.0.0-beta.9](https://github.com/agentclientprotocol/agent-client-protocol/blob/schema-v2.0.0-beta.9/schema/v2/schema.json) | `3a38d92bc788cf07a8882e2880b5a720ebc836c17c2cb48eea001a6448a7b750` |
| ACP 2 method map | [meta.json](https://github.com/agentclientprotocol/agent-client-protocol/blob/schema-v2.0.0-beta.9/schema/v2/meta.json) | `d8ac4c508773477aac6a406449ebda941e23bdc6f741196da8f907587226e948` |
| v1 experimental overlay | [schema.unstable.json](https://github.com/agentclientprotocol/agent-client-protocol/blob/schema-v1.39.1/schema/v1/schema.unstable.json) | `0dfdb9b988de922804d4c45e69ef73898d8fb8916002345dfe4941e9c5679144` |
| v2 experimental overlay | [schema.unstable.json](https://github.com/agentclientprotocol/agent-client-protocol/blob/schema-v2.0.0-beta.9/schema/v2/schema.unstable.json) | `4cf2b84e40378c82cbf2dc495c15eb5fdff82a7d12d3010a8553452b9c755344` |
| Registry 1.0.0 | [public index](https://cdn.agentclientprotocol.com/registry/v1/latest/registry.json) | `c90e924e265a25f65bfe0ca8585973fee223d91ffc8cea5598e6a6d00a3a7563` |

The tagged baseline files contained 216 and 227 definitions respectively. Their method maps contain 16 agent, 12 client and one shared name for v1 and 16 agent, five client and one shared name for v2. Counts include notifications. `SessionUpdate` has 19 named v1 forms and 25 named v2 forms plus a forward-compatible catch-all. Count individual field obligations separately. A method count alone cannot establish coverage.

The schema release identifier differs from the implementation crate release, SDK tag, registry format and integer protocol version on the wire. During review, current upstream v2 source already differed from the beta tag in request ID bounds and unknown-variant shapes. Keep [published tags](https://github.com/agentclientprotocol/agent-client-protocol/releases) as immutable test inputs and record differences from [current migration guidance](https://agentclientprotocol.com/protocol/v2/migration) explicitly. For example, send safe IDs in both, and test both published and evolving input bounds independently. Do not silently regenerate from main.

<a id="sdk"></a>

## ACP00 library comparison

The [ACP library directory](https://agentclientprotocol.com/libraries/community) lists community Go implementations. Record module versions independently from the schema versions they target. This source comparison is a shortlist, with no builds, adoption decision or conformance claim.

| Candidate reviewed | Relevant evidence | Decision test |
| --- | --- | --- |
| [Coder v0.20.0](https://github.com/coder/acp-go-sdk/blob/v0.20.0/README.md) | [Go 1.21 module](https://raw.githubusercontent.com/coder/acp-go-sdk/v0.20.0/go.mod), [schema 1.32.0](https://raw.githubusercontent.com/coder/acp-go-sdk/v0.20.0/schema/version), [Apache-2.0](https://github.com/coder/acp-go-sdk/blob/v0.20.0/LICENSE) | Quantify gaps to v1.39.1 and effort to support preview separately. Do not assume recreating generated types fixes transport ordering, missing fields or lifecycle semantics. |
| [Ironpark v0.10.0](https://raw.githubusercontent.com/ironpark/acp-go/v0.10.0/README.md) | Lists both target schemas. [Module](https://raw.githubusercontent.com/ironpark/acp-go/v0.10.0/go.mod) requires Go 1.27.0 and its guide uses `encoding/json/v2`. [MIT](https://github.com/ironpark/acp-go/blob/v0.10.0/LICENSE) | Evaluate first with the [approved Go upgrade](#go). Exercise both codecs against the same traces and confirm that the exact SDK release handles cancellation, concurrent decisions, unknown variants and the target ABIs. |
| Generated Go wire types with a small owned connection layer | Can use the exact reviewed schemas and existing toolchain. AntiGem would own validation, union handling, framing, cancellation and future protocol maintenance. | Measure the same workloads. Demonstrate deterministic generation, unknown handling, complete validation and reasonable maintenance cost. Pin generator and review its license separately. |
| [Kotlin SDK](https://github.com/agentclientprotocol/kotlin-sdk) or standalone Rust ACP implementation | Useful independent peers for the versions and features they actually support. | Use differential tests without adding a second app-managed session owner or a Kotlin runtime to a headless server. |

**Selection rule** · Reject a candidate that cannot represent the accepted dialects, preserve request identity, service concurrent callbacks, enforce limits, support the target runtime or meet distribution requirements. Compare the remaining candidates on the same traces, transitive dependencies, raw and compressed bridge growth, resident memory, idle work, cancellation latency, maintenance burden and integration complexity. Measure each build with optional transports excluded where possible. Document exact deltas, known gaps, chosen adapter and a fallback. If a newer candidate release fixes a gap, repeat the comparison and retain the original result.

<a id="go"></a>

### Go toolchain decision for ACP00.2

**28 December 2026 · Owner approval recorded.** The bridge may move to the latest stable Go release to support ACP. No further permission is needed for that version choice. The [official download list](https://go.dev/dl/) and [release history](https://go.dev/doc/devel/release) showed **Go 1.27.5** at review time. Recheck the stable line at implementation, pin a specific patch and record its provenance. Keep prereleases out of automatic selection.

1. Record the [bridge module](../../agy_ide_bridge/go.mod) baseline of Go 1.26.12. Compare the unchanged bridge under the candidate compiler, then the new module directive, then the ACP dependency. Keep the changes distinguishable so a regression can be attributed. The [release workflow](../../.github/workflows/release.yml) reads the bridge directive. Check runner setup, caches, developer builds and offline toolchain availability. Keep the unrelated [Netcap module](../../netcap/go.mod) on its own dependency policy and check its build under the shared release compiler.
2. Review the [Go 1.27 changes](https://go.dev/doc/go1.27) and any subsequent release notes. The macOS minimum becomes 13. Confirm the supported desktop floor before shipping. The existing [Intel reference](../multiplatform_guide/00-baseline.md) runs 13.7.8, which cannot establish compatibility on other systems. Check JSON parsing, duplicate keys, numeric behavior, error assertions, existing network clients and proxy or CA overrides on Windows and macOS. Keep the new JSON API local to the adapter if needed.
3. Exercise [Android build variants](../../app/build.gradle.kts) for arm64 without cgo and x86_64 with the NDK API 24 compiler, separate static Linux chroot artifacts, supported Termux setups, remote-only phone mode, desktop architectures and headless Linux. Include current linker options, packaged alignment, bridge size and idle memory. Compare native agent, Device Link, browser host, release and rollback behavior before adding ACP.
4. If the SDK fails either dialect or a target, record the failing combination and compare the other candidates without giving up support for either protocol. If the compiler change itself regresses a target, restore the previous module and build inputs together, isolate the incompatibility and retain the failed evidence. Existing permissions for builds, tests, installs and releases still apply.

## Catalog baseline

Every row below is **metadata inspected, execution untested**. These are inventory identifiers from the [ACP Registry](https://github.com/agentclientprotocol/registry), with distribution counts computed from that snapshot. Preserve source and attribution under the [registry license](https://github.com/agentclientprotocol/registry/blob/main/LICENSE) when redistributing data. Individual packages have separate terms. Do not embed this list as the app catalog.

46 entries, 25 offering binary, 22 npx and two uvx. Three offer more than one route. Across 150 binary targets, 113 supplied a digest field and 37 did not. A supplied field needs independent validation. There were 25 macOS ARM64, 24 macOS x86_64, 23 Windows x86_64, 13 Windows ARM64, 25 Linux x86_64, 23 Linux ARM64, nine Linux x86_64 musl and eight Linux ARM64 musl entries. None of those labels certifies Android, Termux or a particular container.

| Registry ID | Observed version | Routes | With SHA-256 field / binary targets |
| --- | --- | --- | --- |
| `amp-acp` | 0.14.0 | binary | 5 / 5 |
| `antigravity-acp` | 1.6.2 | binary | 6 / 6 |
| `auggie` | 1.3.1 | npx | — |
| `autohand` | 0.9.16 | binary | 7 / 7 |
| `bob` | 2.2.0 | npx | — |
| `claude-acp` | 0.120.1 | binary, npx | 6 / 6 |
| `cline` | 3.0.77 | npx | — |
| `codebuddy-code` | 2.192.0 | npx | — |
| `codex-acp` | 2.18.0 | npx | — |
| `cortex-code` | 1.0.73 | binary | 0 / 6 |
| `corust-agent` | 0.6.0 | binary | 0 / 4 |
| `crow-cli` | 0.1.56 | binary | 5 / 5 |
| `cursor` | 2026.12.23 | binary | 0 / 6 |
| `deepagents` | 0.1.7 | npx | — |
| `devin` | 3000.18.13 | binary | 0 / 6 |
| `dimcode` | 0.5.50 | npx | — |
| `dirac` | 0.6.9 | npx | — |
| `factory-droid` | 1.42.0 | npx | — |
| `fast-agent` | 0.10.66 | uvx | — |
| `gemini` | 0.74.1 | npx | — |
| `github-copilot-cli` | 1.0.129 | npx | — |
| `gitlab-duo` | 10.11.0 | binary | 6 / 6 |
| `glm-acp-agent` | 1.21.1 | npx | — |
| `goose` | 1.64.0 | binary | 7 / 7 |
| `grok-build` | 1.0.122 | npx | — |
| `harn` | 0.10.205 | binary | 5 / 5 |
| `junie` | 4327.12.0 | binary | 0 / 6 |
| `kilo` | 7.8.32 | binary, npx | 7 / 7 |
| `kimchi` | 1.70.1 | binary | 5 / 5 |
| `kimi` | 1.52.0 | binary | 5 / 5 |
| `kimi-code` | 2.11.1 | npx | — |
| `kiro` | 3.14.0 | binary | 6 / 6 |
| `minimax-code` | 0.9.2 | npx | — |
| `minion-code` | 0.1.44 | uvx | — |
| `mistral-vibe` | 3.2.8 | binary | 6 / 6 |
| `muse-code` | 1.5.5 | binary | 6 / 6 |
| `nova` | 1.1.71 | npx | — |
| `opencode` | 2.6.7 | binary | 8 / 8 |
| `opencode-v2` | 2.6.7 | binary | 8 / 8 |
| `pi-acp` | 0.0.36 | npx | — |
| `poolside` | 1.0.16 | binary | 6 / 6 |
| `qoder` | 1.2.6 | npx | — |
| `qwen-code` | 0.33.1 | npx | — |
| `sigit` | 1.7.13 | binary, npx | 6 / 6 |
| `stakpak` | 0.3.88 | binary | 2 / 7 |
| `vtcode` | 0.96.14 | binary | 1 / 5 |

Keep `opencode-v2` as its own legacy catalog key. Its spelling says nothing about ACP negotiation. Preserve `kimi` apart from `kimi-code`. The Antigravity entry includes a per-session process argument. Keep its exact vector and independent identity even though AntiGem also has a native AGY backend. Treat adapters, their underlying programs and their account dependencies separately.

## How to refresh the evidence

1. Read the public index as inert data with a size limit. Record retrieval date, URL, response digest and top-level version. Validate entries against the [registry format](https://github.com/agentclientprotocol/registry/blob/main/FORMAT.md). Never invoke a distribution while inventorying.
2. Compare by source and exact ID. Count all rows, valid IDs, duplicates, routes, target identifiers, absent digests, changed publishers and removed versions. Retain a reason for every excluded or quarantined record. Preserve the earlier review.
3. Add the [manual directory](https://agentclientprotocol.com/get-started/agents), private fixtures and manually configured adapters as separate discovery populations. Keep registry and manual counts separate. Do not assign compatibility from a marketing name.
4. Compare stable and unstable schema files and method maps at the reviewed tags with the next tags. Read migration notes, security guidance and changelogs for semantic changes invisible in generated types. Carry any deliberate divergence into the release record.
5. Re-run affected offline and separately authorized live rows using the [test matrix](ACCEPTANCE.md). A newly discovered agent starts as untested even if an older version has evidence.
