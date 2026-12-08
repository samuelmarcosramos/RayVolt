@PT-10
Feature: Create accounts and assign roles
  Admins create accounts with one role and change roles; nobody else can.

  Background:
    Given the admin "admin@valdren.example" is logged in

  Scenario: The admin creates an account with name, email and one role
    When the admin creates "Rui Contractor" with email "rui@valdren.example" and role TECHNICIAN
    Then the account is created with role TECHNICIAN
    And "rui@valdren.example" can log in with role TECHNICIAN

  Scenario: An email that already exists is rejected
    Given the admin created "Rui Contractor" with email "rui@valdren.example" and role USER
    When the admin creates "Rui Again" with email "RUI@Valdren.example" and role OPERATOR
    Then the request is rejected with 409 "An account with this email already exists"
    And only one account uses "rui@valdren.example" and it has role USER

  Scenario: A changed role applies at the next login
    Given the admin created "Rui Contractor" with email "rui@valdren.example" and role USER
    And "rui@valdren.example" is logged in
    When the admin changes the role of "rui@valdren.example" to OPERATOR
    Then the open session of "rui@valdren.example" still has role USER
    And after logging in again "rui@valdren.example" has role OPERATOR

  Scenario Outline: Only admins can create accounts or change roles
    Given the admin created "Some Person" with email "person@valdren.example" and role <role>
    And "person@valdren.example" is logged in
    When "person@valdren.example" tries to create an account and to change a role
    Then both requests are rejected with 403
    And no account or role was changed

    Examples:
      | role           |
      | USER           |
      | OPERATOR       |
      | TECHNICIAN     |
      | CLIENT_MANAGER |

  Scenario: Without login account management is rejected with 401
    When someone who is not logged in tries to create an account and to change a role
    Then both requests are rejected with 401
    And no account or role was changed

  Scenario: Two admins demoting each other at once still leave one admin
    Given the admin created "Second Admin" with email "second@valdren.example" and role ADMIN
    When both admins are demoted to USER at the same time
    Then exactly one demotion succeeds and one admin remains
