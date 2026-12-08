@PT-38
Feature: Create maintenance tickets
  Scenario Outline: Priority sets the SLA deadline and opening a ticket moves an available scooter to maintenance
    Given a scooter is in AVAILABLE state
    When the operator creates a REPAIR ticket with <priority> priority
    Then the ticket is open with SLA deadline "<deadline>" and the scooter is in MAINTENANCE state

    Examples:
      | priority | deadline             |
      | HIGH     | 2026-11-25T14:00:00Z |
      | MEDIUM   | 2026-11-26T10:00:00Z |
      | LOW      | 2026-11-28T10:00:00Z |

  Scenario: Opening a ticket for a reserved scooter cancels its reservation
    Given a scooter is in RESERVED state
    When the operator creates a BATTERY_SWAP ticket with HIGH priority
    Then the ticket is open with SLA deadline "2026-11-25T14:00:00Z" and the scooter is in MAINTENANCE state

  Scenario: Opening a ticket after a fault moved a reserved scooter to maintenance still cancels its booking
    Given a scooter is in RESERVED state
    When a telemetry fault moves the reserved scooter to maintenance
    And the operator creates a BATTERY_SWAP ticket with HIGH priority
    Then the ticket is open with SLA deadline "2026-11-25T14:00:00Z" and the scooter is in MAINTENANCE state

  Scenario: An in-use scooter moves to maintenance after its ride ends when it has an open ticket
    Given a scooter is in IN_USE state
    When the operator creates a REPAIR ticket with MEDIUM priority
    Then the ticket is open with SLA deadline "2026-11-26T10:00:00Z" and the scooter is in IN_USE state
    And the technician moves the ticket to in progress before the ride ends
    And the in-use scooter completes its ride
    Then the ticket is in progress and the scooter is in maintenance

  @PT-40
  Scenario: Technician sees only assigned tickets ordered by deadline and starts an open ticket
    Given a scooter is in AVAILABLE state
    And staff accounts exist for ticket assignment
    And another scooter is available
    When the operator creates a REPAIR ticket with MEDIUM priority
    And the operator assigns the latest ticket to the first technician
    And the operator creates an earlier ticket on the other scooter
    And the operator assigns the latest ticket to the first technician
    Then the first technician sees only their tickets ordered by SLA deadline
    And the second technician sees no assigned tickets
    When the first technician starts their earliest ticket
    Then the earliest ticket is IN_PROGRESS
    And the second technician cannot start the earliest ticket

  @PT-41
  Scenario: Technician closes a fault ticket late and the scooter returns to use
    Given a scooter is in AVAILABLE state
    And staff accounts exist for ticket assignment
    And telemetry reports a fault for the scooter
    And the clear-fault command will succeed
    When the operator creates a REPAIR ticket with HIGH priority
    And the operator assigns the latest ticket to the first technician
    And the first technician starts the latest ticket
    And time advances past the ticket deadline
    When the first technician closes the ticket with note "Brake fault repaired"
    Then the ticket is CLOSED late and the scooter is AVAILABLE
    And the clear-fault command was sent

  @PT-41
  Scenario: Concurrent ticket closure cannot overwrite the first close
    Given a scooter is in AVAILABLE state
    And staff accounts exist for ticket assignment
    When the operator creates a REPAIR ticket with HIGH priority
    And the operator assigns the latest ticket to the first technician
    And the first technician starts the latest ticket
    When two requests close the ticket concurrently
    Then exactly one close succeeds and the other is rejected without replacing the note
