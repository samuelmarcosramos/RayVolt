@PT-55
Feature: Hold and settle sandbox deposits for contractors and visitors
  Scenario Outline: Only contractors and visitors pay the default deposit
    Given a deposit journey for a <category> with sandbox balance "40.00"
    When the deposit journey starts
    Then the deposit start returns 201 and holds "<amount>" EUR

    Examples:
      | category       | amount |
      | CONTRACTOR     | 20.00  |
      | VISITOR        | 20.00  |
      | WORKER         | 0.00   |
      | SECURITY_GUARD | 0.00   |

  Scenario Outline: A failed hold prevents the trip and unlock
    Given a deposit journey for a <category> with sandbox balance "19.99"
    When the deposit journey starts
    Then the deposit start returns 409 without a trip, hold or unlock

    Examples:
      | category   |
      | CONTRACTOR |
      | VISITOR    |

  Scenario Outline: A correct end returns the complete deposit
    Given a deposit journey for a <category> with sandbox balance "20.00"
    When the deposit journey starts
    And the deposit journey ends after 600 seconds at-hub with damage false
    Then the deposit end returns 200 with "0.00" EUR captured and "20.00" EUR released
    And the sandbox available balance is "20.00" EUR

    Examples:
      | category   |
      | CONTRACTOR |
      | VISITOR    |

  Scenario Outline: End charges are taken from the hold and the rest is returned
    Given a deposit journey for a VISITOR with sandbox balance "40.00"
    When the deposit journey starts
    And the deposit journey ends after <seconds> seconds <location> with damage <damage>
    Then the deposit end returns 200 with "<captured>" EUR captured and "<released>" EUR released
    And the sandbox available balance is "<balance>" EUR

    Examples:
      | seconds | location | damage | captured | released | balance |
      | 2101    | at-hub   | false  | 0.50     | 19.50    | 39.50   |
      | 600     | outside  | false  | 5.00     | 15.00    | 35.00   |

  Scenario Outline: Capturing charges never exceeds the held amount
    Given a deposit journey for a CONTRACTOR with sandbox balance "40.00"
    And the deposit journey no-hub fee is "<fee>" EUR
    When the deposit journey starts
    And the deposit journey ends after 600 seconds outside with damage false
    Then the deposit end returns 200 with "<captured>" EUR captured and "<released>" EUR released
    And the recorded trip charges are "<fee>" EUR

    Examples:
      | fee   | captured | released |
      | 19.99 | 19.99    | 0.01     |
      | 20.00 | 20.00    | 0.00     |
      | 20.01 | 20.00    | 0.00     |

  Scenario: Rule changes during a ride do not change its held amount or charges
    Given a deposit journey for a CONTRACTOR with sandbox balance "40.00"
    When the deposit journey starts
    And the current deposit and no-hub fee change to "30.00" and "12.00" EUR
    And the deposit journey ends after 600 seconds outside with damage false
    Then the deposit end returns 200 with "5.00" EUR captured and "15.00" EUR released

  Scenario: Repeating the end cannot capture or refund twice
    Given a deposit journey for a VISITOR with sandbox balance "40.00"
    When the deposit journey starts
    And the deposit journey ends after 600 seconds outside with damage false
    And the deposit journey ends again
    Then the repeated deposit end returns 409
    And the sandbox available balance is "35.00" EUR
    And the persisted deposit captured "5.00" EUR only once

  Scenario: Concurrent end requests settle the hold exactly once
    Given a deposit journey for a CONTRACTOR with sandbox balance "40.00"
    When the deposit journey starts
    And two requests end the deposit journey concurrently outside a hub
    Then exactly one deposit end succeeds
    And the sandbox available balance is "35.00" EUR
    And the persisted deposit captured "5.00" EUR only once

  Scenario: A settlement failure rolls back the trip end
    Given a deposit journey for a VISITOR with sandbox balance "40.00"
    When the deposit journey starts
    And the sandbox account becomes unavailable
    And the deposit journey ends after 600 seconds at-hub with damage false
    Then the deposit end is rejected and the trip and hold remain active after locking

  Scenario Outline: Workers and security guards never acquire a hold even when charged
    Given a deposit journey for a <category> with sandbox balance "40.00"
    When the deposit journey starts
    And the deposit journey ends after 600 seconds outside with damage false
    Then the journey ends with no deposit settlement
    And the sandbox available balance is "<balance>" EUR

    Examples:
      | category       | balance |
      | WORKER         | 35.00   |
      | SECURITY_GUARD | 40.00   |

  Scenario: A damage report keeps the deposit held for the technician
    Given a deposit journey for a VISITOR with sandbox balance "40.00"
    When the deposit journey starts
    And the rider ends the deposit journey reporting damage
    Then the damage report leaves the full deposit held
