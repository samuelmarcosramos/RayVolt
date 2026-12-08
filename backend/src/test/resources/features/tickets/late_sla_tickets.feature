@PT-43
Feature: Operators see tickets that are late on their SLA

  Scenario: Operator sees every open ticket with the late ones marked
    Given an open ticket for scooter 1 whose SLA deadline passed 2 hours ago
    And an open ticket for scooter 2 whose SLA deadline is in 5 hours
    And an in progress ticket for scooter 3 whose SLA deadline passed 30 minutes ago
    When the operator opens the tickets view
    Then the operator sees the tickets for scooter 1, scooter 2 and scooter 3
    And the ticket for scooter 1 is marked as late with "Late by 2 h 0 min"
    And the ticket for scooter 1 is not marked as "At risk"
    And the ticket for scooter 3 is marked as late with "Late by 30 min"
    And the ticket for scooter 3 shows "In progress"
    And the ticket for scooter 2 is not marked as late

  Scenario Outline: Tickets with 1 hour or less left are flagged as at risk
    Given an open ticket for scooter 1 whose SLA deadline is in <time left>
    When the operator opens the tickets view
    Then the ticket for scooter 1 <flag>

    Examples:
      | time left  | flag                       |
      | 59 minutes | is marked as "At risk"     |
      | 60 minutes | is marked as "At risk"     |
      | 61 minutes | is not marked as "At risk" |

  Scenario: Tickets view shows the number of late tickets
    Given an open ticket for scooter 1 whose SLA deadline passed 2 hours ago
    And an in progress ticket for scooter 2 whose SLA deadline passed 30 minutes ago
    And an open ticket for scooter 3 whose SLA deadline is in 5 hours
    When the operator opens the tickets view
    Then the "Late" box shows 2

  Scenario: Late box shows 0 when no ticket is late
    Given an open ticket for scooter 1 whose SLA deadline is in 5 hours
    When the operator opens the tickets view
    Then the "Late" box shows 0
