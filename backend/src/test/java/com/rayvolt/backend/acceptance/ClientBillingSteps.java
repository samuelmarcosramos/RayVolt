package com.rayvolt.backend.acceptance;

import com.rayvolt.backend.support.BillingTestData;
import com.jayway.jsonpath.JsonPath;
import io.cucumber.java.After;
import io.cucumber.java.en.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class ClientBillingSteps {
    @Autowired JdbcClient jdbc;
    @Autowired Clock clock;
    @Autowired MockMvc mvc;
    String response;
    @Given("billing trips across two months, hubs, rider categories and scooter types")
    public void seed() {
        BillingTestData.seed(jdbc);
        ((AdjustableClock)clock).set(Instant.parse("2026-12-31T23:59:59Z"));
    }
    @After("@PT-100") public void clean() {
        BillingTestData.clear(jdbc); ((AdjustableClock)clock).set(LifecycleSpringConfiguration.NOW);
    }
    @When("the client manager reads current billing")
    public void current() throws Exception { read("/api/billing"); }
    @When("the client manager selects billing month {string}")
    public void selected(String month) throws Exception { read("/api/billing?month="+month); }
    private void read(String path) throws Exception {
        response=mvc.perform(get(path).with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CLIENT_MANAGER"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }
    @Then("the bill for {string} is {bigdecimal} km and {bigdecimal} EUR")
    public void total(String month,BigDecimal km,BigDecimal amount) {
        assertThat((String)JsonPath.read(response,"$.month")).isEqualTo(month);
        assertThat(new BigDecimal(JsonPath.read(response,"$.kmRidden").toString())).isEqualByComparingTo(km);
        assertThat(new BigDecimal(JsonPath.read(response,"$.amountOwed").toString())).isEqualByComparingTo(amount);
    }
    @Then("every billing breakdown sums to its monthly total")
    public void reconciles() {
        for(String group:List.of("byHub","byRole","byScooterType")) {
            for(String measure:List.of("kmRidden","amountOwed")) {
                List<Number> values=JsonPath.read(response,"$."+group+"[*]."+measure);
                assertThat(values.stream().map(x->new BigDecimal(x.toString())).reduce(BigDecimal.ZERO,BigDecimal::add))
                        .as(group+" reconciles "+measure).isEqualByComparingTo(JsonPath.read(response,"$."+measure).toString());
            }
        }
    }
    @Then("the billing breakdowns are empty")
    public void empty() {
        for(String group:List.of("byHub","byRole","byScooterType")) {
            assertThat((List<?>)JsonPath.read(response,"$."+group)).isEmpty();
        }
    }
    @Then("unfinished, cancelled and next-month trips do not change the bill")
    public void completedOnly() { total("2026-12",new BigDecimal("6.55"),new BigDecimal("0.96")); }
}
