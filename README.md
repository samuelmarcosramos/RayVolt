# RayVolt

[![CI](https://github.com/samuelmarcosramos/RayVolt/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/samuelmarcosramos/RayVolt/actions/workflows/ci.yml)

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
| Deployed application | Production: <http://deti-tqs-15.ua.pt:3000>, staging: <http://deti-tqs-15.ua.pt:3001> (UA network) |
| API documentation | Swagger UI: <http://deti-tqs-15.ua.pt:3000/api/docs> (UA network) |
| Static analysis dashboard | SonarCloud: <https://sonarcloud.io/project/overview?id=samuelmarcosramos_RayVolt> |
| Observability dashboard | Grafana: <http://deti-tqs-15.ua.pt:3000/grafana/d/rayvolt-slos/rayvolt-slos>, Jaeger: <http://deti-tqs-15.ua.pt:3000/jaeger/> (UA network) |
| Jira backlog | <https://ua-team-e2msb3m6.atlassian.net/jira/software/projects/PT/boards/2/backlog> |
| Jira quality dashboard (Xray) | <https://ua-team-e2msb3m6.atlassian.net/jira/dashboards/10001> |
| CI/CD pipeline | GitHub Actions: <https://github.com/samuelmarcosramos/RayVolt/actions/workflows/ci.yml> |
| Reports and presentation | [Product Specification](docs/RayVolt-Product-Specification.pdf), [QA Manual](docs/RayVolt-Quality-Manual.pdf), [Presentation](docs/RayVolt-TQS-2026-27-presentation.pdf) |
| Related repositories | none |
