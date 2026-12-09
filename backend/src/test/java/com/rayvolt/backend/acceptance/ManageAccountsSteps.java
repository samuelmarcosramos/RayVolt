package com.rayvolt.backend.acceptance;

import com.jayway.jsonpath.JsonPath;
import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.repository.UserAccountRepository;
import com.rayvolt.backend.service.UserService;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

public class ManageAccountsSteps {
    private static final String PASSWORD = "Accept-pass-1";

    @Autowired MockMvc mvc;
    @Autowired UserAccountRepository users;
    @Autowired UserService service;
    @Autowired PasswordEncoder passwords;
    @Autowired JdbcClient jdbc;
    private final Map<String, String> tokens = new HashMap<>();
    private MvcResult result;
    private List<Integer> rejections;
    private List<Boolean> demotions;
    private String usersBefore;

    @Before("@PT-10")
    @After("@PT-10")
    public void cleanUsers() {
        jdbc.sql("DELETE FROM trip_riders WHERE id IN (SELECT id FROM users WHERE email LIKE '%@valdren.example')")
                .update();
        // Tickets left by other features reference technician accounts.
        jdbc.sql("DELETE FROM maintenance_tickets").update();
        jdbc.sql("DELETE FROM users WHERE id NOT IN (SELECT id FROM trip_riders)").update();
        tokens.clear();
    }

