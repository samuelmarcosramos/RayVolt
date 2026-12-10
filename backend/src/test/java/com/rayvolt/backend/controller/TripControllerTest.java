package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.ImportApiSecurity;
import org.springframework.security.test.context.support.WithMockUser;

import com.rayvolt.backend.errors.*;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.service.TripEndService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.math.BigDecimal;
import java.time.Instant;
import static com.rayvolt.backend.support.TestTokens.rider;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(TripController.class)
@ImportApiSecurity
@WithMockUser(roles = "USER")
@Tag("PT-17")
class TripControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean TripEndService service;

    @Test
    void endReturnsSavedTelemetryAndCharges() throws Exception {
        Instant now = Instant.parse("2026-11-25T10:00:00Z");
        Trip trip = new Trip(7L, now.minusSeconds(60), 1L, 0, 30, BigDecimal.ONE);
        trip.end(now, new ScooterState(new TelemetryReading(7L, now, 80, false, 0,
                null, 40, -8, PositionStatus.OUTSIDE_HUB, false), now), null);
        when(service.endForRider(3L, 1L)).thenReturn(trip);
        mvc.perform(post("/api/trips/3/end").with(rider("1"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.endedAt").value(now.toString()))
                .andExpect(jsonPath("$.endLat").value(40))
                .andExpect(jsonPath("$.kmRidden").value(0))
                .andExpect(jsonPath("$.noHubCharge").value(5));
    }

    @Test
    void unknownTripReturns404() throws Exception {
        when(service.endForRider(3L, 1L)).thenThrow(new NotFoundException("Trip not found"));
        mvc.perform(post("/api/trips/3/end").with(rider("1"))).andExpect(status().isNotFound());
    }

    @Test
    void movingTelemetryReturns409WithARetryMessage() throws Exception {
        when(service.endForRider(3L, 1L)).thenThrow(new ConflictException("Wait for stationary telemetry before ending the trip"));
        mvc.perform(post("/api/trips/3/end").with(rider("1"))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Wait for stationary telemetry before ending the trip"));
    }

    @Test
    void repeatedEndReturns409() throws Exception {
        when(service.endForRider(3L, 1L)).thenThrow(new ConflictException("Trip has already ended"));
        mvc.perform(post("/api/trips/3/end").with(rider("1"))).andExpect(status().isConflict());
    }
}
