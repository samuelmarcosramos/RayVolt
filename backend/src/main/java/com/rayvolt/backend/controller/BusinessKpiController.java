package com.rayvolt.backend.controller;

import com.rayvolt.backend.dto.BusinessKpisResponse;
import com.rayvolt.backend.model.KpiPeriod;
import com.rayvolt.backend.service.BusinessKpiService;
import com.rayvolt.backend.config.SecurityConfig;
import com.rayvolt.backend.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/kpis")
@SecurityRequirement(name = "bearer")
@Tag(name = "kpis")
@ApiResponse(responseCode = "401", description = AuthService.LOGIN_REQUIRED)
@ApiResponse(responseCode = "403", description = SecurityConfig.ACCESS_DENIED)
public class BusinessKpiController {
    private final BusinessKpiService service;

    public BusinessKpiController(BusinessKpiService service) {
        this.service = service;
    }

    @Operation(summary = "Business KPIs for client managers",
            description = "Client managers only. Returns trips per day and per hub, active fleet usage share, penalty counts and amounts by type, and maintenance SLA compliance rate for the chosen period (today, 7d, 30d).")
    @ApiResponse(responseCode = "200", description = "Business KPIs summary")
    @ApiResponse(responseCode = "400", description = "Unsupported KPI period: 90d")
    @GetMapping
    public BusinessKpisResponse getBusinessKpis(
            @Parameter(description = "Period: today, 7d or 30d", example = "7d")
            @RequestParam(name = "period", defaultValue = "7d") String period) {
        return service.summarize(KpiPeriod.fromParam(period));
    }
}