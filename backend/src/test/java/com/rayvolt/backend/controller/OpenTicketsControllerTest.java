package com.rayvolt.backend.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.mockito.Mockito.when;

import com.rayvolt.backend.config.ImportApiSecurity;
import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketPriority;
import com.rayvolt.backend.model.MaintenanceTicketType;
import com.rayvolt.backend.service.MaintenanceTicketService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@ImportApiSecurity
@WebMvcTest(MaintenanceTicketController.class)
@WithMockUser(roles = "OPERATOR")
@Tag("PT-43")
class OpenTicketsControllerTest {
    @Autowired private MockMvc mvc;
    @MockitoBean private MaintenanceTicketService service;

    @Test
    void openTicketsListCarriesInProgressTicketsWithStatusAndDeadline() throws Exception {
        MaintenanceTicket late = new MaintenanceTicket(12L, 8L, MaintenanceTicketType.BATTERY_SWAP, "Synthetic battery",
                MaintenanceTicketPriority.HIGH, Instant.parse("2026-12-08T05:00:00Z"));
        late.assignToTechnician(31L);
        late.startWork();
        MaintenanceTicket open = new MaintenanceTicket(11L, 7L, MaintenanceTicketType.REPAIR, "Synthetic brake fault",
                MaintenanceTicketPriority.MEDIUM, Instant.parse("2026-12-08T09:00:00Z"));
        when(service.openTickets()).thenReturn(List.of(late, open));

        mvc.perform(get("/api/maintenance-tickets/open"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(12))
                .andExpect(jsonPath("$[0].status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$[0].assignedTechnicianId").value(31))
                .andExpect(jsonPath("$[0].slaDeadline").value("2026-12-08T09:00:00Z"))
                .andExpect(jsonPath("$[1].id").value(11))
                .andExpect(jsonPath("$[1].status").value("OPEN"))
                .andExpect(jsonPath("$[1].slaDeadline").value("2026-12-09T09:00:00Z"));
    }
}
