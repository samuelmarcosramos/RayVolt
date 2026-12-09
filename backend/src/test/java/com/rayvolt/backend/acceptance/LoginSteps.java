package com.rayvolt.backend.acceptance;

import com.jayway.jsonpath.JsonPath;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.repository.UserAccountRepository;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import java.time.LocalDate;
import java.time.ZoneOffset;
import static com.rayvolt.backend.acceptance.LifecycleSpringConfiguration.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

public class LoginSteps {
    @Autowired MockMvc mvc;
    @Autowired UserAccountRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired JdbcClient jdbc;
    private MvcResult login;
    private String token;

    @Before("@PT-9")
    @After("@PT-9")
    public void cleanUsers() {
        jdbc.sql("DELETE FROM users WHERE id NOT IN (SELECT id FROM trip_riders)").update();
        token = null;
    }

    @Given("an account {string} with password {string} and role {word}")
    public void account(String email, String password, String role) {
        users.save(new UserAccount("Ana Worker", email, passwords.encode(password), Role.valueOf(role), null));
    }

    @Given("the account ends {int} days from today")
    public void accountEnds(int days) {
        LocalDate endDate = LocalDate.ofInstant(NOW, ZoneOffset.UTC).plusDays(days);
        jdbc.sql("UPDATE users SET end_date = :endDate WHERE id NOT IN (SELECT id FROM trip_riders)").param("endDate", endDate).update();
    }

    @When("{string} logs in with password {string}")
    public void logIn(String email, String password) throws Exception {
        login = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}")).andReturn();
    }

    @Given("{string} is logged in with password {string}")
    public void loggedIn(String email, String password) throws Exception {
        logIn(email, password);
        token = JsonPath.read(login.getResponse().getContentAsString(), "$.token");
    }

    @When("the user logs out")
    public void logOut() {
        // Tokens are stateless: logging out means the client discards its token.
        token = null;
    }

    @Then("the login succeeds with role {word}")
    public void succeeds(String role) throws Exception {
        assertThat(login.getResponse().getStatus()).as("Login status").isEqualTo(200);
        String body = login.getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(body, "$.user.role")).isEqualTo(role);
        token = JsonPath.read(body, "$.token");
        assertThat(token).as("Issued token").isNotBlank();
    }

    @Then("the token identifies {string} as the current user")
    public void currentUser(String email) throws Exception {
        MvcResult me = mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token)).andReturn();
        assertThat(me.getResponse().getStatus()).as("Current user status").isEqualTo(200);
        assertThat(JsonPath.<String>read(me.getResponse().getContentAsString(), "$.email")).isEqualTo(email);
    }

    @Then("the login is rejected with {string}")
    public void rejected(String message) throws Exception {
        assertThat(login.getResponse().getStatus()).as("Login status").isEqualTo(401);
        String body = login.getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(body, "$.detail")).isEqualTo(message);
        assertThat(body).as("No token for a rejected login").doesNotContain("\"token\"");
    }

    @Then("the login outcome is {}")
    public void outcome(String outcome) throws Exception {
        if (outcome.equals("success")) {
            succeeds("OPERATOR");
        } else {
            rejected(outcome);
        }
    }

    @Then("the current user request is rejected with {int}")
    public void currentRejected(int status) throws Exception {
        MvcResult me = token == null ? mvc.perform(get("/api/auth/me")).andReturn()
                : mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token)).andReturn();
        assertThat(me.getResponse().getStatus()).isEqualTo(status);
    }
}
