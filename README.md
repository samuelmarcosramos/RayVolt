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

### Trip history (PT-57)

Riders can open **Trips** to view their completed trips, newest first, with saved extra minutes and overtime charges. The history is private to the signed-in rider and paginated in groups of 20. Overtime is charged per started minute after the maximum trip time plus the five-minute grace period; ending inside or exactly at the end of grace has no overtime charge.

### Outside-hub charge (PT-58)

Trips shows each saved outside-hub charge alongside overtime. A stationary trip ending outside a hub is charged EUR 5; ending at a hub has no outside-hub charge. Telemetry position status takes precedence over a stale last-hub ID. The operator's Fleet dashboard keeps showing Outside hub after completion, including after reload. Moving telemetry cannot end a trip.
