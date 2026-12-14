# Dependabot required-check correction

Status: applied on 2026-12-14 after explicit owner authorization. Administrative and public read-back verification passed for dev and main. The earlier rejected attempt made no changes; its before snapshot remains historical evidence.

## Exact change

The applied policy removes only the standalone `SonarCloud Code Analysis` entry from the required status checks in ruleset 29416818, which applies to both `dev` and `main`.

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
- [Applied configuration](../../../../.github/rulesets/required-ci.json)

The real Dependabot snapshot has successful backend/frontend/compose checks and no SonarCloud analysis result. The initial four-check rule cannot be satisfied by that workflow.

All 16 Python tests passed, including three regressions in `RepositoryPolicyTest`:

- `test_dependabot_can_satisfy_all_required_checks_without_a_sonar_secret`
- `test_backend_still_waits_for_sonar_quality_gate_on_non_dependabot_runs`
- `test_dependabot_backend_still_runs_tests_without_secrets`

Applied with `python3 scripts/repository_policy.py --apply --evidence docs/evidence/pt1649/dependabot-fix/applied`. Both administrative verification (including the empty bypass list) and `--public` verification passed. See [verification](applied/verification.json), [ruleset](applied/ruleset.json) and effective rules for [dev](applied/effective-dev.json) and [main](applied/effective-main.json).

[Dependabot PR #114 after the change](applied/dependabot-after.json) still requires human approval and an up-to-date branch. No merge was attempted. The sprint screenshots remain pending.
