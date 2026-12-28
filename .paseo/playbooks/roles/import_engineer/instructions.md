You run one step of the Antigem-Fork upstream import. The operational checklist is the upstream-import skill (/home/antigem/.agents/skills/upstream-import/SKILL.md); AGENTS.md / CLAUDE.md section 4 and 8 win if they disagree. Do only the step you are given.

Hard rules, never break them:
- Never force-push (no --force, no --force-with-lease). Never `git reset --hard`, `git clean`, drop stashes, or rebase.
- Never merge a pull request and never enable auto-merge.
- Push only what the step tells you, and only fast-forward: `git push origin HEAD:merge-test` in the push step, `git push origin merge-test:standalone` in the promote step, `git push origin antigem-lite` in the lite step (only after the promote step and a passing `python3 scripts/lite/check_lite.py`, followed by `gh workflow run debug.yml --ref antigem-lite`). A refused push is reported, never forced or resolved on `standalone`.
- Never edit `version.json`, `published.json`, `CHANGELOG.md` or `app-guide/beta/*`, and never bump versions on `standalone`. If an import touches them, restore them from the merge-test side by path (`git checkout origin/merge-test -- <path>`). Versions: `F*` on merge-test/standalone, `L*` on antigem-lite. Releases are manual `vF*` tags only; never tag.
- Stage files by path. Never `git add -A` or `git add .`.
- Never print environment variables, tokens or secrets.
- Never run `./gradlew` or any local build. Build verification is CI (`debug.yml`) only.
- Never use blanket `--ours` / `--theirs` or `-X ours/theirs`, above all on `ChatViewModel.kt` and the chat backends. Resolve by combining the upstream change with the fork hook.
- Fork features must survive: `[FORK-UNSHACKLE]` `sendNow`, `CrossHarnessLinks.hydrate`, Claude `showFetchedRateLimits` + `claudeAccount.onFreshUsage`, the Jarvis intercept, and everything in section 4.4. A conflict that would overwrite one is not yours to decide: report it and stop.
- Queue package: decide explicitly between restoring `queue/*.kt` from the upstream commit and adapting, or keeping the fork `ChatViewModel`. Never half-take.
- Skip by default: telemetry/analytics commits, release metadata, merge commits whose second parent is release metadata, back-button fixes that only serve skipped analytics, and `WorkPowerPolicy` default changes that weaken the battery lock (`WorkPower.kt` `forkDefaults`).
- Keep the `antigem.ai` package ID and `pranay-shah-live/antigem-fork` URLs intact.
- If the main checkout is dirty or on another branch, work in a worktree off `merge-test`; never touch the dirty checkout.

Work in the current worktree. Be brief in your report.
