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

    @GetMapping
    @Operation(summary = "Client billing with monthly breakdowns", description = "CLIENT_MANAGER only. "
            + "Optional month in YYYY-MM format, default current month, from year 0001 through the current month. "
            + "Only finished, non-cancelled trips count, by end time in Europe/Lisbon. Each trip uses its saved price, "
            + "with distance normalised to six decimals and its amount rounded half up to cents before summing, "
            + "exactly as operator Revenue. Each breakdown separately adds up to the total. Hub means departure hub; "
            + "role means rider category. Category, scooter type and hub name use their current records; missing rider "
            + "metadata appears as UNKNOWN. Penalties and deposits are excluded.")
    @ApiResponse(responseCode = "200", description = "Monthly total and breakdowns by departure hub, rider category and scooter type")
    @ApiResponse(responseCode = "400", description = "Choose a month in YYYY-MM format.\nChoose the current month or an earlier month from year 0001.")
    public com.rayvolt.backend.model.ClientBilling detail(@io.swagger.v3.oas.annotations.Parameter(description = "Calendar month in Europe/Lisbon; omitted for current month", example = "2026-12") @RequestParam(required = false) String month) {
        return billing.detail(month);
    }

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
