@PT-9
Feature: Log in
  Users log in with email and password and get access for their role.

  Background:
    Given an account "ana@valdren.example" with password "Valid-pass-1" and role OPERATOR

  Scenario: Valid email and password log the user in with their role
    When "Ana@Valdren.example" logs in with password "Valid-pass-1"
    Then the login succeeds with role OPERATOR
    And the token identifies "ana@valdren.example" as the current user

  Scenario Outline: Wrong email or password keeps the user logged out
    When "<email>" logs in with password "<password>"
    Then the login is rejected with "Invalid email or password"

    Examples:
      | email                  | password     |
      | ana@valdren.example    | wrong-pass   |
      | nobody@valdren.example | Valid-pass-1 |

  Scenario Outline: An account whose end date has passed cannot log in
    Given the account ends <days> days from today
    When "ana@valdren.example" logs in with password "Valid-pass-1"
    Then the login outcome is <outcome>

    Examples:
      | days | outcome                  |
      | -1   | This account has expired |
      | 0    | success                  |
      | 1    | success                  |

  Scenario: After logout protected requests ask for login again
    Given "ana@valdren.example" is logged in with password "Valid-pass-1"
    When the user logs out
    Then the current user request is rejected with 401
