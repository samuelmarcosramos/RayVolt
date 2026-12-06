@PT-24
Feature: Each role accesses only its own features
  The API answers 401 without login and 403 when the role has no access.

  Background:
    Given a scooter of type "Standard" at hub "Main Gate"

  Scenario Outline: A user cannot create or change scooters or hubs
    Given a "USER" account is logged in
    When they send <method> to "<path>" with body <body>
    Then the response status is 403
    And the fleet and hubs are unchanged

    Examples:
      | method | path                         | body                                                                        |
      | POST   | /api/scooters                | {"type":"Standard","hubId":{mainGate}}                                      |
      | PUT    | /api/scooters/{scooter}      | {"type":"Patrol","hubId":{mainGate}}                                        |
      | DELETE | /api/scooters/{scooter}      | {}                                                                          |
      | PATCH  | /api/scooters/{scooter}/state | {"status":"MAINTENANCE"}                                                   |
      | POST   | /api/hubs                    | {"name":"Rogue hub","department":"None","capacity":5,"lat":40.6,"lon":-8.7} |
      | PUT    | /api/hubs/{mainGate}         | {"name":"Renamed","department":"None","capacity":5,"lat":40.6,"lon":-8.7}   |

  Scenario Outline: Requests without login are rejected with 401
    When someone not logged in sends <method> to "<path>" with body {}
    Then the response status is 401

    Examples:
      | method | path                    |
      | GET    | /api/scooters           |
      | GET    | /api/scooters/available |
      | GET    | /api/hubs               |
      | POST   | /api/hubs               |
      | GET    | /api/users              |

  Scenario Outline: Each role reaches its own features and gets 403 elsewhere
    Given a "<role>" account is logged in
    When they send GET to "<own>" with body {}
    Then the response status is 200
    When they send GET to "<other>" with body {}
    Then the response status is 403

    Examples:
      | role           | own                                       | other                                     |
      | USER           | /api/scooters/available?hubId={mainGate}  | /api/scooters                             |
      | OPERATOR       | /api/scooters                             | /api/users                                |
      | TECHNICIAN     | /api/scooters/state                       | /api/scooters/available?hubId={mainGate}  |
      | CLIENT_MANAGER | /api/scooters/state                       | /api/users                                |
      | ADMIN          | /api/users                                | /api/scooters                             |

  Scenario: The operator can still change the fleet
    Given a "OPERATOR" account is logged in
    When they send PATCH to "/api/scooters/{scooter}/state" with body {"status":"MAINTENANCE"}
    Then the response status is 200
