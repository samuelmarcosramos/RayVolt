# RayVolt ride workflow contract

## Business sources

| Concern | Authoritative source | UI consequence |
|---|---|---|
| Booking, expiry and one active use | Jira PT-15; BookingService | Show the owner’s current booking, a countdown and free cancellation. |
| Start eligibility and unlock outcome | Jira PT-16; TripStartTransaction; TripStartService | Display refusal details and do not announce success before unlock confirmation. |
| Trip summary and charges | Jira PT-17; TripService; Trip | Render saved duration, km, overtime and no-hub charges. |
| Configurable battery | Jira PT-52; TripPolicy; RiderPolicyService | Availability and start use the same server policy; the client does not choose a threshold. |
| Authentication | Users/PT-9; RiderIdentity | Use the server principal. Anonymous users may browse but must sign in before mutations. No production auth bypass is added. |
| Payment side effects | PaymentGateway; RideTermsController | Confirm a deposit using server terms; never retry an uncertain mutation automatically. |
| Data retention | Backend persistence; AGENTS.md | Active use is recovered from the server. No rider or payment record is persisted in browser storage. |

## Canonical UI Map

| Capability | Canonical owner | Source of truth | Allowed variants | Verification |
|---|---|---|---|---|
| Select/Listbox | Native labelled selects in ScooterAvailabilityPage | Existing route; DESIGN.md | Native, platform-owned popup geometry | RideJourneyIT keyboard and narrow viewport |
| Form | Labelled native controls and URL search parameters | Existing availability workflow | Hub/type selection; no owned form submission | RideJourneyIT filter restoration |
| Scrollbar | frontend/src/index.css | DESIGN.md, Model B runtime tokens | Global baseline, system forced colours | Browser computed style and narrow viewport |
| Toast | RidePanel inline feedback, matching sibling status/alert semantics | This contract | Status or persistent error; no floating toast | RideJourneyIT success and refusal paths |
| CRUD | useRide plus api/rideService.ts | Backend Swagger and domain services | Confirmed mutations; resumable reads | RideJourneyIT full workflow |
| Dialog | RidePanel app-owned native dialog | DESIGN.md | Deposit confirmation and trip end | RideJourneyIT focus, Escape, pending and cancel |

## Flow ledger

| Operation | Pending | Success | Failure/recovery |
|---|---|---|---|
| Read current use | Loading text; discovery remains available | Restore booking/trip and server terms | Inline error and Refresh ride; no blind mutation when current use is unknown |
| Book | Disable competing mutations | Show server expiry and booking controls | Preserve filters and display the server refusal; refresh current use |
| Cancel booking | Disable duplicate cancellation | Remove booking; announce no-cost cancellation | Refresh owner state if it expired elsewhere |
| Start | Confirm any deposit; disable duplicate start | Show active trip only after confirmed unlock | Show eligibility/deposit/rejection reason; cancelled attempts refund holds; uncertain confirmation stays visible |
| End | App-owned confirmation; disable duplicate end | Focus saved summary | MOVING asks for retry; a lost response reads the saved trip before any further attempt |

Initial focus in financial/end dialogs is the cancellation action. Completion focuses the relevant booking/trip/summary heading. Errors remain in an alert and do not disappear behind a transient notification. End-trip amounts are never estimated on the client.

Requests use the existing same-origin principal contract, cancellable reads and a bounded timeout. Stale reads cannot overwrite a later mutation. Page refresh and window focus revalidate against the server. Only active-use reads are polled; the countdown is local display while the backend remains authoritative for expiry. No automatic POST retry is allowed.

The locale is English with EUR amounts. Existing native select popups are deliberately retained. Browser verification covers desktop and a narrow viewport, keyboard/dialog focus, dark/light themes, reduced motion, expiry and refusal messages. UI workflow coverage does not claim that Users/PT-9 login is already implemented.
