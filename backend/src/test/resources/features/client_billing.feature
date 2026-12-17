@PT-100
Feature: Client monthly billing
  The client manager can explain the company's monthly bill using completed trips.

  Background:
    Given billing trips across two months, hubs, rider categories and scooter types

  Scenario: Current month totals and reconciled breakdowns
    When the client manager reads current billing
    Then the billing trips add 6.55 km and 0.96 EUR to the bill for "2026-12"
    And every billing breakdown sums to its monthly total

  Scenario: Select a past month
    When the client manager selects billing month "2026-11"
    Then the billing trips add 4 km and 1.20 EUR to the bill for "2026-11"

  Scenario: Months without completed trips
    When the client manager selects billing month "2024-02"
    Then the bill for "2024-02" is 0 km and 0 EUR
    And the billing breakdowns are empty

  Scenario: Only finished trips inside the month count
    When the client manager selects billing month "2026-12"
    Then unfinished, cancelled and next-month trips do not change the bill
