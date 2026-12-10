# RayVolt

> Valdren Works gets e-scooters for its workers and guards without owning a fleet: RayVolt supplies, maintains and runs them.

## Project abstract

RayVolt is an e-scooter service for Valdren Works, a fictional industrial complex so large that walking between
departments wastes time. Valdren Works does not want to own or maintain a fleet, so it hires RayVolt, a fictional
operator, under a contract with agreed service levels (SLAs). RayVolt supplies the scooters and takes care of
maintenance, battery management and moving scooters between hubs.

Workers find scooters at hubs next to departments and gates, book one or start a trip right away, and end the trip
at a hub. Security guards use them for their patrol rounds and get priority when scooters are short. Valdren Works sets
the rules of use, such as how many scooters each department may book per shift, speed limits near hazard areas and
which workers may use which scooter types, and follows the service through KPIs and SLA compliance. Contractors and
visitors pay a deposit, and anyone who goes over the allowed time or damages a scooter is charged.

**Concretization:** service pool (client: the company that owns the industrial complex; usage: work trips and
security patrols between hubs inside the complex).

## Running locally

```
docker compose up --build
```

The app opens at <http://localhost:3000> and asks for a login. No accounts are stored in the repository: set these
variables in `.env` (never committed) before the first start, and the backend creates that admin account once.

| Variable | What |
|---|---|
| `RAYVOLT_ADMIN_EMAIL` | Email of the first admin account |
| `RAYVOLT_ADMIN_PASSWORD` | Its password |
| `RAYVOLT_JWT_SECRET` | Key that signs login tokens: `openssl rand -base64 32`. Without it, a random key is used and everyone must log in again after a restart |

## Project team

| Name | Student no. | Role |
|---|---|---|
| Samuel Ramos | 124955 | Team Coordinator |
| Francisco Santos | 126255 | Product Owner |
| Kelvin Loforte | 121420 | QA Engineer |
| Mario Santos | 127560 | DevOps Master |

Every member is also a developer.

## Project bookmarks

| What | Link |
|---|---|
| Jira backlog | <https://ua-team-e2msb3m6.atlassian.net/jira/software/projects/PT/boards/2/backlog> |
| Related repositories | none |
| API documentation | Swagger UI: `/api/docs` (backend) |
| Static analysis dashboard | not available yet |
| Observability dashboard | Grafana: <http://deti-tqs-15.ua.pt:3000/grafana/d/rayvolt-slos/rayvolt-slos> (UA network) |
| Deployed application | not available yet |

### Sandbox deposits (PT-55)

Contractors and visitors see the deposit before starting on Find your ride. The
sandbox holds EUR 20 by default (configurable in Rules); a failed hold leaves no
trip, debit or unlock request. Workers and security guards never acquire a hold.

Ending a trip settles the hold in the same database transaction as its end and
charges. A correct end returns it in full. Overtime, outside-hub and configured
damage charges are captured up to the held amount, and the remainder is returned.
Charges above the hold remain recorded on the trip; this sandbox does not debit
additional funds. As in the trip-end flow, telemetry `fault` temporarily represents
reported damage; no new damage detection or speeding detection is introduced.
Repeated or concurrent end requests cannot settle the same trip twice. If
settlement fails, the trip end rolls back and no physical lock request is sent.

PT-55 is covered by `features/trips/deposit.feature` (`DepositAcceptanceIT`,
PostgreSQL), `DepositServiceTest`, `TripServiceTest`, `DepositSettlementTest` and
`DepositJourneyIT` (Playwright with real login). Xray links are defined in
`scripts/xray-deposit-requirements.json`.
