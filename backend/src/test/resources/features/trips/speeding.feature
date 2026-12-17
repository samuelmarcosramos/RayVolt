@PT-69
Feature: Speeding charge inside a zone
  The backend detects speeding inside a zone from telemetry and charges the rider 2 EUR.

  Background:
    Given the speeding fee is 2 EUR and the speed limit of "Production yard" is 10 km/h
    And a rider is on a trip

  Scenario Outline: Only a speed above the zone limit is charged
    When telemetry reports <speed> km/h inside "Production yard"
    And the rider ends the trip at a hub
    Then the trip has <count> speeding charges totalling <total> EUR

    Examples:
      | speed | count | total |
      | 9.9   | 0     | 0     |
      | 10    | 0     | 0     |
      | 10.1  | 1     | 2     |
      | 18    | 1     | 2     |

  Scenario: Speeding outside every zone is not charged
    When telemetry reports 24 km/h outside every zone
    And the rider ends the trip at a hub
    Then the trip has 0 speeding charges totalling 0 EUR

  Scenario: At most one speeding charge per zone per trip
    When telemetry reports 14 km/h inside "Production yard"
    And telemetry reports 19 km/h inside "Production yard"
    And telemetry reports 16 km/h inside "Loading docks"
    And the rider ends the trip at a hub
    Then the trip has 2 speeding charges totalling 4 EUR

  Scenario: The speeding charge is part of what the rider pays
    When telemetry reports 14 km/h inside "Production yard"
    And the rider ends the trip at a hub
    Then the trip's total charge is 2 EUR

  Scenario: The charge shows on the rider's trips with the zone and the speed
    When telemetry reports 14 km/h inside "Production yard"
    And the rider ends the trip at a hub
    Then the rider's trips show a 2 EUR speeding charge in "Production yard" at 14 km/h
