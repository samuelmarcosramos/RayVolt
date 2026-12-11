# k6 SLO test

`slo.js` checks the three SLOs (QA Manual / Product Specification):

| SLO | k6 threshold |
|---|---|
| API latency p95 <= 500 ms | `http_req_duration{slo:api}`: `p(95)<=500` |
| Server errors < 1% | `server_errors` (5xx answers): `rate<0.01` |
| Telemetry lag p95 <= 5 s | `telemetry_lag_p95_seconds`: `max<=5`, read from `GET /api/metrics/tech` at the end of the run |

Workload: 10 requests/s for 5 minutes (`constant-arrival-rate`), spread over the operator's fleet calls
(`/api/scooters`, `/api/scooters/state`, `/api/hubs`) and the rider's `/api/scooters/available`.
Telemetry comes from the simulator that runs next to the app during the test.
`checks{slo:api}` must stay above 99% so a script that only gets 401/403 also fails.

`setup()` logs in as the admin and then as two fixed accounts, `k6-operator@rayvolt.test` (OPERATOR) and `k6-user@rayvolt.test` (USER, WORKER).
They use the admin password followed by `-k6-load` (accounts need at least 8 characters, the admin password may be shorter) and have no end date. The first run on a database creates them, later runs reuse them.

A broken threshold makes k6 exit with code 99, which fails the job.

## CI

Job `load-test-staging` in `.github/workflows/ci.yml`: on every push to `dev`, after `deploy-staging`, on the VM runner.
It passes only `RAYVOLT_ADMIN_EMAIL` and `RAYVOLT_ADMIN_PASSWORD` from `~/rayvolt/staging/.env` to k6 and targets `http://localhost:3001`.
The HTML report and the summary are in the run's artifact `k6-staging-report`.

## Run locally (from the repository root)

    export RAYVOLT_ADMIN_EMAIL=admin@rayvolt.test RAYVOLT_ADMIN_PASSWORD=change-me-locally
    docker compose up -d --build
    docker run --rm --network host -v "$PWD/load-test:/scripts:ro" \
      -e RAYVOLT_ADMIN_EMAIL -e RAYVOLT_ADMIN_PASSWORD -e DURATION=1m \
      grafana/k6:2.3.0 run /scripts/slo.js

`BASE_URL` (default `http://localhost:3000`), `RATE` (requests/s, default 10) and `DURATION` (default `5m`) can be changed with `-e`.
The admin account is only created on the first start of an empty database.
