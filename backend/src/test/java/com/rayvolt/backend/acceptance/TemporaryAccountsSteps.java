package com.rayvolt.backend.acceptance;

import com.jayway.jsonpath.JsonPath;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import com.rayvolt.backend.service.CommandService;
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
import java.util.Set;
import static com.rayvolt.backend.acceptance.LifecycleSpringConfiguration.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

public class TemporaryAccountsSteps {
    private static final String DOMAIN = "@temporary.valdren.example";
    private static final String ADMIN = "admin" + DOMAIN;
    private static final String CONTRACTOR = "contractor" + DOMAIN;
    private static final String PASSWORD = "Temporary-pass-1";

    @Autowired MockMvc mvc;
    @Autowired Clock clock;
    @Autowired JdbcClient jdbc;
    @Autowired CommandService commands;
    @Autowired UserAccountRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired TripPolicyRepository policies;
    @Autowired ScooterRepository scooters;
    @Autowired ScooterStateRepository states;
    @Autowired TripRepository trips;
    private String adminToken;
    private String contractorToken;
    private Long scooterId;
    private MvcResult result;

    @Before("@PT-11")
    @After("@PT-11")
    public void clean() {
        ((AdjustableClock) clock).set(NOW);
        RideTestData.clear(jdbc, commands);
        jdbc.sql("DELETE FROM users WHERE email LIKE :pattern").param("pattern", "%" + DOMAIN).update();
    }

    private void setTime(String instant) {
        ((AdjustableClock) clock).set(Instant.parse(instant));
    }

