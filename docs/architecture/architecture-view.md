# Architecture snapshot — PT-1742

Reference implementation: `dev` at `ee5ad83` (2026-12-14). These sections describe the implemented system. Pricing and monthly billing (#127–128), speed zones (#125–126) and other unmerged changes must be reconciled with this view when merged. This update does not mark those features as delivered.

## 3.1 Conceptual model

RayVolt manages a fleet for one industrial client, Valdren Works. The UML model describes business concepts, their attributes and associations. It deliberately omits storage keys, SQL column types and persistence annotations. The sources and full-resolution figures are retained beside this document for review and future updates.

![Figure 3.1 — Domain concepts, attributes and associations](domain-model.png)

UserAccount expresses access to the application. Role is one of USER, OPERATOR, TECHNICIAN, CLIENT_MANAGER or ADMIN. An optional RiderProfile gives a USER its riding category: WORKER, SECURITY_GUARD, CONTRACTOR or VISITOR. Account validity and rider eligibility are separate from the authorization role. The diagram's /active property is derived from the account end date, rather than a stored flag.

A Hub has a name, capacity and optional geographic position. A Scooter has an assigned hub, type and lifecycle state. Its latest TelemetrySnapshot contains the reading and receipt times, battery, lock and fault flags, position, speed and odometer. StateChangeEvent retains each accepted lifecycle transition with its time and cause. Available inventory is not necessarily bookable: the service also checks telemetry, faults, battery and the rider's policy.

A Reservation is a temporary claim on one scooter. At most one active reservation or trip is accepted for a rider, and only the owner may use a reserved scooter. A Trip records its rider and scooter, origin hub, start odometer and time, unlock confirmation, eventual cancellation or end, distance and charges. Its destination hub is optional because a ride may end outside a hub. Reservation is implemented by TripBooking, CategoryPolicy by TripPolicy, and TelemetrySnapshot by ScooterState.

CategoryPolicy controls the allowed hours, time zone, maximum duration and scooter types for each riding category. TripRuleRevision captures global thresholds, grace time, penalty rates and the deposit amount together with the author and time of the change. A new trip retains the current TripRules revision. Existing trips keep that revision, and legacy trips use their original captured fee fields when they have no revision reference.

A MaintenanceTicket concerns one scooter and may have an assigned technician. It records type, priority, description, state, SLA deadline and closure details. A rider's damage report also retains the originating Trip and a pending, confirmed or rejected damage decision. This link identifies the charged rider. An operator-created ticket must not charge a scooter's last rider.

SandboxAccount and DepositHold model fictitious funds for eligible external riders. A hold reserves money and may attach to one persisted trip. Its terminal outcome is either released or captured, with any unused amount returned to the account. DepositSettlement is a value object saved in the trip receipt: held, captured and released amounts. The conceptual associations are implemented through repositories and transactional services, not by exposing database relations to clients.

## 3.3 Special lifecycles

The scooter lifecycle is the state machine implemented by ScooterStatus and ScooterLifecycleService. Registration begins in AVAILABLE. RETIRED is absorbing: it has no permitted outgoing transition, but the record and history remain available for audit. Self-transitions are rejected.

![Figure 3.3 — Scooter lifecycle and service triggers](scooter-lifecycle.png)

The model permits AVAILABLE → RESERVED, IN_USE, MAINTENANCE or RETIRED; RESERVED → AVAILABLE, IN_USE or MAINTENANCE; IN_USE → AVAILABLE or MAINTENANCE; and MAINTENANCE → AVAILABLE or RETIRED. These are allowed state pairs, not authorization to invoke any pair through the operator endpoint. Operators cannot create RESERVED or IN_USE directly: those changes belong to booking and trip services.

A successful booking reserves the scooter. Owner cancellation or expiry releases a reservation if it is still reserved. BookingExpiryJob checks expired bookings at the configured interval, while booking/start operations also enforce ownership and expiry. Maintenance can cancel a reservation and move the scooter to MAINTENANCE. A trip is prepared as IN_USE before its unlock reply arrives. Unlock rejection cancels the prepared trip and releases its hold, returning the scooter to AVAILABLE or MAINTENANCE according to its fault state. A timeout does not assert that the unlock failed: the pending trip remains available for recovery.

At trip end the scooter must be locked and stationary. A fault or an open maintenance ticket routes the scooter to MAINTENANCE instead of AVAILABLE. Closing the final relevant ticket can return a maintained scooter to AVAILABLE; an operator may also release or retire it through the permitted lifecycle operations. Every accepted change records from-state, to-state, timestamp and one of USER, OPERATOR, TICKET, TELEMETRY or SYSTEM. The relevant tests include ScooterLifecycleAcceptanceIT, BookingServiceTest, BookingExpiryJobTest, TripStartTransactionTest and TripEndServiceTest.

## 4.1 Key requirements and constraints

The backend is one deployable application organized by layer. The Java packages under com.rayvolt.backend are controller, service, repository, model and mqtt, supported by config, errors and prometheus. Controllers handle HTTP contracts and delegate to services. Services implement use cases and transaction boundaries. Repositories handle persistence and row locks. The model contains domain state, values and validation. The mqtt package owns the MQTT transport adapter, while prometheus isolates technical-metric queries. Business areas such as trips, fleet, accounts and maintenance share these layers; they are not separate domain-module packages.

Authentication and role authorization protect application endpoints, and rider-category policies constrain booking and trip actions. A caller cannot supply another rider's identity, lifecycle cause, deposit settlement or authoritative charge values. The client calls the REST API and receives live fleet events over SSE. Browser API calls are centralized in frontend/src/api, and endpoint and page access are kept in SecurityConfig and frontend/src/auth/access.ts.

Telemetry arrives independently of HTTP requests. Booking, trip, ticket and sandbox services use database transactions and row-level locking to keep a rider, scooter and deposit consistent when requests overlap. A trip's captured rules and a damage ticket's originating trip prevent later configuration changes or vehicle reuse from changing who is charged. Database state commits before externally visible commands or notifications are published where after-commit hooks are used. Command correlation and timeouts are explicit because an MQTT reply and the database transaction are not a distributed atomic transaction.

The simulator is replaceable through ScooterGateway and the MQTT message contract. Only MqttScooterAdapter handles MQTT in the backend. The payment boundary is PaymentGateway. Its current adapter, DepositService, implements an in-process sandbox using the same transactional database as trips. There is no separate Billing package, external bank connection, card network or payment HTTP call in this implementation. A future real provider would require another adapter and additional failure/compensation handling.

Operational diagnosis uses metrics, dashboards and distributed traces. Prometheus stores metrics, Grafana provisions dashboards and alerts, and Jaeger stores request traces. The Clock abstraction makes policy times, expiry, charges and audit tests deterministic. Only synthetic data and fictitious sandbox money are used in automated tests.

## 4.3 Architecture view

The system is a layered backend monolith with a separate web frontend and telemetry simulator. The following diagram separates logical responsibilities from deployment details. Backend integration ports are implemented by adapters; the local payment sandbox remains inside the backend process. Container versions, VM ports and environment-specific overrides belong to section 4.4 and the Compose files.

### System architecture

![Figure 4.3a — Logical components and integration boundaries](logical-architecture.png)

The web frontend presents the rider, fleet, maintenance, administration and client-manager views. Its HTTP gateway serves the application, forwards API and SSE traffic, and proxies Grafana and Jaeger under /grafana/ and /jaeger/. REST requests carry JWT authentication. The SSE endpoint has its own token handling because the browser EventSource interface cannot supply a bearer header. This does not bypass the backend's endpoint role rules.

The backend's controller layer delegates to application services. Those services apply the model rules and use repository interfaces for application data. ScooterGateway is implemented by MqttScooterAdapter for outbound fleet, hub and command messages. The same adapter handles inbound telemetry, faults and correlated command replies, then calls the appropriate service. PaymentGateway is implemented by DepositService for hold, attach, capture, release and settlement. MetricsGateway is implemented by PrometheusMetricsAdapter, which retrieves the technical SLI history used by TechMetricsService.

The database stores accounts and rider profiles, hubs and scooters, reservations and trips, rule revisions, lifecycle history, maintenance tickets, sandbox balances and holds. The broker routes simulator traffic instead of the backend calling the simulator over HTTP. The simulator consumes hub/fleet configuration and commands and publishes synthetic telemetry, faults and command replies. The browser does not talk directly to the broker or the database.

Prometheus scrapes backend Actuator metrics. Production also provisions one node-exporter/cAdvisor pair for the shared VM, covering its host resources and both stacks' containers. Grafana queries Prometheus for the SLO, operations and infrastructure dashboards, with its dashboards and alerts provisioned from repository files. BusinessEvents counts six successful business operations after commit. Backend and simulator export OTLP/HTTP spans to Jaeger, and MQTT command/reply metadata carries optional W3C trace context. JDBC spans retain query text with placeholders, not bound values or result sets. Jaeger uses bounded in-memory storage, so traces are lost on restart.

### Core-flow interaction

The example is ending an already-started trip for a deposit-required rider without a damage report. The diagram includes the telemetry update, scooter lock, trip-end transaction and charge settlement. The backend lifeline combines application services and its MQTT adapter for readability; the sandbox lifeline is another object in that same process.

![Figure 4.3b — End trip, confirm telemetry and settle the deposit](end-trip-sequence.png)

TripEndService verifies ownership, an active trip and confirmed unlock, sends LOCK through CommandService and ScooterGateway, and waits for the correlated reply and stationary locked telemetry. A delayed or rejected command returns a conflict rather than inventing a successful end. TripService then locks the scooter and trip, checks the reading and hub, and calculates the end time, distance and applicable overtime/no-hub fees from the trip's captured rules.

For an existing hold, PaymentGateway.settle locks the hold and account, captures at most the held amount and releases the remainder. These writes and the trip receipt/lifecycle update commit together. With no hold, the saved settlement is null; this implementation does not invent a separate company-card debit. The receipt exposes the calculated charges and the hold outcome. Fleet notifications and successful-operation counters are published after commit.

A damage report takes a different branch: the service creates a trip-linked repair ticket, routes the scooter to maintenance and retains the hold. A technician's later confirmation checks the fee against that trip's captured damage limit and settles the trip's charges; rejection adds no damage charge and still settles any other trip charges. Settlement is idempotent for the same final amounts and rejects conflicting repeated outcomes. This branch is covered by MaintenanceTicketDamageServiceTest, DepositAcceptanceIT and DepositJourneyIT.

### External integrations

Telemetry simulator. The interface is ScooterGateway plus the broker's JSON message contract. The protocol is MQTT with QoS 1 for application messages, retained hub/fleet configuration and commandId correlation for replies. Topics include rayvolt/hubs, rayvolt/fleet/{id}, and rayvolt/scooters/{id}/telemetry, /events, /commands and /responses. MqttScooterAdapter validates payloads and topic identities, accepts newer telemetry through TelemetryService and notifies CommandService of replies. FleetSyncService republishes the retained fleet view after connection. Replacing the simulator requires keeping this contract, rather than changing the domain services.

Telemetry integration tests. MqttScooterAdapterIT exercises a real MQTT broker, payload rejection, retained fleet synchronization, telemetry and command replies. MqttTracingIT verifies trace propagation and compatibility with replies without tracing. TelemetryServiceTest covers state updates, duplicate/old readings and faults. The simulator pytest suite covers movement, command handling, message contracts and malformed optional trace metadata. TracingIT covers HTTP/database span export and log correlation.

Payment sandbox. The interface is PaymentGateway. The protocol is ordinary in-process Java calls, with persisted EUR amounts and database transactions, not HTTP or a real payment network. DepositService is the adapter and owns the account/hold repository operations. CONTRACTOR and VISITOR riders receive a fictitious sandbox account; the configured deposit is held when a trip is prepared and attached to that trip. Zero or absent deposit amounts require no hold. A successful non-damage end settles the hold; a reported damage retains it for the technician's decision. No real funds leave the system.

Payment integration tests. DepositServiceTest covers amounts, insufficient balance, hold/capture/release and settlement boundaries. TripDepositSettlementTest and MaintenanceTicketDamageServiceTest verify the correct trip-end and damage-decision calls. DepositAcceptanceIT runs the acceptance flow, and DepositJourneyIT exercises the browser journey against the application. TripRulesPersistenceIT checks that a stored rules revision stays associated with its trip. Tests use synthetic riders and fictitious balances rather than a live provider.
