@PT-19
Feature: Rider trip history and charges

  Scenario: Rider views own completed trips newest first with charges
    Given a rider has completed trips with overtime and outside hub charges
    When the rider lists their trip history
    Then the trips are returned newest first with start and end hubs, duration, distance and charges
    And another rider cannot see those trips

  Scenario: Rider with no completed trips sees an empty trip history
    Given a rider has no completed trips
    When the rider lists their trip history
    Then no trips are returned