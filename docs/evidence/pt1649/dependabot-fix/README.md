# Dependabot required-check correction

Status: prepared and tested, awaiting explicit approval to update the live ruleset. The automatic permission review rejected applying this change because it removes a required check from the shared dev/main security setting. No live protection was changed by the rejected command.

## Exact change

The proposed policy removes only the standalone `SonarCloud Code Analysis` entry from the required status checks in ruleset 29416818, which applies to both `dev` and `main`.

Still required:

- `backend`, `frontend` and `compose`, each from GitHub Actions (15368).
- One non-author approval.
- An up-to-date source branch.
- No bypass actors, force pushes or branch deletions.

The CI workflow is unchanged. For non-Dependabot runs, `backend` executes Maven verification and the SonarCloud scan with `-Dsonar.qualitygate.wait=true`. A failed quality gate therefore fails the required backend check and still prevents merging. Dependabot already uses the separate `./mvnw -B verify` step without secrets. Its missing standalone SonarCloud result should not be required.

No token was exposed to Dependabot, no elevated workflow was added, and no successful fake SonarCloud check was created.

## Evidence and regression checks

- [Live configuration before the proposed change](before-ruleset.json)
- [Dependabot PR #114 before the proposed change](dependabot-before.json)
- [Proposed configuration](../../../../.github/rulesets/required-ci.json)

The real Dependabot snapshot has successful backend/frontend/compose checks and no SonarCloud analysis result. The initial four-check rule cannot be satisfied by that workflow.

All 16 Python tests passed, including three regressions in `RepositoryPolicyTest`:

- `test_dependabot_can_satisfy_all_required_checks_without_a_sonar_secret`
- `test_backend_still_waits_for_sonar_quality_gate_on_non_dependabot_runs`
- `test_dependabot_backend_still_runs_tests_without_secrets`

After explicit authorization, apply with `python3 scripts/repository_policy.py --apply --evidence docs/evidence/pt1649/dependabot-fix/applied`, then verify the effective rules on both branches and re-read PR #114. Approval and other failing or stale checks must still block merging. Preserve the before snapshot and record the actual post-change result rather than assuming it.
