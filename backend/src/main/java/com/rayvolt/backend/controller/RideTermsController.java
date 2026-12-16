package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.*;
import com.rayvolt.backend.service.*;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/api/trips")
public class RideTermsController {
    private final RiderPolicyService policies;
    private final TripRulesService rules;
    public RideTermsController(RiderPolicyService policies, TripRulesService rules) {
        this.policies = policies;
        this.rules = rules;
    }

    @GetMapping("/terms")
    @Operation(summary = "Read the authenticated rider's current trip terms", description = "Provides the deposit "
            + "and charge terms for confirmation before starting. Values come from the same policy and payment "
            + "gateway used at start; the client cannot supply them. allowedTypes lists the scooter types the rider's "
            + "category may book or ride (lower case). Returns 401 or 403 for missing access.")
    public RideTerms terms(Principal principal) {
        TripPolicy policy = policies.forRider(UserIdentity.requireId(principal));
        RuleValues values = rules.current().getValues();
        boolean required = policy.getCategory().requiresDeposit() && values.depositAmount().signum() > 0;
        return new RideTerms(required, required ? values.depositAmount() : BigDecimal.ZERO,
                policy.getMaxMinutes(), values.graceMinutes(), values.overtimeRate(), values.noHubFee(),
                values.minimumBattery(), policy.getAllowedTypes());
    }

    public record RideTerms(boolean depositRequired, BigDecimal depositAmount, int maxMinutes,
            int graceMinutes, BigDecimal overtimeRate, BigDecimal noHubFee, int minimumBattery, List<String> allowedTypes) { }
}
