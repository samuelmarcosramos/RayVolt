@PT-17
Feature: End a trip using telemetry
  Scenario Outline: Persist end details, release the scooter and apply charges
    Given a persisted trip lasting <seconds> seconds ending <location> with damage <damage>
    When the trip is ended
    Then the persisted trip has end telemetry, scooter state <state>, no-hub charge <charge> and <minutes> overtime minutes
    And the trip end records state change cause <cause>

    Examples:
      | seconds | location | damage | state       | charge | minutes | cause     |
      | 600     | at-hub   | false  | AVAILABLE   | 0      | 0       | USER      |
      | 600     | at-hub   | true   | MAINTENANCE | 0      | 0       | TELEMETRY |
      | 600     | outside  | false  | AVAILABLE   | 5      | 0       | USER      |
      | 2099    | at-hub   | false  | AVAILABLE   | 0      | 0       | USER      |
      | 2100    | at-hub   | false  | AVAILABLE   | 0      | 0       | USER      |
      | 2101    | at-hub   | false  | AVAILABLE   | 0      | 1       | USER      |
      | 2160    | outside  | false  | AVAILABLE   | 5      | 1       | USER      |
      | 2161    | outside  | true   | MAINTENANCE | 5      | 2       | TELEMETRY |

  Scenario: Concurrent requests cannot end or charge the same trip twice
    Given a persisted trip lasting 2101 seconds ending outside with damage false
    When two requests end the trip concurrently
    Then exactly one trip end succeeds and the other is rejected
    And the persisted trip has end telemetry, scooter state AVAILABLE, no-hub charge 5 and 1 overtime minutes

  Scenario: Moving telemetry must not produce a premature outside-hub charge
    Given a persisted trip lasting 2101 seconds ending moving with damage false
    When the trip is ended
    Then the moving trip remains active without any end charges
