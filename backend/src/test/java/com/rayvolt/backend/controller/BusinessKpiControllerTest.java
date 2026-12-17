package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.ImportApiSecurity;
import com.rayvolt.backend.dto.BusinessKpisResponse;
import com.rayvolt.backend.model.KpiPeriod;
import com.rayvolt.backend.service.BusinessKpiService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BusinessKpiController.class)
@ImportApiSecurity
@Tag("PT-53")
class BusinessKpiControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean BusinessKpiService service;

    @Test
    @WithMockUser(roles = "CLIENT_MANAGER")
    void returnsKpisForClientManager() throws Exception {
        BusinessKpisResponse sample = new BusinessKpisResponse(
                KpiPeriod.LAST_30_DAYS,
                4,
                List.of(new BusinessKpisResponse.DailyTripCount(LocalDate.of(2026, 12, 11), 4)),
                List.of(new BusinessKpisResponse.HubTripCount(1L, "Main Gate", 4)),
                new BusinessKpisResponse.FleetUsageKpi(2, 10, 0.2),
                List.of(new BusinessKpisResponse.PenaltyKpi("OVERTIME", 1, new BigDecimal("2.00"))),
                new BusinessKpisResponse.SlaKpi(3, 4, 0.75)
        );
        when(service.summarize(KpiPeriod.LAST_30_DAYS)).thenReturn(sample);

        mvc.perform(get("/api/kpis").param("period", "30d"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period").value("LAST_30_DAYS"))
                .andExpect(jsonPath("$.totalTrips").value(4))
                .andExpect(jsonPath("$.fleetUsage.usageShare").value(0.2))
                .andExpect(jsonPath("$.sla.complianceRate").value(0.75));
    }

    @Test
    @WithMockUser(roles = "CLIENT_MANAGER")
    void rejectsUnknownPeriodWithBadRequest() throws Exception {
        mvc.perform(get("/api/kpis").param("period", "999d"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(roles = "USER")
    void forbidsNonClientManager() throws Exception {
        mvc.perform(get("/api/kpis"))
                .andExpect(status().isForbidden());
    }
}