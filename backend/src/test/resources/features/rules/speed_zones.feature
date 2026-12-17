@PT-68
Feature: Speed limit per zone
  The client manager sets a speed limit in km/h for each fixed zone of the site,
  so that people ride safely in busy areas.

  Background:
    Given a client manager is signed in to set the zone speed limits

  Scenario: The site has fixed zones, each with an area and a speed limit
    When the client manager reads the speed zones
    Then the speed zones are Gate plaza, Production yard, Loading docks and Office square
    And every speed zone has a centre, a radius and a speed limit between 5 and 25 km/h

  Scenario Outline: The speed limit must be between 5 and 25 km/h
    When the client manager sets the speed limit of "Production yard" to <kmh> km/h
    Then the speed limit outcome is <outcome>
    And the speed limit of "Production yard" is <stored> km/h
    And the speed limit of "Gate plaza" is 10 km/h

    Examples:
      | kmh | outcome                                   | stored |
      | 4   | Speed limit must be between 5 and 25 km/h | 10     |
      | 5   | saved                                     | 5      |
      | 6   | saved                                     | 6      |
      | 24  | saved                                     | 24     |
      | 25  | saved                                     | 25     |
      | 26  | Speed limit must be between 5 and 25 km/h | 10     |

  Scenario: An unknown zone cannot be changed
    When the client manager sets the speed limit of an unknown zone to 15 km/h
    Then the speed limit outcome is Speed zone not found
