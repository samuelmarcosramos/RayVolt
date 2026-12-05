package com.rayvolt.backend.acceptance;

import com.rayvolt.backend.support.TestRiders;
import com.jayway.jsonpath.JsonPath;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.repository.UserAccountRepository;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

public class RoleAccessSteps {
    private static final String PASSWORD = "Access-pass-1";
    private static final String FLEET_AND_HUBS = """
            SELECT (SELECT string_agg(id || type || hub_id || status, ',' ORDER BY id) FROM scooters)
                || '|' || (SELECT string_agg(id || name || capacity, ',' ORDER BY id) FROM hubs)""";

    @Autowired MockMvc mvc;
    @Autowired UserAccountRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired JdbcClient jdbc;
    private Long mainGate;
    private Long scooter;
    private String token;
    private String before;
    private int status;

    @Before("@PT-24")
    @After("@PT-24")
    public void clean() {
        jdbc.sql("DELETE FROM trip_bookings").update();
        jdbc.sql("DELETE FROM trips").update();
        jdbc.sql("DELETE FROM maintenance_tickets").update();
        jdbc.sql("DELETE FROM trip_riders WHERE id IN (SELECT id FROM users WHERE email LIKE '%@access.valdren.example')")
                .update();
        jdbc.sql("DELETE FROM users WHERE id NOT IN (SELECT id FROM trip_riders)").update();
        jdbc.sql("DELETE FROM scooter_state_history").update();
        jdbc.sql("DELETE FROM scooter_state").update();
        jdbc.sql("DELETE FROM scooters").update();
        jdbc.sql("DELETE FROM hubs WHERE name = 'Rogue hub'").update();
        token = null;
    }

    @Given("a scooter of type {string} at hub {string}")
    public void scooter(String type, String hub) {
        mainGate = jdbc.sql("SELECT id FROM hubs WHERE name = :name").param("name", hub).query(Long.class).single();
        jdbc.sql("INSERT INTO scooters (type, hub_id, status) VALUES (:type, :hub, 'AVAILABLE')")
                .param("type", type).param("hub", mainGate).update();
        scooter = jdbc.sql("SELECT max(id) FROM scooters").query(Long.class).single();
        before = jdbc.sql(FLEET_AND_HUBS).query(String.class).single();
    }

    @Given("a {string} account is logged in")
    public void loggedIn(String role) throws Exception {
        String email = role.toLowerCase() + "@access.valdren.example";
        UserAccount account = users.save(new UserAccount("Access " + role, email, passwords.encode(PASSWORD),
                Role.valueOf(role), null));
        if (account.getRole() == Role.USER) {
            // A USER is a rider: the rider endpoints look up the trip_riders row with the same id.
            TestRiders.ensureDefaultWorkerPolicy(jdbc);
            jdbc.sql("INSERT INTO trip_riders (id, category, enabled) VALUES (:id, 'WORKER', TRUE)")
                    .param("id", account.getId()).update();
        }
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andReturn().getResponse().getContentAsString();
        token = JsonPath.read(body, "$.token");
    }

    private String fill(String text) {
        return text.replace("{mainGate}", mainGate.toString()).replace("{scooter}", scooter.toString());
    }

    @When("they send {word} to {string} with body {}")
    public void send(String method, String path, String body) throws Exception {
        MockHttpServletRequestBuilder call = request(HttpMethod.valueOf(method), fill(path))
                .contentType(MediaType.APPLICATION_JSON).content(fill(body));
        if (token != null) call.header("Authorization", "Bearer " + token);
        status = mvc.perform(call).andReturn().getResponse().getStatus();
    }

    @When("someone not logged in sends {word} to {string} with body {}")
    public void sendAnonymously(String method, String path, String body) throws Exception {
        token = null;
        send(method, path, body);
    }

    @Then("the response status is {int}")
    public void responseStatus(int expected) {
        assertThat(status).isEqualTo(expected);
    }

    @Then("the fleet and hubs are unchanged")
    public void unchanged() {
        assertThat(jdbc.sql(FLEET_AND_HUBS).query(String.class).single()).isEqualTo(before);
    }
}
