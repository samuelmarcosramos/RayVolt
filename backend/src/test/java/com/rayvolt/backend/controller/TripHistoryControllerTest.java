package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.ImportApiSecurity;
import com.rayvolt.backend.dto.TripChargeDto;
import com.rayvolt.backend.dto.TripHistoryResponse;
import com.rayvolt.backend.service.TripReadService;
import java.time.Instant;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static com.rayvolt.backend.support.TestTokens.rider;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.mockito.Mockito.*;

@ImportApiSecurity
@WebMvcTest(TripReadController.class)
@Tag("PT-57")
class TripHistoryControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean TripReadService service;

    @Test @Tag("PT-57")
    @Tag("PT-19")
    void historyUsesPrincipalAndReturnsItemizedTrips() throws Exception {
        TripHistoryResponse trip = new TripHistoryResponse(
                3L, 7L, Instant.EPOCH, Instant.EPOCH.plusSeconds(2161), 2L, "North Gate", 2L, "North Gate",
                36L, 12.5, new BigDecimal("1.00"),"NONE",
                List.of(new TripChargeDto("overtime", new BigDecimal("1.00"), "2 min overtime")), List.of());
        when(service.history(1L, 0)).thenReturn(new TripReadService.History(List.of(trip), false));
        mvc.perform(get("/api/trips").with(rider("1"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.trips[0].startHubName").value("North Gate"))
                .andExpect(jsonPath("$.trips[0].durationMinutes").value(36))
                .andExpect(jsonPath("$.trips[0].kmRidden").value(12.5))
                .andExpect(jsonPath("$.trips[0].damageStatus").value("NONE"))
                .andExpect(jsonPath("$.trips[0].charges[0].reason").value("overtime"))
                .andExpect(jsonPath("$.trips[0].charges[0].amount").value(1.00))
                .andExpect(jsonPath("$.hasNext").value(false));
        mvc.perform(get("/api/trips?page=bad").with(rider("1"))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/trips")).andExpect(status().isUnauthorized());
    }
    @Test @Tag("PT-57") @Tag("PT-19")
    void negativeHistoryPageReturns400() throws Exception {
        when(service.history(1L, -1)).thenThrow(new com.rayvolt.backend.errors.BadRequestException("Page must be zero or greater"));
        mvc.perform(get("/api/trips?page=-1").with(rider("1"))).andExpect(status().isBadRequest());
    }

}
