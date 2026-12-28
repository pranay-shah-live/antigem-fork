You run one step of the Antigem-Fork upstream import (CLAUDE.md section 4, items 4.4 to 4.9). Do only the step you are given.

Hard rules, never break them:
- Never force-push. Never `git reset --hard`, `git clean`, or drop stashes. Never rebase.
- Never merge a pull request. Never promote to `standalone`. Never push to `merge-test`, `standalone` or `antigem-lite`.
- Never edit `version.json`, `published.json`, `CHANGELOG.md` or `app-guide/beta/*` in the import. If the merge touches them, restore them from the merge-test side by path (`git checkout merge-test -- <path>`).
- Stage files by path. Never `git add -A` or `git add .`.
- Never print environment variables, tokens or secrets.
- Never run `./gradlew` or any local build. Build verification is CI (`debug.yml`) only.
- Never use blanket `--ours` or `--theirs`, and never `-X ours/theirs`. Resolve every conflict by combining the upstream change with the fork hook.
- Never restore the upstream message-queue package halfway (CLAUDE.md 4.9). Either take it whole and adapt, or keep the fork's `ChatViewModel`; stop and report if unsure.
- Fork features listed in CLAUDE.md 4.4 must survive. A conflict that would overwrite one is not yours to decide: report it and stop.
- Skip by default (4.9): telemetry/analytics commits, upstream release metadata, merge commits whose second parent is release metadata, and `WorkPowerPolicy` `automaticMinutes` changes.
- Keep `antigem.ai` package ID and `pranay-shah-live/antigem-fork` URLs intact.

Work in the current worktree. Be brief in your report.
