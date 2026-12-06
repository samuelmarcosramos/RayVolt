package com.rayvolt.backend.controller;

import org.springframework.security.test.context.support.WithMockUser;
import com.rayvolt.backend.config.ImportApiSecurity;
import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketPriority;
import com.rayvolt.backend.model.MaintenanceTicketType;
import com.rayvolt.backend.service.MaintenanceTicketService;
import java.time.Instant;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.*;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ImportApiSecurity
@WebMvcTest(MaintenanceTicketController.class)
@WithMockUser(roles = "OPERATOR")
@Tag("PT-38")
class MaintenanceTicketControllerTest {
    @Autowired private MockMvc mvc;
    @MockitoBean private MaintenanceTicketService service;

    @Test
    void createReturnsCreatedTicketAndSlaDeadline() throws Exception {
        when(service.create(7L, MaintenanceTicketType.REPAIR, "Brake fault", MaintenanceTicketPriority.HIGH))
                .thenReturn(new MaintenanceTicket(11L, 7L, MaintenanceTicketType.REPAIR, "Brake fault",
                        MaintenanceTicketPriority.HIGH, Instant.parse("2026-12-02T10:00:00Z")));

        mvc.perform(post("/api/maintenance-tickets").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scooterId":7,"type":"REPAIR","description":"Brake fault","priority":"HIGH"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(11))
                .andExpect(jsonPath("$.scooterId").value(7))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.slaDeadline").value("2026-12-02T14:00:00Z"));
    }

    @Test
    void missingScooterReturnsNotFound() throws Exception {
        when(service.create(999L, MaintenanceTicketType.REPAIR, "Brake fault", MaintenanceTicketPriority.HIGH))
                .thenThrow(new NotFoundException("Scooter not found"));

        mvc.perform(post("/api/maintenance-tickets").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scooterId":999,"type":"REPAIR","description":"Brake fault","priority":"HIGH"}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Scooter not found"));
    }

    @Test
    void retiredScooterReturnsConflict() throws Exception {
        when(service.create(7L, MaintenanceTicketType.REPAIR, "Brake fault", MaintenanceTicketPriority.HIGH))
                .thenThrow(new ConflictException("A ticket cannot be opened for a retired scooter"));

        mvc.perform(post("/api/maintenance-tickets").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scooterId":7,"type":"REPAIR","description":"Brake fault","priority":"HIGH"}
                                """))
                        .andExpect(status().isConflict())
                        .andExpect(jsonPath("$.detail").value("A ticket cannot be opened for a retired scooter"));
    }

    @Test
    void invalidRequestsAreRejectedBeforeCallingService() throws Exception {
        for (String body : new String[] {
                "{}",
                "{\"scooterId\":0,\"type\":\"REPAIR\",\"description\":\"Fault\",\"priority\":\"HIGH\"}",
                "{\"scooterId\":7,\"type\":\"UNKNOWN\",\"description\":\"Fault\",\"priority\":\"HIGH\"}",
                "{\"scooterId\":7,\"type\":\"REPAIR\",\"description\":\" \",\"priority\":\"HIGH\"}",
                "{\"scooterId\":7,\"type\":\"REPAIR\",\"description\":\"Fault\",\"priority\":\"UNKNOWN\"}"
        }) {
            mvc.perform(post("/api/maintenance-tickets").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test
    void nonPositiveScooterIdReturnsValidationErrorInsteadOfMalformedBody() throws Exception {
        mvc.perform(post("/api/maintenance-tickets").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"scooterId":0,"type":"REPAIR","description":"Fault","priority":"HIGH"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", not("Request body is missing or malformed.")));
        verifyNoInteractions(service);
    }
}
