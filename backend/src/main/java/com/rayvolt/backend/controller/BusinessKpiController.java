package com.rayvolt.backend.controller;

import com.rayvolt.backend.dto.BusinessKpisResponse;
import com.rayvolt.backend.model.KpiPeriod;
import com.rayvolt.backend.service.BusinessKpiService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/kpis")
public class BusinessKpiController {
    private final BusinessKpiService service;

    public BusinessKpiController(BusinessKpiService service) {
        this.service = service;
    }

    @Operation(summary = "Business KPIs for client managers",
            description = "Returns trips per day and per hub, active fleet usage share, penalty counts and amounts by type, and maintenance SLA compliance rate for the chosen period (today, 7d, 30d).")
    @ApiResponse(responseCode = "200", description = "Business KPIs summary")
    @ApiResponse(responseCode = "400", description = "Invalid period parameter")
    @GetMapping
    public BusinessKpisResponse getBusinessKpis(
            @RequestParam(name = "period", defaultValue = "7d") String period) {
        return service.summarize(KpiPeriod.fromParam(period));
    }
}