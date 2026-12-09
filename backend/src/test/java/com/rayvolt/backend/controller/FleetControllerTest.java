package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.ImportApiSecurity;
import org.springframework.security.test.context.support.WithMockUser;

import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.Scooter;
import com.rayvolt.backend.model.AvailableScooter;
import com.rayvolt.backend.model.ScooterStatus;
import com.rayvolt.backend.service.FleetService;
import com.rayvolt.backend.service.RiderPolicyService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.util.List;
import java.util.Set;
import java.time.LocalTime;
import com.rayvolt.backend.model.*;
import static com.rayvolt.backend.support.TestTokens.rider;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(FleetController.class)
@ImportApiSecurity
@WithMockUser(roles = "OPERATOR")
@Tag("PT-32")
class FleetControllerTest {
    @Autowired private MockMvc mvc;
    @MockitoBean private com.rayvolt.backend.service.TripRulesService rules;
    @org.junit.jupiter.api.BeforeEach void configuredRules() { when(rules.current()).thenReturn(com.rayvolt.backend.RulesFixture.defaults()); }
    @MockitoBean private RiderPolicyService policies;
    @MockitoBean private FleetService service;
    private final Long id = 1L;
    private final Long hub = 2L;

    /** Riders see the scooters their policy allows: the default 10% minimum and every type. */
    private void riderWithDefaultPolicy() {
        when(policies.forRider(1L)).thenReturn(new TripPolicy(RiderCategory.WORKER, LocalTime.MIN, LocalTime.MIN,
                "Europe/Lisbon", 30, Set.of("Standard", "Cargo", "Patrol")));
    }

    private String request() {
        return "{\"type\":\"Standard\",\"hubId\":" + hub + "}";
    }

