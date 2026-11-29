---
version: alpha
name: RayVolt
description: Workplace scooter operations with a restrained purple identity and clear ride controls.
colors:
  background: "#121018"
  surface: "#1c1824"
  text: "#f3eef7"
  muted: "#a49cb2"
  primary: "#d986eb"
  primaryStrong: "#c56ed9"
  onPrimary: "#1a1220"
  danger: "#ff6b6b"
typography:
  sans:
    fontFamily: "Plus Jakarta Sans Variable, ui-sans-serif, system-ui, sans-serif"
rounded:
  control: "0.6rem"
  panel: "1rem"
spacing:
  fieldGap: "1rem"
  ridePageMax: "48rem"
components:
  actionButton:
    backgroundColor: "{colors.primaryStrong}"
    textColor: "{colors.onPrimary}"
    typography: "{typography.sans}"
    rounded: "{rounded.control}"
  neutralAction:
    backgroundColor: "{colors.background}"
    textColor: "{colors.text}"
    rounded: "{rounded.control}"
  ridePanel:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.text}"
    rounded: "{rounded.panel}"
  rideTerms:
    textColor: "{colors.muted}"
  errorFeedback:
    textColor: "{colors.danger}"
  activeNavigation:
    textColor: "{colors.primary}"
---

# RayVolt design context

## Overview

RayVolt serves workers and security guards moving around the fictional Valdren Works industrial complex. The product routes favour familiar controls over decoration, including on a phone during a shift. UI copy is English, as required by AGENTS.md; the market is fictional and no Japanese locale or Japan-specific contract applies.

The existing purple-on-dark identity, Plus Jakarta Sans, rounded panels and light-theme counterpart are preserved. Find your ride remains a contained 48rem workflow. Its distinctive element is the reserved scooter's tabular countdown, followed by the active trip and its saved result. No new landing-page style or ornamental dashboard is introduced.

Token ownership is Model B: `frontend/src/index.css` is canonical. The frontmatter mirrors its default dark theme and the existing page geometry; the light theme remains owned by the same stylesheet. No generated token file or second theme system is used.

## Colors

`background`, `surface`, `border`, `text`, `muted`, `primary`, `primaryStrong`, `onPrimary` and `danger` map respectively to `--bg`, `--surface`, `--border`, `--text`, `--text-muted`, `--primary`, `--primary-strong`, `--on-primary` and `--danger` in index.css. Shared ActionButton consumes these variables. Primary actions use primary-strong with on-primary text; errors retain text and alert semantics rather than colour alone.

Light-mode values are inherited from `:root[data-theme='light']`, without feature-local colour overrides. Scrollbar thumb/track/hover/active use muted/background/primary/primaryStrong respectively, globally. Forced-colours mode restores system scrollbar colours.

## Typography

The installed Plus Jakarta Sans variable font supplies headings, body and controls. Headings use size and weight within the existing app hierarchy. Countdown, elapsed time and charge figures use tabular numerals, not a new decorative font. Amounts use en-GB EUR formatting; trip durations are elapsed seconds, independent of locale time-zone offsets.

## Layout

The ride status precedes the existing hub/type filters and scooter list. The document owns vertical scrolling; no viewport-height container clips the route. Booking, current trip and summary are distinct states of the same workflow. At 640px navigation wraps into two rows while all links remain visible. At 560px ride controls wrap, and the two native selects become a single column. Hub and type are URL-backed filters.

## Elevation & Depth

Existing surface, border and panel shadow establish hierarchy. The confirmation dialog alone uses a backdrop. No animation, glass effects or additional floating layers are needed for this task.

## Shapes

Panels use 1rem radii and controls use the 0.6rem control radius. Native select popup geometry stays platform-owned. Explicit labels, rather than shaped icons, identify ride actions.

## Components

ActionButton is the shared owner of ride-button hover, focus, active, disabled and busy presentation. Its minimum height is 2.75rem and its minimum width keeps labels stable while operations are pending. Native buttons retain keyboard semantics.

RidePanel owns inline status/error messages, booking countdown, active-trip display and the summary definition list. Its app-owned native dialog is shared by start/deposit and end confirmation. Cancel receives initial focus; Escape and focus restoration use native dialog behaviour. Busy dialogs cannot dismiss an operation whose result is still unknown.

`frontend/src/components/availability/useRide.ts` owns asynchronous workflow state. Rendering follows confirmed server results; there are no optimistic money or lifecycle changes. No non-idempotent request is retried automatically. Browser tests in RideJourneyIT cover this contract. `UX-CONTRACT.md` records behavioural ownership and source links.

## Do's and Don'ts

- Preserve sibling-screen navigation, native controls and the existing theme tokens.
- Keep fees and deposits tied to server terms and saved trip results.
- Keep the available-scooter list useful while authenticated ride state loads or fails.
- Do not store rider identity, payment data or active trips in browser storage.
- Do not add a fake login, browser confirm/alert, or another copy of ride state in a screen.
