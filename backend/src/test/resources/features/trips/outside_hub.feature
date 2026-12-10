@PT-58 @PT-17
Feature: Charge trips ending outside a hub from telemetry
  Scenario: A trip outside every hub is charged five EUR
    Given a persisted trip lasting 600 seconds ending outside with damage false
    When the trip is ended
    Then the persisted trip has end telemetry, scooter state AVAILABLE, no-hub charge 5 and 0 overtime minutes

  Scenario: A trip inside a hub has no outside-hub charge
    Given a persisted trip lasting 600 seconds ending at-hub with damage false
    When the trip is ended
    Then the persisted trip has end telemetry, scooter state AVAILABLE, no-hub charge 0 and 0 overtime minutes

  Scenario: Moving telemetry cannot produce an outside-hub charge
    Given a persisted trip lasting 600 seconds ending moving with damage false
    When the trip is ended
    Then the moving trip remains active without any end charges
