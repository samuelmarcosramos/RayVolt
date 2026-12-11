package com.rayvolt.backend.controller;

import org.springframework.security.test.context.support.WithMockUser;
import com.rayvolt.backend.config.ImportApiSecurity;
import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketPriority;
import com.rayvolt.backend.model.MaintenanceTicketStatus;
import com.rayvolt.backend.model.MaintenanceTicketType;
import com.rayvolt.backend.service.MaintenanceTicketService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.anonymous;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.mockito.Mockito.*;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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

    @Test
    @Tag("PT-39")
    void listsOpenTicketsAndTechnicianOptions() throws Exception {
        when(service.openTickets()).thenReturn(List.of());
        when(service.technicians()).thenReturn(
                List.of(new MaintenanceTicketService.TechnicianOption(31L, "Tech One")));

        mvc.perform(get("/api/maintenance-tickets/open"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
        mvc.perform(get("/api/maintenance-tickets/technicians"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(31))
                .andExpect(jsonPath("$[0].displayName").value("Tech One"));
    }

    @Test
    @Tag("PT-39")
    void assignsOpenTicketToTechnician() throws Exception {
        MaintenanceTicket ticket = new MaintenanceTicket(11L, 7L, MaintenanceTicketType.REPAIR, "Brake fault",
                MaintenanceTicketPriority.HIGH, Instant.parse("2026-12-02T10:00:00Z"));
        ticket.assignToTechnician(31L);
        when(service.assign(11L, 31L)).thenReturn(ticket);

        mvc.perform(patch("/api/maintenance-tickets/11/assignee").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"technicianId":31}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignedTechnicianId").value(31));

        mvc.perform(patch("/api/maintenance-tickets/11/assignee").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"technicianId":0}
                                """))
                .andExpect(status().isBadRequest());
        verify(service, times(1)).assign(11L, 31L);
    }

    @Test
    @Tag("PT-40")
    void technicianCanListAndStartOnlyWithAnIdentity() throws Exception {
        when(service.assignedTickets(31L)).thenReturn(List.of(
                new MaintenanceTicketService.TechnicianTicket(11L, 7L, "Standard", "Main Gate",
                        MaintenanceTicketType.REPAIR, MaintenanceTicketPriority.HIGH,
                        Instant.parse("2026-12-02T14:00:00Z"),
                        MaintenanceTicketStatus.OPEN, "Brake fault", 31L, null, null)));
        MaintenanceTicket inProgress = new MaintenanceTicket(11L, 7L, MaintenanceTicketType.REPAIR, "Brake fault",
                MaintenanceTicketPriority.HIGH, Instant.parse("2026-12-02T10:00:00Z"));
        inProgress.assignToTechnician(31L);
        inProgress.startWork();
        when(service.startWork(11L, 31L)).thenReturn(inProgress);

        mvc.perform(get("/api/maintenance-tickets/assigned")
                        .with(jwt().jwt(token -> token.subject("31"))
                                .authorities(new SimpleGrantedAuthority("ROLE_TECHNICIAN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].scooterId").value(7))
                .andExpect(jsonPath("$[0].hubName").value("Main Gate"))
                .andExpect(jsonPath("$[0].type").value("REPAIR"))
                .andExpect(jsonPath("$[0].priority").value("HIGH"))
                .andExpect(jsonPath("$[0].status").value("OPEN"));
        mvc.perform(patch("/api/maintenance-tickets/11/start")
                        .with(jwt().jwt(token -> token.subject("31"))
                                .authorities(new SimpleGrantedAuthority("ROLE_TECHNICIAN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        mvc.perform(get("/api/maintenance-tickets/assigned").with(anonymous()))
                .andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/maintenance-tickets/11/start").with(anonymous()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @Tag("PT-41")
    void technicianClosesTicketWithNoteAndAnonymousRequestIsRejected() throws Exception {
        MaintenanceTicket closed = new MaintenanceTicket(11L, 7L, MaintenanceTicketType.REPAIR, "Brake fault",
                MaintenanceTicketPriority.HIGH, Instant.parse("2026-12-02T10:00:00Z"));
        closed.assignToTechnician(31L);
        closed.startWork();
        closed.close("Brake pads replaced", Instant.parse("2026-12-02T13:00:00Z"));
        when(service.close(11L, 31L, "Brake pads replaced")).thenReturn(closed);

        mvc.perform(post("/api/maintenance-tickets/11/close")
                        .with(jwt().jwt(token -> token.subject("31"))
                                .authorities(new SimpleGrantedAuthority("ROLE_TECHNICIAN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"note":"Brake pads replaced"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.closeNote").value("Brake pads replaced"))
                .andExpect(jsonPath("$.closedAt").value("2026-12-02T13:00:00Z"))
                .andExpect(jsonPath("$.closedLate").value(false));
        mvc.perform(post("/api/maintenance-tickets/11/close").with(anonymous())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Done\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/maintenance-tickets/11/close")
                        .with(jwt().jwt(token -> token.subject("31"))
                                .authorities(new SimpleGrantedAuthority("ROLE_TECHNICIAN")))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\" \"}"))
                .andExpect(status().isBadRequest());
        verify(service, times(1)).close(11L, 31L, "Brake pads replaced");
    }
}
