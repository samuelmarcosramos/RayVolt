@PT-57 @PT-17
Feature: Overtime after the five minute grace period
  Scenario Outline: Charge only started minutes after maximum time plus grace
    Given a persisted trip lasting <seconds> seconds ending at-hub with damage false
    When the trip is ended
    Then the persisted trip has end telemetry, scooter state AVAILABLE, no-hub charge 0 and <minutes> overtime minutes

    Examples:
      | seconds | minutes |
      | 1801    | 0       |
      | 2099    | 0       |
      | 2100    | 0       |
      | 2101    | 1       |
      | 2160    | 1       |
      | 2161    | 2       |
