package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.*;
import com.rayvolt.backend.service.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.security.Principal;

@RestController
@RequestMapping("/api/trips")
@SecurityRequirement(name = "bearer")
@Tag(name = "trips")
public class RideTermsController {
    private final RiderPolicyService policies;
    private final TripRulesService rules;
    public RideTermsController(RiderPolicyService policies, TripRulesService rules) {
        this.policies = policies;
        this.rules = rules;
    }

    @GetMapping("/terms")
    @Operation(summary = "Read the authenticated rider's current trip terms", description = "Riders (USER) only. "
            + "Provides the deposit and charge terms for confirmation before starting. Values come from the same "
            + "policy and payment gateway used at start; the client cannot supply them. Returns 401 or 403 for "
            + "missing access.")
    @ApiResponse(responseCode = "200", description = "The rider's trip terms")
    @ApiResponse(responseCode = "401", description = "Log in to continue.")
    @ApiResponse(responseCode = "403", description = "Rider account not found")
    public RideTerms terms(Principal principal) {
        TripPolicy policy = policies.forRider(UserIdentity.requireId(principal));
        RuleValues values = rules.current().getValues();
        boolean required = policy.getCategory().requiresDeposit() && values.depositAmount().signum() > 0;
        return new RideTerms(required, required ? values.depositAmount() : BigDecimal.ZERO,
                policy.getMaxMinutes(), values.graceMinutes(), values.overtimeRate(), values.noHubFee());
    }

    @Schema(description = "Deposit held at start (EUR, 0 when not required), max trip time and grace in minutes, "
            + "overtime rate per started minute and the fee for ending outside a hub, in EUR", example = """
            {"depositRequired": true, "depositAmount": 20.00, "maxMinutes": 30, "graceMinutes": 5, "overtimeRate": 0.25, "noHubFee": 5.00}""")
    public record RideTerms(boolean depositRequired, BigDecimal depositAmount, int maxMinutes,
            int graceMinutes, BigDecimal overtimeRate, BigDecimal noHubFee) { }
}
