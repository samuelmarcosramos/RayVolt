"""PT-1649: policy verification must fail for missing or weakened protections."""
import copy
import importlib.util
import json
from pathlib import Path
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location('repository_policy', ROOT / 'scripts/repository_policy.py')
policy = importlib.util.module_from_spec(spec)
spec.loader.exec_module(policy)


class RepositoryPolicyTest(unittest.TestCase):
    def setUp(self):
        self.config = json.loads((ROOT / '.github/rulesets/required-ci.json').read_text())
        self.actual = dict(copy.deepcopy(self.config), id=42)
        self.effective = {branch: [dict(copy.deepcopy(rule), ruleset_id=42) for rule in self.config['rules']]
                          for branch in ('dev', 'main')}

    def test_dependabot_can_satisfy_all_required_checks_without_a_sonar_secret(self):
        required = next(rule for rule in self.config['rules'] if rule['type'] == 'required_status_checks')
        names = {check['context'] for check in required['parameters']['required_status_checks']}
        self.assertEqual(names, {'backend', 'frontend', 'compose'})
        self.assertNotIn('SonarCloud Code Analysis', names,
                         'Dependabot cannot emit the secret-backed SonarCloud check')
        self.assertEqual(self.config['bypass_actors'], [], 'Dependabot must not bypass tests or review')
        review = next(rule for rule in self.config['rules'] if rule['type'] == 'pull_request')
        self.assertEqual(review['parameters']['required_approving_review_count'], 1)

    def test_backend_still_waits_for_sonar_quality_gate_on_non_dependabot_runs(self):
        workflow = (ROOT / '.github/workflows/ci.yml').read_text()
        sonar = workflow.split('      - name: Build, test and SonarCloud quality gate', 1)[1].split('      - name:', 1)[0]
        self.assertIn("if: github.actor != 'dependabot[bot]'", sonar)
        self.assertIn('./mvnw -B verify', sonar)
        self.assertIn('-Dsonar.qualitygate.wait=true', sonar)
        self.assertNotIn('continue-on-error', sonar)
        self.assertNotIn('|| true', sonar)

    def test_dependabot_backend_still_runs_tests_without_secrets(self):
        workflow = (ROOT / '.github/workflows/ci.yml').read_text()
        step = workflow.split('      - name: Build and test (Dependabot, no secrets)', 1)[1].split('      - name:', 1)[0]
        self.assertIn("if: github.actor == 'dependabot[bot]'", step)
        self.assertIn('run: ./mvnw -B verify', step)
        self.assertNotIn('secrets.', step)
        self.assertNotIn('continue-on-error', step)

    def test_exact_live_policy_and_additional_github_metadata_are_accepted(self):
        self.actual['rules'][2]['parameters']['required_reviewers'] = []
        policy.verify(self.config, self.actual, self.effective)

    def test_public_mode_is_explicit_and_never_ignores_a_visible_bypass(self):
        hidden = copy.deepcopy(self.actual)
        hidden.pop('bypass_actors')
        with self.assertRaises(ValueError):
            policy.verify(self.config, hidden, self.effective)
        policy.verify(self.config, hidden, self.effective, public=True)
        changed = copy.deepcopy(self.actual)
        changed['bypass_actors'] = [{'actor_type': 'RepositoryRole', 'actor_id': 5}]
        with self.assertRaises(ValueError):
            policy.verify(self.config, changed, self.effective, public=True)

    def test_missing_check_wrong_provider_and_weak_approvals_fail(self):
        mutations = [lambda x: x['rules'][3]['parameters']['required_status_checks'].pop(),
                     lambda x: x['rules'][3]['parameters']['required_status_checks'][0].update(integration_id=999),
                     lambda x: x['rules'][2]['parameters'].update(required_approving_review_count=0),
                     lambda x: x['rules'][3]['parameters'].update(strict_required_status_checks_policy=False),
                     lambda x: x.update(enforcement='disabled'),
                     lambda x: x.update(bypass_actors=[{'actor_type': 'RepositoryRole', 'actor_id': 5}]),
                     lambda x: x['conditions']['ref_name']['include'].remove('refs/heads/main')]
        for mutation in mutations:
            with self.subTest(mutation=mutations.index(mutation)):
                changed = copy.deepcopy(self.actual)
                mutation(changed)
                with self.assertRaises(ValueError):
                    policy.verify(self.config, changed, self.effective)

    def test_a_matching_config_is_insufficient_when_it_does_not_apply_to_both_branches(self):
        for branch in ('dev', 'main'):
            changed = copy.deepcopy(self.effective)
            changed[branch] = []
            with self.subTest(branch=branch), self.assertRaises(ValueError):
                policy.verify(self.config, self.actual, changed)

    def test_default_verification_never_writes_to_github(self):
        with patch.object(policy, 'github', side_effect=[[
            {'name': self.config['name'], 'id': 42}], self.actual, self.effective['dev'], self.effective['main']]) as api:
            policy.run('example/repo', self.config)
            self.assertEqual(len(api.call_args_list), 4)
            for call in api.call_args_list:
                self.assertEqual(len(call.args), 1, 'Default policy verification must only perform GET requests')

    def test_missing_policy_does_not_get_created_without_apply(self):
        with patch.object(policy, 'github', return_value=[]) as api, self.assertRaises(ValueError):
            policy.run('example/repo', self.config)
        api.assert_called_once()


if __name__ == '__main__':
    unittest.main()
