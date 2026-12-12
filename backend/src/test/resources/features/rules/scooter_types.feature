@PT-51
Feature: Scooter types per role
  The client manager chooses which scooter types each rider role may use.
  Riders only see and book those types; trips already running are not stopped.

  Background:
    Given every rider role may use Standard, Cargo and Patrol scooters
    And a client manager is logged in to choose the scooter types

  Scenario: The client manager limits one role to some types
    When the client manager sets the scooter types of SECURITY_GUARD to "standard,patrol"
    Then the types request outcome is saved
    And SECURITY_GUARD may use "standard,patrol"
    And WORKER may use "standard,cargo,patrol"

  Scenario Outline: An invalid list of types is rejected and nothing changes
    When the client manager sets the scooter types of SECURITY_GUARD to "<types>"
    Then the types request outcome is <outcome>
    And SECURITY_GUARD may use "standard,cargo,patrol"

    Examples:
      | types        | outcome                          |
      |              | Choose at least one scooter type |
      | standard,bus | Unknown scooter type             |

  Scenario: Riders only see the types their role may use
    Given the client manager set the scooter types of SECURITY_GUARD to "patrol"
    And a Standard, a Cargo and a Patrol scooter are parked at a hub
    Then the security guard sees only "Patrol" scooters
    And the security guard's ride terms allow "patrol"
    And the worker sees "Standard,Cargo,Patrol" scooters
    And the worker's ride terms allow "standard,cargo,patrol"

  Scenario Outline: The security guard cannot <action> a type the role may not use
    Given the client manager set the scooter types of SECURITY_GUARD to "patrol"
    When the security guard tries to <action> a Cargo scooter
    Then the request is refused with "This rider category cannot use scooter type Cargo"

    Examples:
      | action |
      | book   |
      | start  |

  Scenario: The security guard can still book a type the role may use
    Given the client manager set the scooter types of SECURITY_GUARD to "patrol"
    When the security guard tries to book a Patrol scooter
    Then the request is accepted

  Scenario: A trip already running on a removed type is not stopped
    Given the worker started a trip on a Cargo scooter
    When the client manager sets the scooter types of WORKER to "standard"
    Then the types request outcome is saved
    And the worker's trip is still running
