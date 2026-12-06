@PT-37
Feature: Riders report damage when ending a trip

  Scenario: Rider reports damage with a description when ending a trip
    Given a rider with an active trip on scooter 1 parked at a hub
    When the rider ends the trip reporting damage "Front brake does not work"
    Then the trip is saved as ended
    And a damage report for scooter 1 is saved with the description "Front brake does not work"

  Scenario: Damage report without a description is rejected
    Given a rider with an active trip on scooter 1 parked at a hub
    When the rider ends the trip reporting damage ""
    Then the trip end is rejected
    And the trip is still active
    And no repair ticket is opened for scooter 1

  Scenario Outline: Description can have at most 500 characters
    Given a rider with an active trip on scooter 1 parked at a hub
    When the rider ends the trip reporting damage with a description of <length> characters
    Then the trip end is <result>

    Examples:
      | length | result   |
      | 500    | accepted |
      | 501    | rejected |

  Scenario: Damage report opens a repair ticket and sends the scooter to maintenance
    Given a rider with an active trip on scooter 1 parked at a hub
    When the rider ends the trip reporting damage "Front brake does not work"
    Then a repair ticket is opened for scooter 1 with the description "Front brake does not work"
    And scooter 1 is in maintenance

  Scenario: Deposit stays on hold until a technician confirms the reported damage
    Given a contractor with an active trip on scooter 1 and a 20 EUR deposit on hold
    When the rider ends the trip reporting damage "Front brake does not work"
    Then the trip has no damage charge
    And the 20 EUR deposit is still on hold