    @Test
    void listReturnsEmptyArrayWhenFleetIsEmpty() throws Exception {
        when(service.list()).thenReturn(List.of());
        mvc.perform(get("/api/scooters")).andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @Test
    @Tag("PT-14")
    void availableScootersWithoutTypeReturnsServiceResults() throws Exception {
        riderWithDefaultPolicy();
        when(service.findAvailable(hub, null, 10))
                .thenReturn(List.of(new AvailableScooter(id, "Standard", hub, ScooterStatus.AVAILABLE, 10)));

        mvc.perform(get("/api/scooters/available").with(rider("1")).param("hubId", hub.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id.intValue()))
                .andExpect(jsonPath("$[0].type").value("Standard"))
                .andExpect(jsonPath("$[0].batteryPercent").value(10));
    }

    @Test
    @Tag("PT-426")
    void availableScootersWithoutHubSearchEveryHub() throws Exception {
        riderWithDefaultPolicy();
        when(service.findAvailable(null, null, 10))
                .thenReturn(List.of(new AvailableScooter(id, "Standard", hub, ScooterStatus.AVAILABLE, 60)));

        mvc.perform(get("/api/scooters/available").with(rider("1")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].hubId").value(hub.intValue()));
        verify(service).findAvailable(null, null, 10);
    }

    @Test
    @Tag("PT-14")
    void availableScootersPassOptionalType() throws Exception {
        riderWithDefaultPolicy();
        when(service.findAvailable(hub, "Patrol", 10))
                .thenReturn(List.of(new AvailableScooter(id, "Patrol", hub, ScooterStatus.AVAILABLE, 75)));

        mvc.perform(get("/api/scooters/available").with(rider("1")).param("hubId", hub.toString())
                        .param("type", "Patrol"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("Patrol"))
                .andExpect(jsonPath("$[0].batteryPercent").value(75));
    }

    @Test
    @Tag("PT-14")
    void availableScootersRejectUnknownType() throws Exception {
        riderWithDefaultPolicy();
        when(service.findAvailable(hub, "Foo", 10)).thenThrow(new BadRequestException("Unsupported scooter type"));
        mvc.perform(get("/api/scooters/available").with(rider("1")).param("hubId", hub.toString()).param("type", "Foo"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
        verify(service).findAvailable(hub, "Foo", 10);
    }

    @Test
    @Tag("PT-14")
    void availableScootersReturnUnknownBatteryWhenTelemetryIsMissing() throws Exception {
        riderWithDefaultPolicy();
        when(service.findAvailable(hub, null, 10))
                .thenReturn(List.of(new AvailableScooter(id, "Standard", hub, ScooterStatus.AVAILABLE, null)));
        mvc.perform(get("/api/scooters/available").with(rider("1")).param("hubId", hub.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].batteryPercent").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void listIncludesRetiredScootersForOperatorAndTelemetrySync() throws Exception {
        when(service.list()).thenReturn(List.of(new Scooter(id, "Standard", hub, ScooterStatus.RETIRED)));
        mvc.perform(get("/api/scooters")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id.intValue()))
                .andExpect(jsonPath("$[0].type").value("Standard"))
                .andExpect(jsonPath("$[0].hubId").value(hub.intValue()))
                .andExpect(jsonPath("$[0].status").value("RETIRED"));
    }

    @Test
    void createReturnsLocationAndAvailableScooter() throws Exception {
        when(service.add("Standard", hub)).thenReturn(new Scooter(id, "Standard", hub, ScooterStatus.AVAILABLE));
        mvc.perform(post("/api/scooters").contentType("application/json").content(request()))
                .andExpect(status().isCreated()).andExpect(header().string("Location", "/api/scooters/" + id))
                .andExpect(jsonPath("$.status").value("AVAILABLE"));
    }

    @Test
    void getReturnsScooterAtItsLocation() throws Exception {
        Scooter scooter = new Scooter(id, "Standard", hub, ScooterStatus.AVAILABLE);
        when(service.add("Standard", hub)).thenReturn(scooter);
        when(service.get(id)).thenReturn(scooter);
        String location = mvc.perform(post("/api/scooters").contentType("application/json").content(request()))
                .andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
        mvc.perform(get(location)).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.intValue()))
                .andExpect(jsonPath("$.hubId").value(hub.intValue()));
    }

    @Test
    void getUnknownScooterReturnsProblemDetail() throws Exception {
        when(service.get(999L)).thenThrow(new NotFoundException("Scooter not found"));
        mvc.perform(get("/api/scooters/999")).andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void editReturnsUpdatedScooter() throws Exception {
        when(service.edit(id, "Standard", hub)).thenReturn(new Scooter(id, "Standard", hub, ScooterStatus.AVAILABLE));
        mvc.perform(put("/api/scooters/" + id).contentType("application/json").content(request()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hubId").value(hub.intValue()));
    }

    @Test
    void retirementReturnsNoContent() throws Exception {
        mvc.perform(delete("/api/scooters/" + id)).andExpect(status().isNoContent());
        verify(service).retire(id);
    }

    @Test
    void missingScooterReturnsNotFound() throws Exception {
        doThrow(new NotFoundException("Scooter not found")).when(service).retire(id);
        mvc.perform(delete("/api/scooters/" + id)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Scooter not found"));
    }

    @Test
    void fullHubReturnsConflict() throws Exception {
        when(service.add("Standard", hub)).thenThrow(new ConflictException("Destination hub is full"));
        mvc.perform(post("/api/scooters").contentType("application/json").content(request()))
                .andExpect(status().isConflict());
    }

    @Test
    void invalidRequestsNeverReachService() throws Exception {
        for (String body : new String[]{"{}", "{\"type\":\" \"}",
                "{\"type\":\"Standard\",\"hubId\":\"invalid\"}", "null", "{",
                "{\"type\":\"Standard\",\"hubId\":0}", "{\"type\":\"Standard\",\"hubId\":-1}"}) {
            mvc.perform(post("/api/scooters").contentType("application/json").content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                    .andExpect(jsonPath("$.status").value(400));
        }
        mvc.perform(delete("/api/scooters/invalid")).andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                    .andExpect(jsonPath("$.status").value(400));
        verifyNoInteractions(service);
    }

    @Test
    void authenticatedDiscoveryUsesTheSameMinimumAndTypesAsTripStart() throws Exception {
        TripPolicy policy = new TripPolicy(RiderCategory.WORKER, LocalTime.MIN, LocalTime.MIN,
                "Europe/Lisbon", 30, Set.of("Standard"));
        when(policies.forRider(1L)).thenReturn(policy);
        var defaults = com.rayvolt.backend.RulesFixture.defaults().getValues();
        when(rules.current()).thenReturn(new com.rayvolt.backend.model.TripRules(
                new com.rayvolt.backend.model.RuleValues(20, defaults.graceMinutes(), defaults.overtimeRate(),
                        defaults.noHubFee(), defaults.damageFee(), defaults.speedingFee(), defaults.depositAmount()),
                "synthetic-manager", java.time.Instant.parse("2026-12-08T12:00:00Z")));
        when(service.findAvailable(1L, null, 20)).thenReturn(List.of(
                new AvailableScooter(7L, "Standard", 1L, ScooterStatus.AVAILABLE, 20),
                new AvailableScooter(8L, "Patrol", 1L, ScooterStatus.AVAILABLE, 80)));
        mvc.perform(get("/api/scooters/available").param("hubId", "1").with(rider("1")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(7));
        verify(service).findAvailable(1L, null, 20);
    }
}
