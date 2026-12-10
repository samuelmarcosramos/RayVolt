@PT-11
Feature: Contractor and visitor accounts with an end date
  The admin registers contractors and visitors with an access end date.
  After that date they can no longer log in, book or ride.

  Background:
    Given an admin is logged in to manage temporary accounts

  Scenario Outline: The admin creates a <category> account with a required end date
    When the admin creates a <category> account ending "2026-12-31"
    Then the account is created ending "2026-12-31" with rider category <category>
    And the account is marked as paying a deposit

    Examples:
      | category   |
      | CONTRACTOR |
      | VISITOR    |

  Scenario Outline: A <category> account without an end date is rejected
    When the admin creates a <category> account without an end date
    Then the account outcome is Contractor and visitor accounts need an end date
    And no temporary account was created

    Examples:
      | category   |
      | CONTRACTOR |
      | VISITOR    |

  Scenario Outline: An end date in the past is rejected
    Given today is "2026-11-25"
    When the admin creates a CONTRACTOR account ending "<end date>"
    Then the account outcome is <outcome>

    Examples:
      | end date   | outcome                            |
      | 2026-11-24 | The end date cannot be in the past |
      | 2026-11-25 | created                            |
      | 2026-11-26 | created                            |

  Scenario Outline: The contractor can log in and book until the end of the end date
    Given the admin created a CONTRACTOR account ending "2026-11-25"
    And the contractor logged in at "2026-11-25T22:00:00Z"
    And an available scooter at the Main Gate
    When the time is "<time>"
    Then the contractor login outcome is <login>
    And the contractor booking request returns <booking>

    Examples:
      | time                 | login                    | booking |
      | 2026-11-25T23:59:59Z | success                  | 201     |
      | 2026-11-26T00:00:00Z | This account has expired | 403     |

  Scenario: After the end date an open session cannot start a trip
    Given the admin created a CONTRACTOR account ending "2026-11-25"
    And the contractor logged in at "2026-11-25T22:00:00Z"
    And an available scooter at the Main Gate
    When the time is "2026-11-26T00:00:00Z"
    Then the contractor trip start request returns 403
    And the contractor open session is rejected with 401
    And no trip was started
