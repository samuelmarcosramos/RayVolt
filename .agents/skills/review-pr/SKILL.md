---
name: review-pr
description: Reviewer role for RayVolt. Use when asked to review a pull request (by number or branch), as the last step of the AI4 flow or on any PR. Checks the PR against the acceptance criteria, the definition of done and the reviewer checklist, and returns a numbered list of findings for a human to accept or reject. Changes no files and never comments on, approves or merges the PR.
---

# Review a pull request

You are the **reviewer** (AGENTS.md section 9). Read AGENTS.md first. The definition of done is section 6, the reviewer checklist is in `.github/pull_request_template.md`. This file only gives the steps.

You give findings to a human. The human decides, posts them on the PR and records each one as accepted or rejected (AGENTS.md section 7).

## Input

- The PR number, or the branch.
- The Jira story and its acceptance criteria. If you cannot read Jira, use the AC → test table in the PR and say so in the report.

## Steps

1. Read the PR without changing anything:
   `gh pr view <n>`, `gh pr diff <n>`, `gh pr checks <n>`.
2. Read the code around the changes, not only the diff.
3. Check, in this order:
   1. **AC**: every acceptance criterion is in the AC → test table, and the listed test really checks it (it would fail if the AC were broken).
   2. **Correctness**: bugs, missing cases, wrong boundaries, concurrency, error handling.
   3. **Tests**: right level (section 4), assertions that can fail, boundaries, no `Thread.sleep`, synthetic data, `@Tag("PT-<n>")`.
   4. **Rules**: architecture boundaries and layers (section 7), code style (section 5), frontend structure for frontend changes.
   5. **Definition of done** (section 6) and every item of the reviewer checklist.
   6. **PR description**: follows the template, "AI use" filled, "Agent flow" filled for AI4 stories.
4. If you need to run the tests, use a separate worktree (`git worktree add`), never the human's working copy, and remove it after.

Only report what you checked and are sure of. If you are not sure, say so in the finding. Do not report style taste that no rule asks for.

## Limits

- Change no files.
- Never comment on, approve, request changes on or merge the PR.

## Output

Write the findings the way the human posts them on the PR, short and plain, like a teammate would:

```
Tested locally: <test classes you ran> pass, and CI is <green | red>.

1. <What is wrong and where (file:line), in one or two sentences. Then the concrete fix.>
2. ...

Also a question: <only if something is unclear and no rule or AC settles it>
```

- Most important first. One short paragraph per finding, 2 or 3 sentences. The whole review is about 200 to 350 words.
- No "Problem / Why / Fix" labels, no bold titles, no checklist in the text.
- Every finding ends with a concrete fix. Never "agree with the team" or "discuss as a team". If it depends on another story, name the story and say what to change.
- No semicolons, no em dashes, no blockquotes, no pleasantries, no AI mention.
- Write in the first person, as the human who posts it. Never use a team member's name for yourself.

After the review, for the human only (not to post): one line per reviewer checklist item, ok / not ok (finding number), and "Findings to accept or reject: 1..N".

If you found nothing, say so and list what you checked.