    private MvcResult login(String email) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}")).andReturn();
    }

    private String roleOf(String token) throws Exception {
        MvcResult me = mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token)).andReturn();
        assertThat(me.getResponse().getStatus()).as("Current user status").isEqualTo(200);
        return JsonPath.read(me.getResponse().getContentAsString(), "$.role");
    }

    private MockHttpServletRequestBuilder withToken(MockHttpServletRequestBuilder request, String email) {
        String token = tokens.get(email);
        return token == null ? request : request.header("Authorization", "Bearer " + token);
    }

    private MvcResult create(String asEmail, String name, String email, String role) throws Exception {
        return mvc.perform(withToken(post("/api/users"), asEmail).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\",\"email\":\"" + email + "\",\"password\":\"" + PASSWORD
                        + "\",\"role\":\"" + role + "\"" + riderCategory(role) + "}")).andReturn();
    }

    /** USER accounts are riders, so they need a rider category. */
    private static String riderCategory(String role) {
        return "USER".equals(role) ? ",\"riderCategory\":\"WORKER\"" : "";
    }

    private Long idOf(String email) {
        return users.findByEmail(email).orElseThrow().getId();
    }

    private String snapshot() {
        return jdbc.sql("SELECT string_agg(email || ':' || role, ',' ORDER BY email) FROM users")
                .query(String.class).single();
    }

    @Given("the admin {string} is logged in")
    public void adminLoggedIn(String email) throws Exception {
        users.save(new UserAccount("Site Admin", email, passwords.encode(PASSWORD), Role.ADMIN, null));
        loggedIn(email);
        tokens.put("admin", tokens.get(email));
    }

    @Given("{string} is logged in")
    public void loggedIn(String email) throws Exception {
        MvcResult login = login(email);
        assertThat(login.getResponse().getStatus()).as("Login of " + email).isEqualTo(200);
        tokens.put(email, JsonPath.read(login.getResponse().getContentAsString(), "$.token"));
    }

    @When("the admin creates {string} with email {string} and role {word}")
    public void adminCreates(String name, String email, String role) throws Exception {
        result = create("admin", name, email, role);
    }

    @Given("the admin created {string} with email {string} and role {word}")
    public void adminCreated(String name, String email, String role) throws Exception {
        adminCreates(name, email, role);
        assertThat(result.getResponse().getStatus()).as("Account creation").isEqualTo(201);
    }

    @Then("the account is created with role {word}")
    public void created(String role) throws Exception {
        assertThat(result.getResponse().getStatus()).as("Create status").isEqualTo(201);
        assertThat(JsonPath.<String>read(result.getResponse().getContentAsString(), "$.role")).isEqualTo(role);
    }

    @Then("{string} can log in with role {word}")
    public void canLogIn(String email, String role) throws Exception {
        MvcResult login = login(email);
        assertThat(login.getResponse().getStatus()).as("New account logs in").isEqualTo(200);
        assertThat(JsonPath.<String>read(login.getResponse().getContentAsString(), "$.user.role")).isEqualTo(role);
    }

    @Then("the request is rejected with {int} {string}")
    public void rejected(int status, String detail) throws Exception {
        assertThat(result.getResponse().getStatus()).isEqualTo(status);
        assertThat(JsonPath.<String>read(result.getResponse().getContentAsString(), "$.detail")).isEqualTo(detail);
    }

    @Then("only one account uses {string} and it has role {word}")
    public void onlyOne(String email, String role) {
        List<String> roles = jdbc.sql("SELECT role FROM users WHERE LOWER(email) = LOWER(:email)")
                .param("email", email).query(String.class).list();
        assertThat(roles).containsExactly(role);
    }

    @When("the admin changes the role of {string} to {word}")
    public void changeRole(String email, String role) throws Exception {
        result = mvc.perform(withToken(put("/api/users/" + idOf(email) + "/role"), "admin")
                .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"" + role + "\"}")).andReturn();
        assertThat(result.getResponse().getStatus()).as("Role change").isEqualTo(200);
    }

    @Then("the open session of {string} still has role {word}")
    public void openSession(String email, String role) throws Exception {
        assertThat(roleOf(tokens.get(email))).as("Role in the token issued before the change").isEqualTo(role);
    }

    @Then("after logging in again {string} has role {word}")
    public void nextLogin(String email, String role) throws Exception {
        loggedIn(email);
        assertThat(roleOf(tokens.get(email))).as("Role after the next login").isEqualTo(role);
    }

    @When("{string} tries to create an account and to change a role")
    public void triesAsUser(String email) throws Exception {
        tryAccountChanges(email, idOf(email));
    }

    @When("someone who is not logged in tries to create an account and to change a role")
    public void triesAnonymously() throws Exception {
        tryAccountChanges("nobody", idOf("admin@valdren.example"));
    }

    /** Tries to create an admin and to make {@code target} an admin, using {@code email}'s token if any. */
    private void tryAccountChanges(String email, Long target) throws Exception {
        usersBefore = snapshot();
        int create = create(email, "Intruder", "intruder@valdren.example", "ADMIN").getResponse().getStatus();
        int change = mvc.perform(withToken(put("/api/users/" + target + "/role"), email)
                .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"ADMIN\"}"))
                .andReturn().getResponse().getStatus();
        rejections = List.of(create, change);
    }

    @Then("both requests are rejected with {int}")
    public void bothRejected(int status) {
        assertThat(rejections).containsExactly(status, status);
    }

    @Then("no account or role was changed")
    public void unchanged() {
        assertThat(snapshot()).isEqualTo(usersBefore);
    }

    @When("both admins are demoted to USER at the same time")
    public void concurrentDemotion() throws Exception {
        List<Long> admins = List.of(idOf("admin@valdren.example"), idOf("second@valdren.example"));
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            List<Future<Boolean>> results = new ArrayList<>();
            for (Long id : admins) {
                results.add(executor.submit(() -> {
                    if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Start timed out");
                    try { service.changeRole(id, Role.USER); return true; }
                    catch (ConflictException exception) { return false; }
                }));
            }
            start.countDown();
            demotions = new ArrayList<>();
            for (Future<Boolean> future : results) demotions.add(future.get(10, TimeUnit.SECONDS));
        }
    }

    @Then("exactly one demotion succeeds and one admin remains")
    public void oneAdminRemains() {
        assertThat(demotions).containsExactlyInAnyOrder(true, false);
        assertThat(users.countByRole(Role.ADMIN)).as("Admins left").isEqualTo(1);
    }
}
