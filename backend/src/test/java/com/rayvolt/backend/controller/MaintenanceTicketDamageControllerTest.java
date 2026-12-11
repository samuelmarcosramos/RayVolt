package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.ImportApiSecurity;
import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketPriority;
import com.rayvolt.backend.model.MaintenanceTicketType;
import com.rayvolt.backend.service.MaintenanceTicketService;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import static com.rayvolt.backend.support.TestTokens.technician;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ImportApiSecurity
@WebMvcTest(MaintenanceTicketController.class)
@Tag("PT-59")
class MaintenanceTicketDamageControllerTest {
    @Autowired private MockMvc mvc;
    @MockitoBean private MaintenanceTicketService service;

    private static MaintenanceTicket ticket(boolean confirmed) {
        MaintenanceTicket ticket = new MaintenanceTicket(11L, 7L, MaintenanceTicketType.REPAIR,
                "Front brake does not work", MaintenanceTicketPriority.MEDIUM, Instant.parse("2026-12-10T10:00:00Z"));
        ticket.reportedFromTrip(21L);
        ticket.decideDamage(confirmed);
        return ticket;
    }

    private ResultActions confirm(String body) throws Exception {
        return mvc.perform(post("/api/maintenance-tickets/11/damage/confirm").with(technician("31"))
                .contentType("application/json").content(body));
    }

    @Test
    void confirmSendsTheFeeAndTheTechnicianToTheService() throws Exception {
        when(service.confirmDamage(11L, 31L, new BigDecimal("25.50"))).thenReturn(ticket(true));

        confirm("{\"fee\": 25.50}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tripId").value(21))
                .andExpect(jsonPath("$.damageStatus").value("CONFIRMED"));
        verify(service).confirmDamage(11L, 31L, new BigDecimal("25.50"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"fee\": 0}", "{\"fee\": -5}", "{\"fee\": null}"})
    void missingZeroOrNegativeFeeIsRejectedBeforeTheService(String body) throws Exception {
        confirm(body).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.001", "0.004", "0.005", "25.501"})
    void feeWithFractionsOfACentIsRejectedBeforeTheService(String fee) throws Exception {
        confirm("{\"fee\": " + fee + "}").andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void oneCentReachesTheService() throws Exception {
        when(service.confirmDamage(11L, 31L, new BigDecimal("0.01"))).thenReturn(ticket(true));

        confirm("{\"fee\": 0.01}").andExpect(status().isOk());
        verify(service).confirmDamage(11L, 31L, new BigDecimal("0.01"));
    }

    @Test
    void feeAboveTheDamageFeeIsABadRequest() throws Exception {
        when(service.confirmDamage(11L, 31L, new BigDecimal("41")))
                .thenThrow(new BadRequestException("Damage fee must be at most 40.00 EUR"));

        confirm("{\"fee\": 41}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Damage fee must be at most 40.00 EUR"));
    }

    @Test
    void secondDecisionIsAConflict() throws Exception {
        when(service.rejectDamage(11L, 31L))
                .thenThrow(new ConflictException("The damage on this ticket has already been decided"));

        mvc.perform(post("/api/maintenance-tickets/11/damage/reject").with(technician("31")))
                .andExpect(status().isConflict());
    }

    @Test
    void rejectNeedsNoBody() throws Exception {
        when(service.rejectDamage(11L, 31L)).thenReturn(ticket(false));

        mvc.perform(post("/api/maintenance-tickets/11/damage/reject").with(technician("31")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.damageStatus").value("REJECTED"));
    }

    @Test
    void anonymousCannotDecide() throws Exception {
        mvc.perform(post("/api/maintenance-tickets/11/damage/reject").with(anonymous()))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }
}
