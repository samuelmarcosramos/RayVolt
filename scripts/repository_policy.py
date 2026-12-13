"""Apply or verify the PT-1649 ruleset through the authenticated GitHub CLI."""
import argparse
from datetime import datetime, timezone
import json
from pathlib import Path
import subprocess
import sys

DEFAULT_CONFIG = Path(__file__).resolve().parents[1] / '.github/rulesets/required-ci.json'


def github(endpoint, method='GET', payload=None):
    command = ['gh', 'api', endpoint, '--method', method]
    if payload is not None:
        command += ['--input', '-']
    result = subprocess.run(command, input=None if payload is None else json.dumps(payload),
                            text=True, capture_output=True, check=True)
    return json.loads(result.stdout)


def matches(expected, actual):
    if isinstance(expected, dict):
        return isinstance(actual, dict) and all(key in actual and matches(value, actual[key])
                                              for key, value in expected.items())
    if isinstance(expected, list):
        return isinstance(actual, list) and len(expected) == len(actual) and all(
            any(matches(value, candidate) for candidate in actual) for value in expected)
    return expected == actual


def verify(config, actual, effective, public=False):
    expected = dict(config)
    if public and 'bypass_actors' not in actual:
        expected.pop('bypass_actors')
    if not matches(expected, actual):
        raise ValueError('Live ruleset differs from the version-controlled policy')
    for branch in ('dev', 'main'):
        rules = [rule for rule in effective[branch] if rule.get('ruleset_id') == actual['id']]
        if not matches(config['rules'], rules):
            raise ValueError(f'The required policy is not effective on {branch}')


def run(repo, config, apply=False, evidence=None, public=False):
    base = f'repos/{repo}'
    rulesets = github(f'{base}/rulesets?per_page=100')
    if len(rulesets) == 100:
        raise ValueError('Ruleset listing requires pagination; refusing an incomplete policy check')
    found = [rule for rule in rulesets if rule['name'] == config['name']]
    if len(found) > 1:
        raise ValueError('Multiple rulesets have the expected name; refusing an ambiguous update')
    if apply:
        path = f'{base}/rulesets' + (f"/{found[0]['id']}" if found else '')
        actual = github(path, 'PUT' if found else 'POST', config)
    elif found:
        actual = github(f"{base}/rulesets/{found[0]['id']}")
    else:
        raise ValueError('Required ruleset is missing')
    effective = {branch: github(f'{base}/rules/branches/{branch}') for branch in ('dev', 'main')}
    verify(config, actual, effective, public)
    if evidence:
        evidence.mkdir(parents=True, exist_ok=True)
        for name, value in [('ruleset.json', actual), ('effective-dev.json', effective['dev']),
                            ('effective-main.json', effective['main'])]:
            (evidence / name).write_text(json.dumps(value, indent=2) + '\n')
        (evidence / 'verification.json').write_text(json.dumps({
            'repository': repo, 'ruleset_id': actual['id'], 'verified_at': datetime.now(timezone.utc).isoformat(),
            'branches': ['dev', 'main'], 'result': 'pass',
            'bypass_list_verified': 'bypass_actors' in actual,
        }, indent=2) + '\n')
    if 'bypass_actors' not in actual:
        print('PT-1649: public rules verified; the hidden bypass list requires administrative verification')
    print(f"PT-1649: required CI and one approval enforced on dev/main (ruleset {actual['id']})")


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--repo', default='samuelmarcosramos/RayVolt')
    parser.add_argument('--config', type=Path, default=DEFAULT_CONFIG)
    parser.add_argument('--public', action='store_true', help='Allow GitHub to omit its private bypass list; verify all visible rules')
    parser.add_argument('--apply', action='store_true', help='Create/update only this named ruleset; requires repository administration')
    parser.add_argument('--evidence', type=Path)
    args = parser.parse_args()
    try:
        run(args.repo, json.loads(args.config.read_text()), args.apply, args.evidence, args.public)
    except (ValueError, OSError, subprocess.CalledProcessError) as error:
        print(f'PT-1649: {error}', file=sys.stderr)
        if isinstance(error, subprocess.CalledProcessError):
            print(error.stderr, file=sys.stderr)
        raise SystemExit(1) from error
