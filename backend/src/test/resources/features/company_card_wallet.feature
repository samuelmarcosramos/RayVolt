@PT-56
Feature: Company card and sandbox wallet for worker penalties
  As a worker
  I want to link my company card and top up its balance in the sandbox
  So that I can pay penalties and continue riding

  Scenario: Worker links a valid sandbox card and tops up balance
    Given a worker account "worker.bdd@valdren.example" exists with zero balance
    When the worker links sandbox card "4242 4242 4242 4242" expiring "12/29" with CVC "123"
    Then the wallet has a linked sandbox token ending in "4242"
    When the worker tops up the wallet by 35.00 EUR
    Then the available wallet balance is 35.00 EUR

  Scenario: Refused sandbox card is rejected and not saved
    Given a worker account "worker.refused@valdren.example" exists with zero balance
    When the worker attempts to link sandbox card "4000 0000 0000 0002" expiring "12/29" with CVC "123"
    Then the card link fails with "refused"
    And the wallet has no linked card

  Scenario: Unpaid penalty blocks starting a new trip until topped up
    Given a worker account "worker.penalty@valdren.example" exists with a linked card and 5.00 EUR balance
    And the worker has an ended trip with an unpaid penalty of 12.00 EUR
    When the worker tries to start a new trip on an available scooter
    Then the trip start is blocked due to pending penalty charges
    When the worker tops up the wallet by 20.00 EUR
    Then the pending penalty charge is 0.00 EUR
    And the available wallet balance is 13.00 EUR
    And the worker can start a new trip on an available scooter
