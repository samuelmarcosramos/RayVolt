package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.MonthlyBilling;
import com.rayvolt.backend.service.BillingService;
import com.rayvolt.backend.config.SecurityConfig;
import com.rayvolt.backend.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/billing")
@SecurityRequirement(name = "bearer")
@Tag(name = "billing")
@ApiResponse(responseCode = "401", description = AuthService.LOGIN_REQUIRED)
@ApiResponse(responseCode = "403", description = SecurityConfig.ACCESS_DENIED)
public class BillingController {
    private final BillingService billing;
    public BillingController(BillingService billing) { this.billing = billing; }

    @GetMapping("/monthly")
    @Operation(summary = "Revenue for the last twelve months", description = "OPERATOR and CLIENT_MANAGER. "
            + "Current month first, followed by the previous eleven months, including zero totals. "
            + "Months use Europe/Lisbon and trip end time. Only finished, non-cancelled trips count. "
            + "Distance is normalised to six decimal places per trip; each trip's saved end price is applied and "
            + "rounded to EUR cents (half up) before summing. The current month is partial. "
            + "Both roles receive the same totals; rider penalties and deposits are excluded.")
    @ApiResponse(responseCode = "200", description = "Twelve months, the current one first")
    public List<MonthlyBilling> monthly() { return billing.lastTwelveMonths(); }
}
