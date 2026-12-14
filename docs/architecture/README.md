# Product Specification architecture — PT-1742

The updated report is [Product Specs report.docx](../TQS26-%20Product%20Specs%20report.docx). These sources replace sections 3.1, 3.3, 4.1 and 4.3. [architecture-view.pdf](architecture-view.pdf) is a review export of those excerpts, while the DOCX retains the complete report. The editable prose is [architecture-view.md](architecture-view.md).

The baseline is `dev` at `ee5ad83`, inspected on 2026-12-14. Pending pricing/billing and speed-zone PRs are identified in the snapshot paragraph, rather than presented as deployed functionality. Other sections of the report remain drafts outside PT-1742's scope.

## Figures

| Report section | Editable UML | Preview / vector image |
|---|---|---|
| 3.1 Conceptual model | [domain-model.puml](domain-model.puml) | [PNG](domain-model.png) / [SVG](domain-model.svg) |
| 3.3 Special lifecycles | [scooter-lifecycle.puml](scooter-lifecycle.puml) | [PNG](scooter-lifecycle.png) / [SVG](scooter-lifecycle.svg) |
| 4.3 System architecture | [logical-architecture.puml](logical-architecture.puml) | [PNG](logical-architecture.png) / [SVG](logical-architecture.svg) |
| 4.3 Core-flow interaction | [end-trip-sequence.puml](end-trip-sequence.puml) | [PNG](end-trip-sequence.png) / [SVG](end-trip-sequence.svg) |

Figure pages use landscape A3 foldouts, with A4 body text, to keep UML labels legible rather than shrinking dense diagrams to a portrait page. The full-resolution SVGs are also available for zoom and reuse. Word is set to refresh fields and the table of contents when opened.

## Rebuild and validate

From the repository root:

```sh
python3 docs/architecture/render_diagrams.py
python3 docs/architecture/build_spec.py
python3 docs/architecture/validate.py
```

Rendering uses Docker and PlantUML 1.2026.10 with Graphviz, pinned by image digest in the rendering script. It creates a temporary container without publishing ports, copies inputs and outputs, and removes that container. There is no host package installation or change to the application's dependencies.

The DOCX updater uses only Python's standard library. It preserves unrelated report sections, styles, headers, footers, numbering definitions and existing assets. PNG figures are embedded in the DOCX, so opening the document does not require network access. Diagram source edits must be rendered and inserted again before committing.

To regenerate the PDF excerpts with the existing Lighthouse/Puppeteer dependency:

```sh
PUPPETEER_SKIP_DOWNLOAD=true npm ci --prefix lighthouse
PUPPETEER_EXECUTABLE_PATH=/usr/bin/google-chrome node docs/architecture/export_review.mjs
```

Set the executable path to an installed Chrome, or omit it when Puppeteer's browser is installed. No application server or test database is required for the document export.

## Acceptance checks

`validate.py` verifies all seven PT-1742 criteria at artifact level: domain attributes and embedded figure, the exact lifecycle state/transition set from ScooterStatus, existing package layers, component coverage, the end-trip sequence, integration interfaces/protocols/tests, and removal of the targeted template instructions. It also checks DOCX image relationships, PNG contents, SVG parsing and referenced Java files. Visual review is still needed for UML meaning and page layout.

## Implementation trace

- Lifecycle and operational guards: `model/ScooterStatus.java`, `service/ScooterLifecycleService.java`, `service/BookingService.java`, `service/BookingExpiryJob.java`, `service/TripStartTransaction.java`, `service/TripEndService.java` and `service/TripService.java`.
- Simulator boundary: `service/ScooterGateway.java`, `mqtt/MqttScooterAdapter.java`, `service/CommandService.java`, `service/FleetSyncService.java`, and `simulator/simulator.py`.
- Local payment sandbox: `service/PaymentGateway.java`, `service/DepositService.java`, the account/hold/settlement model and repositories, and `service/MaintenanceTicketService.java`.
- Observability: `service/BusinessEvents.java`, `config/TracingConfig.java`, `prometheus/PrometheusMetricsAdapter.java`, `compose.yaml`, `compose.prod.yaml`, `prometheus/`, `grafana/` and `jaeger/`.

Java paths above are relative to `backend/src/main/java/com/rayvolt/backend/`. The report names existing unit, integration, Cucumber and browser suites as implementation evidence; this documentation-only PR does not change application behaviour.
