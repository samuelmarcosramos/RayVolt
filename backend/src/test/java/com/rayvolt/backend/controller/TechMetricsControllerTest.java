package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.ImportApiSecurity;
import org.springframework.security.test.context.support.WithMockUser;
import com.rayvolt.backend.errors.ServiceUnavailableException;
import com.rayvolt.backend.model.MetricPoint;
import com.rayvolt.backend.model.TechMetric;
import com.rayvolt.backend.model.TechMetricReport;
import com.rayvolt.backend.service.TechMetricsService;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TechMetricsController.class)
@ImportApiSecurity
@WithMockUser(roles = "ADMIN")
@Tag("PT-54")
class TechMetricsControllerTest {
    @Autowired private MockMvc mvc;
    @MockitoBean private TechMetricsService service;

    @Test
    void returnsEachMetricWithItsLimitAndPoints() throws Exception {
        when(service.last24Hours()).thenReturn(List.of(
                new TechMetricReport(TechMetric.API_LATENCY, 0.5, 0.8, true,
                        List.of(new MetricPoint(Instant.parse("2026-12-02T10:00:00Z"), 0.8))),
                new TechMetricReport(TechMetric.ERROR_RATE, 0.01, null, false, List.of())));

        mvc.perform(get("/api/metrics/tech")).andExpect(status().isOk())
                .andExpect(content().json("""
                        [{"metric":"API_LATENCY","limit":0.5,"current":0.8,"broken":true,
                          "points":[{"time":"2026-12-02T10:00:00Z","value":0.8}]},
                         {"metric":"ERROR_RATE","limit":0.01,"current":null,"broken":false,"points":[]}]
                        """));
    }

    @Test
    void unavailableMetricsReturn503() throws Exception {
        when(service.last24Hours()).thenThrow(new ServiceUnavailableException(
                "Metrics are not available right now", new IOException("Synthetic connection refused")));

        mvc.perform(get("/api/metrics/tech")).andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("Metrics are not available right now"));
    }
}
