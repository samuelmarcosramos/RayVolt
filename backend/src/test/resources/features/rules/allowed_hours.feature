@PT-50
Feature: Allowed hours per role
  The client manager sets the hours each rider role may use scooters.
  Bookings and trip starts outside them are refused; trips already running are not stopped.

  Background:
    Given every rider role may use scooters all day
    And a client manager is logged in to set the rules

  Scenario: The client manager sets a start and end hour for one role
    When the client manager sets the hours of WORKER from "08:00" until "18:00"
    Then the hours request outcome is saved
    And WORKER may use scooters from "08:00" until "18:00"
    And VISITOR may use scooters from "00:00" until "00:00"

  Scenario: A start hour without an end hour is rejected
    When the client manager sets the hours of WORKER without an end hour
    Then the hours request outcome is Start and end hour are required
    And WORKER may use scooters from "00:00" until "00:00"

  Scenario Outline: Outside the hours the worker cannot <action> and is told when use is allowed
    Given the client manager set the hours of WORKER from "08:00" until "18:00"
    When the Valdren clock shows "<time>"
    And the first worker tries to <action> a scooter
    Then the worker request outcome is <outcome>

    Examples:
      | action | time                 | outcome                                                       |
      | book   | 2026-11-25T07:59:59Z | Scooter use is allowed from 08:00 until 18:00 (Europe/Lisbon) |
      | book   | 2026-11-25T08:00:00Z | allowed                                                       |
      | book   | 2026-11-25T17:59:59Z | allowed                                                       |
      | book   | 2026-11-25T18:00:00Z | Scooter use is allowed from 08:00 until 18:00 (Europe/Lisbon) |
      | start  | 2026-11-25T07:59:59Z | Scooter use is allowed from 08:00 until 18:00 (Europe/Lisbon) |
      | start  | 2026-11-25T08:00:00Z | allowed                                                       |
      | start  | 2026-11-25T17:59:59Z | allowed                                                       |
      | start  | 2026-11-25T18:00:00Z | Scooter use is allowed from 08:00 until 18:00 (Europe/Lisbon) |

  Scenario: A trip already running when the time ends is not stopped
    Given the client manager set the hours of WORKER from "08:00" until "18:00"
    And the Valdren clock shows "2026-11-25T17:59:00Z"
    And the first worker started a trip
    When the Valdren clock shows "2026-11-25T18:30:00Z"
    Then the first worker's trip is still running
    And the first worker can end the trip at a hub
