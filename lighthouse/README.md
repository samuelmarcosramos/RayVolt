# Lighthouse accessibility audit

`audit.mjs` runs Lighthouse 13.5.0 (desktop preset, accessibility only) on every page, logged in with the role that sees it.
Puppeteer drives Chrome: it logs in through the login form and clicks to the screens that have no URL.

| Report | Pages and screens |
|---|---|
| `logged-out` | Login |
| `rider` | Home, Find a scooter, Trips |
| `operator` | Fleet dashboard, Fleet map view (click Map), Hubs, Add hub form (click Add hub), Revenue |
| `technician` | Technician tickets |
| `client-manager` | Rules, Business KPIs, Billing |
| `admin` | Metrics, Accounts, Pricing |

Before anything else the script reads every page path in `frontend/src/auth/access.ts` and stops with an error if a page is in none of the flows,
so a new page cannot skip the audit.

Before the audit the script logs in as the admin and uses one fixed account per role (`lighthouse-<role>@rayvolt.test`, password = admin password + `-lighthouse`):
USER (WORKER), OPERATOR, TECHNICIAN and CLIENT_MANAGER. An account is only created when its login fails, so runs against staging do not pile up accounts.
It adds 8 scooters to the seeded hubs when the fleet is empty, so the pages have content.

After each page loads the script checks it is on the page it asked for (not sent back to login or shown the no access message),
and after each click it waits for the new screen (the map, the hub form) before the snapshot.
Any page below `MIN_SCORE` (default 90, the score is compared before rounding) makes the script exit with code 1, which fails the job.
A `MIN_SCORE` that is not a number from 0 to 100 stops the script.
Each report is an HTML Lighthouse flow report in `reports/`, `reports/scores.md` has the score table.

Lighthouse can't check focus order, focus traps or visible focus. Those are checked by hand with the keyboard.

## CI

Job `lighthouse` in `.github/workflows/ci.yml`, on every PR and push: starts the whole system with `docker compose up --build`
(empty database, CI-only admin), audits it with the runner's Chrome, adds the score table to the run summary and uploads
`reports/` as the artifact `lighthouse-reports`. The deploy jobs wait for it.

Job `lighthouse-staging`, on every push to `dev` after `deploy-staging`, on the VM runner: runs the same script against staging
(`BASE_URL=http://localhost:3001`, staging admin from the VM `.env`) inside the `ghcr.io/puppeteer/puppeteer:24.43.1` image,
because the VM has no Node or Chrome. Same minimum score, scores in the run summary, artifact `lighthouse-staging-reports`.

## Run locally (from the repository root)

    export RAYVOLT_ADMIN_EMAIL=admin@rayvolt.test RAYVOLT_ADMIN_PASSWORD=change-me-locally
    docker compose up -d --build
    cd lighthouse && npm ci
    node audit.mjs

`BASE_URL` (default `http://localhost:3000`), `MIN_SCORE`, `OUT_DIR` (default `reports`) and `PUPPETEER_EXECUTABLE_PATH`
(an installed Chrome, e.g. `/usr/bin/google-chrome`) can be set as environment variables.
The admin account is only created on the first start of an empty database.