    private MvcResult login(String email) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}")).andReturn();
    }

    private static String detail(MvcResult response) throws Exception {
        return JsonPath.read(response.getResponse().getContentAsString(), "$.detail");
    }

    private MvcResult createAccount(String category, String endDate) throws Exception {
        String end = endDate == null ? "null" : "\"" + endDate + "\"";
        return mvc.perform(post("/api/users").header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Temporary " + category + "\",\"email\":\"" + CONTRACTOR + "\",\"password\":\""
                        + PASSWORD + "\",\"role\":\"USER\",\"riderCategory\":\"" + category + "\",\"endDate\":" + end
                        + "}")).andReturn();
    }

    private MvcResult asContractor(String path, String body) throws Exception {
        return mvc.perform(post(path).header("Authorization", "Bearer " + contractorToken)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
    }

    @Given("an admin is logged in to manage temporary accounts")
    public void adminLoggedIn() throws Exception {
        users.save(new UserAccount("Temporary Admin", ADMIN, passwords.encode(PASSWORD), Role.ADMIN, null));
        adminToken = JsonPath.read(login(ADMIN).getResponse().getContentAsString(), "$.token");
    }

    @Given("today is {string}")
    public void today(String day) {
        assertThat(LocalDate.now(clock)).as("Scenario date").isEqualTo(LocalDate.parse(day));
    }

    @When("the admin creates a {word} account ending {string}")
    public void createsEnding(String category, String endDate) throws Exception {
        result = createAccount(category, endDate);
    }

    @When("the admin creates a {word} account without an end date")
    public void createsWithoutEnd(String category) throws Exception {
        result = createAccount(category, null);
    }

    @Given("the admin created a {word} account ending {string}")
    public void createdEnding(String category, String endDate) throws Exception {
        createsEnding(category, endDate);
        assertThat(result.getResponse().getStatus()).as("Account creation").isEqualTo(201);
    }

    @Then("the account is created ending {string} with rider category {word}")
    public void created(String endDate, String category) throws Exception {
        assertThat(result.getResponse().getStatus()).as("Create status").isEqualTo(201);
        String body = result.getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(body, "$.endDate")).isEqualTo(endDate);
        assertThat(JsonPath.<String>read(body, "$.riderCategory")).isEqualTo(category);
        assertThat(users.findByEmail(CONTRACTOR).orElseThrow().getEndDate()).isEqualTo(LocalDate.parse(endDate));
    }

    @Then("the account is marked as paying a deposit")
    public void paysDeposit() throws Exception {
        assertThat(JsonPath.<Boolean>read(result.getResponse().getContentAsString(), "$.paysDeposit"))
                .as("Contractors and visitors pay a deposit").isTrue();
        MvcResult list = mvc.perform(get("/api/users").header("Authorization", "Bearer " + adminToken)).andReturn();
        assertThat(JsonPath.<java.util.List<Boolean>>read(list.getResponse().getContentAsString(),
                "$[?(@.email == '" + CONTRACTOR + "')].paysDeposit")).as("Listed as paying a deposit").containsExactly(true);
    }

    @Then("the account outcome is {}")
    public void accountOutcome(String outcome) throws Exception {
        if ("created".equals(outcome)) {
            assertThat(result.getResponse().getStatus()).as("Create status").isEqualTo(201);
        } else {
            assertThat(result.getResponse().getStatus()).as("Rejected status").isEqualTo(400);
            assertThat(detail(result)).isEqualTo(outcome);
            assertThat(users.findByEmail(CONTRACTOR)).as("Rejected account is not stored").isEmpty();
        }
    }

    @Then("no temporary account was created")
    public void noAccount() {
        assertThat(users.findByEmail(CONTRACTOR)).isEmpty();
    }

    @Given("the contractor logged in at {string}")
    public void contractorLoggedIn(String instant) throws Exception {
        setTime(instant);
        MvcResult login = login(CONTRACTOR);
        assertThat(login.getResponse().getStatus()).as("Contractor login before the end").isEqualTo(200);
        contractorToken = JsonPath.read(login.getResponse().getContentAsString(), "$.token");
    }

    @Given("an available scooter at the Main Gate")
    public void availableScooter() {
        Long hubId = jdbc.sql("SELECT id FROM hubs WHERE name = 'Main Gate'").query(Long.class).single();
        policies.save(new TripPolicy(RiderCategory.CONTRACTOR, LocalTime.MIN, LocalTime.MIN,
                "Europe/Lisbon", 10, 30, new BigDecimal("0.50"), Set.of("Standard")));
        scooterId = scooters.save(new Scooter("Standard", hubId)).getId();
        states.save(new ScooterState(new TelemetryReading(scooterId, clock.instant(), 80, true, 0, hubId,
                40, -8, PositionStatus.AT_HUB, false), clock.instant()));
    }

    @When("the time is {string}")
    public void time(String instant) { setTime(instant); }

    @Then("the contractor login outcome is {}")
    public void loginOutcome(String outcome) throws Exception {
        MvcResult login = login(CONTRACTOR);
        if ("success".equals(outcome)) {
            assertThat(login.getResponse().getStatus()).as("Login on the end date").isEqualTo(200);
        } else {
            assertThat(login.getResponse().getStatus()).as("Login after the end date").isEqualTo(401);
            assertThat(detail(login)).isEqualTo(outcome);
        }
    }

    @Then("the contractor booking request returns {int}")
    public void booking(int status) throws Exception {
        assertThat(asContractor("/api/bookings", "{\"scooterId\":" + scooterId + "}").getResponse().getStatus())
                .as("Booking with the session opened before the end").isEqualTo(status);
    }

    @Then("the contractor trip start request returns {int}")
    public void tripStart(int status) throws Exception {
        assertThat(asContractor("/api/trips", "{\"scooterId\":" + scooterId + "}").getResponse().getStatus())
                .as("Trip start after the end date").isEqualTo(status);
    }

    @Then("the contractor open session is rejected with {int}")
    public void openSession(int status) throws Exception {
        assertThat(mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + contractorToken))
                .andReturn().getResponse().getStatus()).as("Session opened before the end date").isEqualTo(status);
    }

    @Then("no trip was started")
    public void noTrip() {
        assertThat(trips.count()).as("Trips").isZero();
    }
}
