package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.ImportApiSecurity;
import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.service.TripEndService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.math.BigDecimal;
import java.time.Instant;
import static com.rayvolt.backend.support.TestTokens.rider;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(TripController.class)
@ImportApiSecurity
@WithMockUser(roles = "USER")
@Tag("PT-37")
class TripReportDamageControllerTest {
    private static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");
    @Autowired MockMvc mvc;
    @MockitoBean TripEndService service;

    private Trip endedTrip() {
        Trip trip = new Trip(7L, NOW.minusSeconds(60), 1L, 0, 30, BigDecimal.ONE);
        trip.end(NOW, new ScooterState(new TelemetryReading(7L, NOW, 80, false, 0,
                2L, 40, -8, PositionStatus.AT_HUB, false), NOW), 2L);
        return trip;
    }

    private org.springframework.test.web.servlet.ResultActions end(String body) throws Exception {
        return mvc.perform(post("/api/trips/3/end").with(rider("1"))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void damageReportPassesTheDescriptionToTheService() throws Exception {
        when(service.endForRider(3L, 1L, new DamageReport("Front brake does not work"))).thenReturn(endedTrip());
        end("{\"reportDamage\": true, \"damageDescription\": \"Front brake does not work\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.endedAt").value(NOW.toString()));
        verify(service).endForRider(3L, 1L, new DamageReport("Front brake does not work"));
        verify(service, never()).endForRider(anyLong(), anyLong());
    }

    @Test
    void descriptionIsStrippedBeforeReachingTheService() throws Exception {
        when(service.endForRider(eq(3L), eq(1L), any(DamageReport.class))).thenReturn(endedTrip());
        end("{\"reportDamage\": true, \"damageDescription\": \"  Flat tyre  \"}").andExpect(status().isOk());
        verify(service).endForRider(3L, 1L, new DamageReport("Flat tyre"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"reportDamage\": true, \"damageDescription\": \"\"}",
            "{\"reportDamage\": true, \"damageDescription\": \"   \"}",
            "{\"reportDamage\": true, \"damageDescription\": null}",
            "{\"reportDamage\": true}"})
    void damageReportWithoutDescriptionReturns400AndNeverEndsTheTrip(String body) throws Exception {
        end(body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Describe the damage to report it"));
        verifyNoInteractions(service);
    }

    @Test
    void descriptionOfExactly500CharactersIsAccepted() throws Exception {
        when(service.endForRider(eq(3L), eq(1L), any(DamageReport.class))).thenReturn(endedTrip());
        end("{\"reportDamage\": true, \"damageDescription\": \"" + "x".repeat(500) + "\"}")
                .andExpect(status().isOk());
        verify(service).endForRider(3L, 1L, new DamageReport("x".repeat(500)));
    }

    @Test
    void descriptionOf501CharactersReturns400AndNeverEndsTheTrip() throws Exception {
        end("{\"reportDamage\": true, \"damageDescription\": \"" + "x".repeat(501) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Damage description must have at most 500 characters"));
        verifyNoInteractions(service);
    }

    @Test
    void endWithoutBodyEndsTheTripWithoutDamage() throws Exception {
        when(service.endForRider(3L, 1L)).thenReturn(endedTrip());
        mvc.perform(post("/api/trips/3/end").with(rider("1"))).andExpect(status().isOk());
        verify(service).endForRider(3L, 1L);
        verify(service, never()).endForRider(anyLong(), anyLong(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"reportDamage\": false}",
            "{\"reportDamage\": false, \"damageDescription\": \"Front brake does not work\"}",
            "{\"reportDamage\": false, \"damageDescription\": \"\"}"})
    void unTickedReportDamageEndsTheTripWithoutDamage(String body) throws Exception {
        when(service.endForRider(3L, 1L)).thenReturn(endedTrip());
        end(body).andExpect(status().isOk());
        verify(service).endForRider(3L, 1L);
        verify(service, never()).endForRider(anyLong(), anyLong(), any());
    }

    @Test
    void emptyJsonBodyEndsTheTripWithoutDamage() throws Exception {
        when(service.endForRider(3L, 1L)).thenReturn(endedTrip());
        end("{}").andExpect(status().isOk());
        verify(service).endForRider(3L, 1L);
    }

    @Test
    void failedEndWithDamageReturns409() throws Exception {
        when(service.endForRider(eq(3L), eq(1L), any(DamageReport.class)))
                .thenThrow(new ConflictException("Wait for stationary telemetry before ending the trip"));
        end("{\"reportDamage\": true, \"damageDescription\": \"Front brake does not work\"}")
                .andExpect(status().isConflict());
    }

    @Test
    void damageReportNeedsLogin() throws Exception {
        mvc.perform(post("/api/trips/3/end").with(org.springframework.security.test.web.servlet.request
                        .SecurityMockMvcRequestPostProcessors.anonymous())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reportDamage\": true, \"damageDescription\": \"Front brake does not work\"}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }
}
