package com.rayvolt.backend.acceptance;

import com.jayway.jsonpath.JsonPath;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import com.rayvolt.backend.service.*;
import com.rayvolt.backend.support.TestRiders;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import static com.rayvolt.backend.acceptance.LifecycleSpringConfiguration.NOW;
import static com.rayvolt.backend.support.TestTokens.rider;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/** Steps for the scooter types a client manager allows per rider role (PT-51). */
public class ScooterTypesSteps {
    private static final String MANAGER = "manager@types.valdren.example";
    private static final String PASSWORD = "Types-pass-1";
    private static final Long WORKER = 8501L;
    private static final Long GUARD = 8502L;

    @Autowired MockMvc mvc;
    @Autowired Clock clock;
    @Autowired JdbcClient jdbc;
    @Autowired CommandService commands;
    @Autowired UserAccountRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired TripPolicyRepository policies;
    @Autowired TripRiderRepository riders;
    @Autowired TripRulesService rules;
    @Autowired ScooterRepository scooters;
    @Autowired ScooterStateRepository states;
    @Autowired TripRepository trips;
    private final List<Long> scooterIds = new ArrayList<>();
    private String managerToken;
    private Long hubId;
    private Long workerTrip;
    private MvcResult result;

    @Before("@PT-51")
    @After("@PT-51")
    public void clean() {
        ((AdjustableClock) clock).set(NOW);
        RideTestData.clear(jdbc, commands);
        for (String table : List.of("scooter_state_history", "scooter_state")) {
            jdbc.sql("DELETE FROM " + table + " WHERE scooter_id IN (:ids)").param("ids", ids()).update();
        }
        jdbc.sql("DELETE FROM scooters WHERE id IN (:ids)").param("ids", ids()).update();
        jdbc.sql("DELETE FROM users WHERE email = :email").param("email", MANAGER).update();
        scooterIds.clear();
        workerTrip = null;
    }

    private List<Long> ids() {
        return scooterIds.isEmpty() ? List.of(-1L) : scooterIds;
    }

    @Given("every rider role may use Standard, Cargo and Patrol scooters")
    public void allTypes() {
        for (RiderCategory category : RiderCategory.values()) {
            policies.save(new TripPolicy(category, LocalTime.MIN, LocalTime.MIN, "Europe/Lisbon", 30,
                    Set.of("standard", "cargo", "patrol")));
        }
        rules.update(new RuleValues(10, 5, new BigDecimal("0.50"), new BigDecimal("5.00"),
                new BigDecimal("50.00"), new BigDecimal("2.00"), new BigDecimal("20.00")), "synthetic-manager");
        hubId = jdbc.sql("SELECT id FROM hubs WHERE name = 'Main Gate'").query(Long.class).single();
        TestRiders.save(jdbc, riders, new TripRider(WORKER, RiderCategory.WORKER, true, null));
        TestRiders.save(jdbc, riders, new TripRider(GUARD, RiderCategory.SECURITY_GUARD, true, null));
    }

