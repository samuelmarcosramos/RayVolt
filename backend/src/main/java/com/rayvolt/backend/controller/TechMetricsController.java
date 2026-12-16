package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.SecurityConfig;
import com.rayvolt.backend.service.AuthService;
import com.rayvolt.backend.model.TechMetricReport;
import com.rayvolt.backend.service.TechMetricsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/metrics/tech")
@SecurityRequirement(name = "bearer")
@Tag(name = "metrics")
public class TechMetricsController {
    private final TechMetricsService service;

    public TechMetricsController(TechMetricsService service) {
        this.service = service;
    }

    @Operation(summary = "Tech metrics against the SLOs",
            description = "Admins only. API latency p95 (seconds), share of 5xx responses (0 to 1) and telemetry lag p95 (seconds) over the last 24 h, one point every 5 minutes. "
                    + "Periods without data have no point. current is the latest value, null without data in the last 5 minutes, and broken compares it with the SLO limit.")
    @ApiResponse(responseCode = "200", description = "One report per metric")
    @ApiResponse(responseCode = "401", description = AuthService.LOGIN_REQUIRED)
    @ApiResponse(responseCode = "403", description = SecurityConfig.ACCESS_DENIED)
    @ApiResponse(responseCode = "503", description = "Metrics are not available right now")
    @GetMapping
    public List<TechMetricReport> last24Hours() {
        return service.last24Hours();
    }
}
