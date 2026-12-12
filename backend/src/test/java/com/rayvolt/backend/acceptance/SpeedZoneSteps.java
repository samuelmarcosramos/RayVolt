package com.rayvolt.backend.acceptance;

import com.jayway.jsonpath.JsonPath;
import com.rayvolt.backend.model.Role;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/** Steps for the speed limit of each zone (PT-68). */
public class SpeedZoneSteps {
    /** Limits seeded by V19, restored around each scenario. */
    static final Map<String, Integer> SEEDED = Map.of("Gate plaza", 10, "Production yard", 10,
            "Loading docks", 15, "Office square", 15);

    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;
    private MvcResult result;

    static void restoreSeededLimits(JdbcClient jdbc) {
        SEEDED.forEach((name, limit) -> jdbc.sql("UPDATE speed_zones SET speed_limit_kmh = :limit WHERE name = :name")
                .param("limit", limit).param("name", name).update());
    }

    @Before("@PT-68")
    @After("@PT-68")
    public void clean() {
        restoreSeededLimits(jdbc);
    }

    private static RequestPostProcessor manager() {
        return jwt().jwt(token -> token.subject("1"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + Role.CLIENT_MANAGER));
    }

    private Long zoneId(String name) {
        return jdbc.sql("SELECT id FROM speed_zones WHERE name = :name").param("name", name).query(Long.class).single();
    }

    @Given("a client manager is signed in to set the zone speed limits")
    public void managerSignedIn() {
        // The manager's token is added to each request.
    }

    @When("the client manager reads the speed zones")
    public void readZones() throws Exception {
        result = mvc.perform(get("/api/rules/zones").with(manager())).andReturn();
    }

    @Then("the speed zones are Gate plaza, Production yard, Loading docks and Office square")
    public void zoneNames() throws Exception {
        assertThat(result.getResponse().getStatus()).as("Read speed zones").isEqualTo(200);
        List<String> names = JsonPath.read(result.getResponse().getContentAsString(), "$[*].name");
        assertThat(names).containsExactly("Gate plaza", "Production yard", "Loading docks", "Office square");
    }

    @Then("every speed zone has a centre, a radius and a speed limit between 5 and 25 km\\/h")
    public void zoneAreas() throws Exception {
        String body = result.getResponse().getContentAsString();
        List<Number> lats = JsonPath.read(body, "$[*].lat");
        List<Number> lons = JsonPath.read(body, "$[*].lon");
        List<Integer> radii = JsonPath.read(body, "$[*].radiusMeters");
        List<Integer> limits = JsonPath.read(body, "$[*].speedLimitKmh");
        assertThat(lats).as("Zone centre latitude").hasSize(4).allSatisfy(lat -> assertThat(lat.doubleValue()).isBetween(40.59, 40.62));
        assertThat(lons).as("Zone centre longitude").hasSize(4).allSatisfy(lon -> assertThat(lon.doubleValue()).isBetween(-8.73, -8.71));
        assertThat(radii).as("Zone radius in metres").hasSize(4).allSatisfy(radius -> assertThat(radius).isPositive());
        assertThat(limits).as("Zone speed limit").hasSize(4).allSatisfy(limit -> assertThat(limit).isBetween(5, 25));
    }

    @When("the client manager sets the speed limit of {string} to {int} km\\/h")
    public void setLimit(String zone, int kmh) throws Exception {
        setLimit(zoneId(zone), kmh);
    }

    @When("the client manager sets the speed limit of an unknown zone to {int} km\\/h")
    public void setUnknownLimit(int kmh) throws Exception {
        setLimit(999_999L, kmh);
    }

    private void setLimit(Long id, int kmh) throws Exception {
        result = mvc.perform(put("/api/rules/zones/" + id + "/speed-limit").with(manager())
                .contentType(MediaType.APPLICATION_JSON).content("{\"speedLimitKmh\":" + kmh + "}")).andReturn();
    }

    @Then("the speed limit outcome is {}")
    public void outcome(String outcome) throws Exception {
        int status = result.getResponse().getStatus();
        if ("saved".equals(outcome)) {
            assertThat(status).as("Speed limit request").isEqualTo(200);
        } else {
            assertThat(status).as("Speed limit request").isIn(400, 404);
            assertThat(JsonPath.<String>read(result.getResponse().getContentAsString(), "$.detail")).isEqualTo(outcome);
        }
    }

    @Then("the speed limit of {string} is {int} km\\/h")
    public void storedLimit(String zone, int kmh) throws Exception {
        MvcResult list = mvc.perform(get("/api/rules/zones").with(manager())).andReturn();
        List<Integer> stored = JsonPath.read(list.getResponse().getContentAsString(),
                "$[?(@.name == '" + zone + "')].speedLimitKmh");
        assertThat(stored).as("Speed limit of " + zone).containsExactly(kmh);
    }
}
