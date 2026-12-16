# AI log

Data for the analysis of AI use in the QA Manual (section 6.6). It is read from the "AI use" section of every pull request merged into `dev` up to 2026-12-15. Dependabot pull requests are left out.

The "AI use" section became part of the pull request template on 30 November (#56). Older pull requests are marked "not recorded", which does not mean that no AI was used.

## Summary

| Iteration | PRs with AI use / all PRs | Findings accepted / rejected | AI4 stories |
|---|---|---|---|
| iter1 | 0 / 7 | 0 / 0 | 0 |
| iter2 | 0 / 17 | 0 / 0 | 0 |
| iter3 | 13 / 18 | 0 / 1 | 0 |
| iter4 | 18 / 18 | 14 / 2 | 2 |
| iter5 (so far) | 9 / 9 | 0 / 0 | 0 |
| **Total** | **40 / 69** | **14 / 3** | **2** |

Since the section became required, 40 of 41 merged pull requests record AI use.

Pull requests by tool: Claude Code 28, OpenAI Codex 8, GitHub Copilot 4.

Findings are the numbers written in each pull request, and they do not all come from an AI reviewer:

- AI reviewer (`review-pr` skill, #86 and #89): 8 accepted, 0 rejected.
- Points raised in a teammate's review (#85 and #94): 6 accepted, 2 rejected.
- A proposal by the AI while building (#64): 1 rejected.

Teammate reviews that the pull requests list apart from this number (#90, #103, #116, #117) are not in the totals.

## Rework traced to AI

| Fix | Fixes | What was wrong |
|---|---|---|
| [#85](https://github.com/samuelmarcosramos/RayVolt/pull/85) | #87 (Claude Code) | A simulator test written with the LOCK change failed at random |
| [#101](https://github.com/samuelmarcosramos/RayVolt/pull/101) | #67 (Claude Code) | The metrics were open to the admin only, the client manager got 403 |
| [#115](https://github.com/samuelmarcosramos/RayVolt/pull/115) | #58 (OpenAI Codex) | Nothing created the sandbox account, so contractors and visitors could not start a trip |
| [#119](https://github.com/samuelmarcosramos/RayVolt/pull/119) | #86 (Claude Code) | The damage checkbox had the browser's default look, against the frontend rules |

Rework inside the AI4 pull requests, before the merge:

- #86: an empty JSON body returned 400 (found by the test author), and a failed end cleared the damage report (found by the AI reviewer).
- #89: four findings of the AI reviewer were fixed. One of them, the rounding of "At risk", was reverted after a teammate's review because it did not match the acceptance criterion.

## Pull requests

| PR | Jira | Iteration | Tool | What AI did | Findings accepted / rejected | AI4 |
|---|---|---|---|---|---|---|
| [#3](https://github.com/samuelmarcosramos/RayVolt/pull/3) | PT-74 | iter1 | not recorded | - | - |  |
| [#4](https://github.com/samuelmarcosramos/RayVolt/pull/4) | PT-94 | iter1 | not recorded | - | - |  |
| [#5](https://github.com/samuelmarcosramos/RayVolt/pull/5) | PT-97 | iter1 | not recorded | - | - |  |
| [#6](https://github.com/samuelmarcosramos/RayVolt/pull/6) | PT-96 | iter1 | not recorded | - | - |  |
| [#7](https://github.com/samuelmarcosramos/RayVolt/pull/7) | PT-99 | iter1 | not recorded | - | - |  |
| [#8](https://github.com/samuelmarcosramos/RayVolt/pull/8) | PT-76 | iter1 | not recorded | - | - |  |
| [#9](https://github.com/samuelmarcosramos/RayVolt/pull/9) | PT-98 | iter1 | not recorded | - | - |  |
| [#11](https://github.com/samuelmarcosramos/RayVolt/pull/11) | PT-103 | iter2 | not recorded | - | - |  |
| [#12](https://github.com/samuelmarcosramos/RayVolt/pull/12) | PT-108 | iter2 | not recorded | - | - |  |
| [#13](https://github.com/samuelmarcosramos/RayVolt/pull/13) | PT-32 | iter2 | not recorded | - | - |  |
| [#14](https://github.com/samuelmarcosramos/RayVolt/pull/14) | PT-44 | iter2 | not recorded | - | - |  |
| [#15](https://github.com/samuelmarcosramos/RayVolt/pull/15) | PT-110 | iter2 | not recorded | - | - |  |
| [#16](https://github.com/samuelmarcosramos/RayVolt/pull/16) | PT-112 | iter2 | not recorded | - | - |  |
| [#18](https://github.com/samuelmarcosramos/RayVolt/pull/18) | PT-46 | iter2 | not recorded | - | - |  |
| [#19](https://github.com/samuelmarcosramos/RayVolt/pull/19) | PT-109 | iter2 | not recorded | - | - |  |
| [#20](https://github.com/samuelmarcosramos/RayVolt/pull/20) | PT-114 | iter2 | not recorded | - | - |  |
| [#21](https://github.com/samuelmarcosramos/RayVolt/pull/21) | PT-34 | iter2 | not recorded | - | - |  |
| [#22](https://github.com/samuelmarcosramos/RayVolt/pull/22) | PT-46 | iter2 | not recorded | - | - |  |
| [#25](https://github.com/samuelmarcosramos/RayVolt/pull/25) | PT-82 | iter2 | not recorded | - | - |  |
| [#26](https://github.com/samuelmarcosramos/RayVolt/pull/26) | PT-33 | iter2 | not recorded | - | - |  |
| [#27](https://github.com/samuelmarcosramos/RayVolt/pull/27) | PT-81 | iter2 | not recorded | - | - |  |
| [#28](https://github.com/samuelmarcosramos/RayVolt/pull/28) | PT-86 | iter2 | not recorded | - | - |  |
| [#29](https://github.com/samuelmarcosramos/RayVolt/pull/29) | PT-107 | iter2 | not recorded | - | - |  |
| [#30](https://github.com/samuelmarcosramos/RayVolt/pull/30) | PT-14 | iter2 | not recorded | - | - |  |
| [#49](https://github.com/samuelmarcosramos/RayVolt/pull/49) | PT-404 | iter3 | not recorded | - | - |  |
| [#56](https://github.com/samuelmarcosramos/RayVolt/pull/56) | PT-421 | iter3 | Claude Code | docs, skills | 0 / 0 |  |
| [#57](https://github.com/samuelmarcosramos/RayVolt/pull/57) | PT-17 | iter3 | not recorded | - | - |  |
| [#58](https://github.com/samuelmarcosramos/RayVolt/pull/58) | PT-16 | iter3 | OpenAI Codex | code, tests, docs | in the review threads |  |
| [#59](https://github.com/samuelmarcosramos/RayVolt/pull/59) | PT-15 | iter3 | not recorded | - | - |  |
| [#60](https://github.com/samuelmarcosramos/RayVolt/pull/60) | PT-36 | iter3 | not recorded | - | - |  |
| [#61](https://github.com/samuelmarcosramos/RayVolt/pull/61) | PT-426 | iter3 | Claude Code | code, tests, docs | 0 / 0 |  |
| [#62](https://github.com/samuelmarcosramos/RayVolt/pull/62) | PT-17 | iter3 | OpenAI Codex | code, tests, docs | in the review threads |  |
| [#63](https://github.com/samuelmarcosramos/RayVolt/pull/63) | PT-107 | iter3 | not recorded | - | - |  |
| [#64](https://github.com/samuelmarcosramos/RayVolt/pull/64) | PT-79 | iter3 | Claude Code | CI/CD, VM setup | 0 / 1 |  |
| [#65](https://github.com/samuelmarcosramos/RayVolt/pull/65) | PT-9 | iter3 | Claude Code (Claude Opus 5.5) | code, tests, docs | 0 / 0 |  |
| [#66](https://github.com/samuelmarcosramos/RayVolt/pull/66) | PT-10 | iter3 | Claude Code (Claude Opus 5.5) | code, tests | 0 / 0 |  |
| [#67](https://github.com/samuelmarcosramos/RayVolt/pull/67) | PT-24 | iter3 | Claude Code (Claude Opus 5.5) | code, tests | 0 / 0 |  |
| [#68](https://github.com/samuelmarcosramos/RayVolt/pull/68) | PT-563 | iter3 | Claude Code | code, tests, docs | 0 / 0 |  |
| [#69](https://github.com/samuelmarcosramos/RayVolt/pull/69) | PT-38 | iter3 | GitHub Copilot | code, tests | no AI review |  |
| [#70](https://github.com/samuelmarcosramos/RayVolt/pull/70) | PT-54 | iter3 | Claude Code | code, tests, docs | 0 / 0 |  |
| [#71](https://github.com/samuelmarcosramos/RayVolt/pull/71) | PT-79 | iter3 | Claude Code | tests | 0 / 0 |  |
| [#72](https://github.com/samuelmarcosramos/RayVolt/pull/72) | PT-41 | iter4 | GitHub Copilot | code, tests (review fixes) | no AI review |  |
| [#73](https://github.com/samuelmarcosramos/RayVolt/pull/73) | PT-39 | iter4 | GitHub Copilot | code, tests | no AI review |  |
| [#74](https://github.com/samuelmarcosramos/RayVolt/pull/74) | PT-40 | iter4 | GitHub Copilot | code, tests | no AI review |  |
| [#75](https://github.com/samuelmarcosramos/RayVolt/pull/75) | PT-426 | iter3 | Claude Code | tests | 0 / 0 |  |
| [#84](https://github.com/samuelmarcosramos/RayVolt/pull/84) | PT-85 | iter4 | Claude Code | load test, CI, docs (adapted from a team member's earlier project) | 0 / 0 |  |
| [#85](https://github.com/samuelmarcosramos/RayVolt/pull/85) | PT-87 | iter4 | Claude Code | accessibility audit, CI, docs (adapted from a team member's earlier project) | 5 / 2 |  |
| [#86](https://github.com/samuelmarcosramos/RayVolt/pull/86) | PT-37 | iter4 | Claude Code (Claude Opus 5.5) | code, tests, AI review | 4 / 0 | yes |
| [#87](https://github.com/samuelmarcosramos/RayVolt/pull/87) | PT-17 | iter4 | Claude Code (Claude Opus 5.5) | code, tests | 0 / 0 |  |
| [#88](https://github.com/samuelmarcosramos/RayVolt/pull/88) | PT-1164 | iter4 | Claude Code (Claude Opus 5.5) | code, tests | 0 / 0 |  |
| [#89](https://github.com/samuelmarcosramos/RayVolt/pull/89) | PT-43 | iter4 | Claude Code (Claude Opus 5.5) | Gherkin wording, code, tests, AI review | 4 / 0 | yes |
| [#90](https://github.com/samuelmarcosramos/RayVolt/pull/90) | PT-52 | iter4 | OpenAI Codex | code, tests, docs | 0 / 0 |  |
| [#91](https://github.com/samuelmarcosramos/RayVolt/pull/91) | PT-11 | iter4 | Claude Code | code, Gherkin, tests, docs | 0 / 0 |  |
| [#92](https://github.com/samuelmarcosramos/RayVolt/pull/92) | PT-49 | iter4 | Claude Code | code, Gherkin, tests, docs | 0 / 0 |  |
| [#93](https://github.com/samuelmarcosramos/RayVolt/pull/93) | PT-50 | iter4 | Claude Code | code, Gherkin, tests, docs | 0 / 0 |  |
| [#94](https://github.com/samuelmarcosramos/RayVolt/pull/94) | PT-59 | iter4 | Claude Code | code, tests | 1 / 0 |  |
| [#95](https://github.com/samuelmarcosramos/RayVolt/pull/95) | PT-57 | iter4 | OpenAI Codex | code, tests, docs | 0 / 0 |  |
| [#96](https://github.com/samuelmarcosramos/RayVolt/pull/96) | PT-55 | iter4 | OpenAI Codex | code, tests, docs | 0 / 0 |  |
| [#97](https://github.com/samuelmarcosramos/RayVolt/pull/97) | PT-58 | iter4 | OpenAI Codex | code, tests, docs | 0 / 0 |  |
| [#99](https://github.com/samuelmarcosramos/RayVolt/pull/99) | PT-1067 | iter4 | Claude Code | CI, Jira Test Plan, docs | 0 / 0 |  |
| [#101](https://github.com/samuelmarcosramos/RayVolt/pull/101) | PT-54 | iter5 | Claude Code | code, tests | 0 / 0 |  |
| [#103](https://github.com/samuelmarcosramos/RayVolt/pull/103) | PT-1645 | iter5 | Claude Code | CI/CD | 0 / 0 |  |
| [#115](https://github.com/samuelmarcosramos/RayVolt/pull/115) | PT-55 | iter5 | OpenAI Codex | code, tests, docs | 0 / 0 |  |
| [#116](https://github.com/samuelmarcosramos/RayVolt/pull/116) | PT-1646 | iter5 | Claude Code | code, tests, dashboards | 0 / 0 |  |
| [#117](https://github.com/samuelmarcosramos/RayVolt/pull/117) | PT-1647 | iter5 | Claude Code | code, tests, docs | 0 / 0 |  |
| [#119](https://github.com/samuelmarcosramos/RayVolt/pull/119) | PT-37 | iter5 | Claude Code | code (CSS) | 0 / 0 |  |
| [#120](https://github.com/samuelmarcosramos/RayVolt/pull/120) | PT-1164 | iter5 | Claude Code | code, tests | 0 / 0 |  |
| [#121](https://github.com/samuelmarcosramos/RayVolt/pull/121) | PT-51 | iter5 | Claude Code | code, Gherkin, tests | 0 / 0 |  |
| [#122](https://github.com/samuelmarcosramos/RayVolt/pull/122) | PT-32 | iter5 | OpenAI Codex | code, tests, docs | 0 / 0 |  |
