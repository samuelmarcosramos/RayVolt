@PT-53
Feature: Business KPIs in client backoffice

  Scenario: Client manager reviews trips per day and hub, fleet usage, penalties and SLA for a period
    Given completed trips, active fleet scooters, penalties and closed maintenance tickets exist
    When the client manager requests business KPIs for "last 7 days"
    Then the KPI summary shows trips per day and per hub for the last 7 days
    And fleet usage shows the share of scooters currently in use
    And penalties show the count and total amount per type
    And SLA shows the percentage of tickets closed before their deadline