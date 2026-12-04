package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.*;
import com.rayvolt.backend.service.*;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.security.Principal;

@RestController
@RequestMapping("/api/trips")
public class RideTermsController {
    private final RiderPolicyService policies;
    private final PaymentGateway payments;
    public RideTermsController(RiderPolicyService policies, PaymentGateway payments) {
        this.policies = policies;
        this.payments = payments;
    }

    @GetMapping("/terms")
    @Operation(summary = "Read the authenticated rider's current trip terms", description = "Provides the deposit "
            + "and charge terms for confirmation before starting. Values come from the same policy and payment "
            + "gateway used at start; the client cannot supply them. Returns 401 or 403 for missing access.")
    public RideTerms terms(Principal principal) {
        TripPolicy policy = policies.forRider(RiderIdentity.requireId(principal));
        boolean required = policy.getCategory().requiresDeposit();
        return new RideTerms(required, required ? payments.depositAmount() : BigDecimal.ZERO,
                policy.getMaxMinutes(), Trip.GRACE_MINUTES, policy.getOvertimeRate(), Trip.NO_HUB_FEE);
    }

    public record RideTerms(boolean depositRequired, BigDecimal depositAmount, int maxMinutes,
            int graceMinutes, BigDecimal overtimeRate, BigDecimal noHubFee) { }
}
