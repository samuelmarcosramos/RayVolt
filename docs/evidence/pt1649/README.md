# PT-1649 evidence

## Required checks and approval

Historical verification, captured on 2026-12-13: ruleset [29416818](https://github.com/samuelmarcosramos/RayVolt/rules/29416818) applies to both `dev` and `main`. It requires one non-author approval and successful `backend`, `frontend`, `compose` and `SonarCloud Code Analysis` checks. Check providers are bound to GitHub Actions (15368) and SonarQube Cloud (12526). The source must be current with the target branch. There are no bypass actors; deletion and force pushes are blocked.

The initial standalone SonarCloud requirement blocks Dependabot because its workflow intentionally has no Sonar secret. The [applied Dependabot correction](dependabot-fix/README.md) removes that redundant required result while preserving SonarCloud enforcement through the required backend job for non-Dependabot runs. The owner authorized that live update on 2026-12-14 and verification passed on both branches. The initial snapshots below remain historical evidence; current read-back responses are in dependabot-fix/applied/.

Read-back records:

- [Full ruleset](ruleset.json)
- [Effective dev rules](effective-dev.json)
- [Effective main rules](effective-main.json)
- [Administrative verification](verification.json)

Reproduce with `python3 scripts/repository_policy.py --evidence /tmp/pt1649-readback`. The default command is read-only. Only `--apply` creates or updates this named ruleset; unrelated protections are preserved. The source configuration is `.github/rulesets/required-ci.json`.

The `repository-policy` CI job uses `--public`: GitHub hides the bypass list from its read-only token. CI verifies visible policy fields and effective rules on both branches. A full administrative read-back, as above, also verifies the bypass list. Public mode explicitly reports that limitation and still rejects a non-empty bypass list whenever GitHub returns it.

## Controlled failing-check evidence

![Read-only GitHub API report showing the failed required backend check and BLOCKED merge state](failed-check-report.png)

This is a screenshot of a [report rendered from actual GitHub API records](failed-check-report.html), rather than a signed-in GitHub merge panel. The public PR page does not expose that panel to the available unauthenticated browser. The underlying records are retained for independent verification:

- [PR #129 snapshot](failed-pr.json)
- [REST merge-state snapshot](failed-pr-rest.json)
- [Capture metadata](negative-test.json)
- [Controlled failed backend job](https://github.com/samuelmarcosramos/RayVolt/actions/runs/49126443198/job/151119192772)

At capture, PR #129 was out of draft, its required backend check had failed and GitHub reported `BLOCKED` / `blocked`. Approval and other checks were also pending. `mergeable: true` in the REST record means no Git conflicts; it does not mean merging is permitted. No merge API was called. The temporary failing step was removed after capture, and the PR was returned to draft for its missing sprint evidence.

## Sprint chart screenshots — pending

Jira board: PT board (ID 2). Sprint metadata was read through the Jira connector on 2026-12-13. The connector lists sprints but does not export the Jira report UI or chart screenshots. The repository did not contain these captures. No chart has been reconstructed or presented as a Jira screenshot.

| Required capture | Jira sprint | State at inspection | Evidence |
|---|---|---|---|
| Burndown — Iteration 1 | 1 | Closed | Pending genuine screenshot |
| Burndown — Iteration 2 | 2 | Closed | Pending genuine screenshot |
| Burndown — Iteration 3 | 3 | Closed | Pending genuine screenshot |
| Burndown — Iteration 4 | 4 | Closed | Pending genuine screenshot |
| Burndown — Iteration 5 | 37 | Active until 2026-12-18 | Pending genuine screenshot; an interim capture must be labelled as such |
| Velocity | Board 2 | Current report | Pending genuine screenshot |

Capture the reports in Jira with the sprint/report name and chart axes visible. Record the report URL and capture time, save each original screenshot here, update [sprint-evidence.json](sprint-evidence.json), and replace the pending cells with links to the files. Refresh Iteration 5 after the sprint closes. The QA Manual links to this index; PT-1649 remains incomplete until these screenshots are linked.