    @Given("a client manager is logged in to choose the scooter types")
    public void managerLoggedIn() throws Exception {
        users.save(new UserAccount("Types Manager", MANAGER, passwords.encode(PASSWORD), Role.CLIENT_MANAGER, null));
        MvcResult login = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + MANAGER + "\",\"password\":\"" + PASSWORD + "\"}")).andReturn();
        managerToken = JsonPath.read(login.getResponse().getContentAsString(), "$.token");
    }

    @When("the client manager sets the scooter types of {word} to {string}")
    public void setTypes(String category, String types) throws Exception {
        String list = types.isEmpty() ? "" : "\"" + String.join("\",\"", types.split(",")) + "\"";
        result = mvc.perform(put("/api/rules/categories/" + category + "/types")
                .header("Authorization", "Bearer " + managerToken).contentType(MediaType.APPLICATION_JSON)
                .content("{\"types\":[" + list + "]}")).andReturn();
    }

    @Given("the client manager set the scooter types of {word} to {string}")
    public void typesWereSet(String category, String types) throws Exception {
        setTypes(category, types);
        typesOutcome("saved");
    }

    @Then("the types request outcome is {}")
    public void typesOutcome(String outcome) throws Exception {
        if ("saved".equals(outcome)) {
            assertThat(result.getResponse().getStatus()).as("Types request").isEqualTo(200);
        } else {
            assertThat(result.getResponse().getStatus()).as("Types request").isEqualTo(400);
            assertThat(JsonPath.<String>read(result.getResponse().getContentAsString(), "$.detail")).isEqualTo(outcome);
        }
    }

    @Then("{word} may use {string}")
    public void storedTypes(String category, String types) throws Exception {
        MvcResult list = mvc.perform(get("/api/rules/categories").header("Authorization", "Bearer " + managerToken))
                .andReturn();
        List<List<String>> stored = JsonPath.read(list.getResponse().getContentAsString(),
                "$[?(@.category == '" + category + "')].allowedTypes");
        assertThat(stored).as("Scooter types of " + category).containsExactly(List.of(types.split(",")));
    }

    private Long parkedScooter(String type) {
        Long scooterId = scooters.save(new Scooter(type, hubId)).getId();
        scooterIds.add(scooterId);
        states.save(new ScooterState(new TelemetryReading(scooterId, clock.instant(), 80, true, 0, hubId,
                40, -8, PositionStatus.AT_HUB, false), clock.instant()));
        return scooterId;
    }

    @Given("a Standard, a Cargo and a Patrol scooter are parked at a hub")
    public void parkedScooters() {
        parkedScooter("Standard");
        parkedScooter("Cargo");
        parkedScooter("Patrol");
    }

    private Long riderId(String who) {
        return "worker".equals(who) ? WORKER : GUARD;
    }

    @Then("the {word} sees {string} scooters")
    public void seesTypes(String who, String types) throws Exception {
        seesTypesOf(who, types);
    }

    @Then("the security guard sees only {string} scooters")
    public void guardSees(String types) throws Exception {
        seesTypesOf("guard", types);
    }

    private void seesTypesOf(String who, String types) throws Exception {
        MvcResult list = mvc.perform(get("/api/scooters/available").with(rider(riderId(who).toString()))).andReturn();
        List<String> seen = JsonPath.read(list.getResponse().getContentAsString(), "$[*].type");
        assertThat(seen).as("Scooter types the " + who + " sees").containsExactlyInAnyOrder(types.split(","));
    }

    @Then("the security guard's ride terms allow {string}")
    public void guardTerms(String types) throws Exception {
        termsAllow("guard", types);
    }

    @Then("the worker's ride terms allow {string}")
    public void workerTerms(String types) throws Exception {
        termsAllow("worker", types);
    }

    private void termsAllow(String who, String types) throws Exception {
        MvcResult terms = mvc.perform(get("/api/trips/terms").with(rider(riderId(who).toString()))).andReturn();
        List<String> allowed = JsonPath.read(terms.getResponse().getContentAsString(), "$.allowedTypes");
        assertThat(allowed).as("Allowed types in the " + who + "'s ride terms").containsExactly(types.split(","));
    }

    @When("the security guard tries to {word} a {word} scooter")
    public void guardTries(String action, String type) throws Exception {
        result = mvc.perform(post("book".equals(action) ? "/api/bookings" : "/api/trips").with(rider(GUARD.toString()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"scooterId\":" + parkedScooter(type) + "}"))
                .andReturn();
    }

    @Then("the request is refused with {string}")
    public void refused(String detail) throws Exception {
        assertThat(result.getResponse().getStatus()).as("Use of a type the role may not use").isEqualTo(403);
        assertThat(JsonPath.<String>read(result.getResponse().getContentAsString(), "$.detail")).isEqualTo(detail);
    }

    @Then("the request is accepted")
    public void accepted() {
        assertThat(result.getResponse().getStatus()).as("Use of a type the role may use").isEqualTo(201);
    }

    @Given("the worker started a trip on a {word} scooter")
    public void workerStarted(String type) throws Exception {
        MvcResult start = mvc.perform(post("/api/trips").with(rider(WORKER.toString()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"scooterId\":" + parkedScooter(type) + "}"))
                .andReturn();
        assertThat(start.getResponse().getStatus()).as("Worker trip start").isEqualTo(201);
        workerTrip = ((Number) JsonPath.read(start.getResponse().getContentAsString(), "$.id")).longValue();
    }

    @Then("the worker's trip is still running")
    public void stillRunning() {
        Trip trip = trips.findById(workerTrip).orElseThrow();
        assertThat(trip.getEndedAt()).as("Trip end").isNull();
        assertThat(scooters.findById(trip.getScooterId()).orElseThrow().getStatus())
                .as("Scooter of the running trip").isEqualTo(ScooterStatus.IN_USE);
    }
}
