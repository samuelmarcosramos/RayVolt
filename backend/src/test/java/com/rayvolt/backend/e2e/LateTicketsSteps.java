package com.rayvolt.backend.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.ReducedMotion;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.repository.UserAccountRepository;
import io.cucumber.java.After;
import io.cucumber.java.AfterAll;
import io.cucumber.java.Before;
import io.cucumber.java.BeforeAll;
import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.cucumber.spring.CucumberContextConfiguration;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import org.assertj.core.api.Assertions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;

@CucumberContextConfiguration
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.web.resources.static-locations=file:../frontend/dist/")
public class LateTicketsSteps {
    private static final Path FRONTEND_BUILD = Path.of("../frontend/dist/index.html");
    private static final String TECHNICIAN = "pt43-technician@e2e.valdren.example";
    private static Playwright playwright;
    private static Browser browser;

    @LocalServerPort private int port;
    @Autowired private UserAccountRepository users;
    @Autowired private PasswordEncoder passwords;
    @Autowired private JdbcClient jdbc;

    private final Map<Integer, Long> ticketOfScooter = new HashMap<>();
    private final Map<Integer, Long> scooterIds = new HashMap<>();
    private BrowserContext context;
    private Page page;
    private Instant now;

    @BeforeAll
    public static void startBrowser() {
        Assertions.assertThat(FRONTEND_BUILD)
                .as("Build the frontend first: cd frontend && npm ci && npm run build")
                .exists();
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }

    @AfterAll
    public static void stopBrowser() {
        browser.close();
        playwright.close();
    }

    @Before
    public void emptyTicketsAndNewBrowser() {
        jdbc.sql("DELETE FROM trip_bookings").update();
        jdbc.sql("DELETE FROM trips").update();
        jdbc.sql("DELETE FROM scooter_state_history").update();
        jdbc.sql("DELETE FROM maintenance_tickets").update();
        jdbc.sql("DELETE FROM users WHERE email LIKE 'pt43-%@e2e.valdren.example'").update();
        jdbc.sql("DELETE FROM scooters").update();
        now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        context = browser.newContext(new Browser.NewContextOptions().setReducedMotion(ReducedMotion.REDUCE));
        page = context.newPage();
        page.clock().setFixedTime(now.toEpochMilli());
    }

    @After
    public void closeBrowser() {
        context.close();
    }

    @ParameterType("(\\d+) (hours?|minutes?)")
    public Duration span(String amount, String unit) {
        long value = Long.parseLong(amount);
        return unit.startsWith("hour") ? Duration.ofHours(value) : Duration.ofMinutes(value);
    }

    @Given("an open ticket for scooter {int} whose SLA deadline passed {span} ago")
    public void openTicketPastDeadline(int scooter, Duration ago) {
        addTicket(scooter, "OPEN", now.minus(ago));
    }

    @Given("an in progress ticket for scooter {int} whose SLA deadline passed {span} ago")
    public void inProgressTicketPastDeadline(int scooter, Duration ago) {
        addTicket(scooter, "IN_PROGRESS", now.minus(ago));
    }

    @Given("an open ticket for scooter {int} whose SLA deadline is in {span}")
    public void openTicketBeforeDeadline(int scooter, Duration left) {
        addTicket(scooter, "OPEN", now.plus(left));
    }

    @When("the operator opens the tickets view")
    public void operatorOpensTicketsView() {
        E2eLogin.as(page, port, Role.OPERATOR, users, passwords);
        page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("Fleet").setExact(true)).click();
        page.getByRole(AriaRole.GROUP, new Page.GetByRoleOptions().setName("Fleet view"))
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Tickets").setExact(true))
                .click();
    }

    @Then("the operator sees the tickets for scooter {int}, scooter {int} and scooter {int}")
    public void operatorSeesTickets(int first, int second, int third) {
        for (int scooter : new int[] {first, second, third}) {
            assertThat(card(scooter)).isVisible();
            assertThat(card(scooter).locator("dt:text-is('Scooter') + dd"))
                    .hasText("#" + scooterIds.get(scooter) + " · Standard");
        }
        assertThat(page.getByRole(AriaRole.ARTICLE)).hasCount(3);
    }

    @Then("the ticket for scooter {int} is marked as late with {string}")
    public void ticketIsLate(int scooter, String text) {
        assertThat(card(scooter)).containsText(text);
    }

    @Then("the ticket for scooter {int} is not marked as late")
    public void ticketIsNotLate(int scooter) {
        assertThat(card(scooter)).isVisible();
        assertThat(card(scooter)).not().containsText("Late by");
    }

    @Then("the ticket for scooter {int} is marked as {string}")
    public void ticketIsMarked(int scooter, String text) {
        assertThat(card(scooter)).containsText(text);
    }

    @Then("the ticket for scooter {int} is not marked as {string}")
    public void ticketIsNotMarked(int scooter, String text) {
        assertThat(card(scooter)).isVisible();
        assertThat(card(scooter)).not().containsText(text);
    }

    @Then("the ticket for scooter {int} shows {string}")
    public void ticketShows(int scooter, String text) {
        assertThat(card(scooter)).containsText(text);
    }

    @Then("the {string} box shows {int}")
    public void boxShows(String label, int value) {
        assertThat(page.getByRole(AriaRole.ARTICLE)).hasCount(ticketOfScooter.size());
        assertThat(page.locator("dt:text-is('" + label + "') + dd")).hasText(String.valueOf(value));
    }

    private Locator card(int scooter) {
        return page.getByRole(AriaRole.ARTICLE,
                new Page.GetByRoleOptions().setName("Ticket #" + ticketOfScooter.get(scooter) + " · Repair"));
    }

    private void addTicket(int scooter, String status, Instant deadline) {
        jdbc.sql("INSERT INTO scooters (type, hub_id, status) VALUES ('Standard', 1, 'MAINTENANCE')").update();
        Long scooterId = jdbc.sql("SELECT max(id) FROM scooters").query(Long.class).single();
        Long technicianId = null;
        if ("IN_PROGRESS".equals(status)) {
            E2eLogin.account(users, passwords, TECHNICIAN, Role.TECHNICIAN, null);
            technicianId = users.findByEmail(TECHNICIAN).orElseThrow().getId();
        }
        jdbc.sql("""
                INSERT INTO maintenance_tickets
                    (scooter_id, ticket_type, description, priority, created_at, sla_deadline,
                     assigned_technician_id, status)
                VALUES (:scooterId, 'REPAIR', 'Synthetic SLA issue', 'MEDIUM', :createdAt, :deadline,
                        :technicianId, :status)
                """)
                .param("scooterId", scooterId)
                .param("createdAt", deadline.minus(Duration.ofHours(24)).atOffset(ZoneOffset.UTC))
                .param("deadline", deadline.atOffset(ZoneOffset.UTC))
                .param("technicianId", technicianId)
                .param("status", status)
                .update();
        Long ticketId = jdbc.sql("SELECT id FROM maintenance_tickets WHERE scooter_id = :scooterId")
                .param("scooterId", scooterId).query(Long.class).single();
        scooterIds.put(scooter, scooterId);
        ticketOfScooter.put(scooter, ticketId);
    }
}
