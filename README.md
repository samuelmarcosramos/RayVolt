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
| Observability dashboard | not available yet |
| Deployed application | not available yet |

### Trip rules (PT-52)

The **Rules** page (`/rules`) configures the minimum starting battery, grace period,
EUR overtime rate per minute, no-hub fee, damage fee, speeding fee and deposit.
Defaults are 10%, 5 minutes, EUR 0.50/minute, EUR 5, EUR 0, EUR 2 and EUR 20.
The story does not specify overtime or damage defaults; the existing overtime
rate is retained and damage starts at zero until configured.

- `GET /api/rules`: current revision (`id`, `values`, `changedBy`, `changedAt`).
- `PUT /api/rules`: accepts the seven fields in `values` as a flat JSON object.
  Requires an authenticated servlet principal with role `CLIENT_MANAGER`.
- `GET /api/rules/history`: every revision, newest first; requires the same role.

Battery accepts integers from 0 to 100 inclusive. Grace accepts non-negative
integer minutes. Amounts accept EUR cents from 0 to 9,999,999,999.99 inclusive.
Missing, invalid or negative values return 400; missing authentication returns
401 and a missing manager role returns 403. The server supplies the audit author
and timestamp. The Users/authentication module must supply the principal and role;
there is no client-supplied identity override or development login.

Every new trip references its immutable rule revision. Existing trips retain
their original pricing and grace period, including trips created before migration
V11. Category access hours, scooter types and maximum trip duration still apply.
Deposit eligibility remains category-based; a zero deposit disables the hold.
Damage and speeding amounts are captured for future penalty processing; this
story does not introduce detection or charging for those events.

PT-52 checks: `RuleValuesTest`, `RulesControllerTest`, `TripRulesServiceTest`,
`TripRulesSnapshotTest`, the PT-52 cases in `TripStartTransactionTest` and
`DepositServiceTest`, PostgreSQL `TripRulesPersistenceIT`, and browser
`RulesPageIT`. Run `./mvnw verify` for PostgreSQL integration checks, then build
the frontend and run `./mvnw -Pe2e verify` for browser journeys.
