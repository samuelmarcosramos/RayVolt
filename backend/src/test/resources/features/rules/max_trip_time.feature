@PT-49
Feature: Max trip time per role
  The client manager sets the maximum trip time for each rider role.
  Going over it, after the grace period, leads to overtime charges.

  Background:
    Given every rider role has a max trip time of 30 minutes and the grace period is 5 minutes
    And a client manager is logged in to set the rules

  Scenario: The client manager sets the max trip time of one role in minutes
    When the client manager sets the max trip time of VISITOR to 45
    Then the max trip time request returns 200
    And the max trip time of VISITOR is 45 minutes
    And the max trip time of WORKER is 30 minutes

  Scenario Outline: The max trip time must be greater than 0
    When the client manager sets the max trip time of VISITOR to <minutes>
    Then the max trip time outcome is <outcome>
    And the max trip time of VISITOR is <stored> minutes

    Examples:
      | minutes | outcome                                      | stored |
      | -1      | Max trip time must be greater than 0 minutes | 30     |
      | 0       | Max trip time must be greater than 0 minutes | 30     |
      | 1       | saved                                        | 1      |

  Scenario: A new max trip time applies only to trips started after the change
    Given the first worker started a trip
    When the client manager sets the max trip time of WORKER to 45
    And the second worker starts a trip
    Then the first worker's trip keeps a max time of 30 minutes
    And the second worker's trip has a max time of 45 minutes

  Scenario Outline: Trips longer than the max time plus grace are charged overtime
    Given the client manager set the max trip time of WORKER to 45
    And the first worker started a trip
    When the first worker ends the trip at a hub after <seconds> seconds
    Then the trip is charged <minutes> overtime minutes

    Examples:
      | seconds | minutes |
      | 2999    | 0       |
      | 3000    | 0       |
      | 3001    | 1       |
      | 3060    | 1       |
      | 3061    | 2       |
