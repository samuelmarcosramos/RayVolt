package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.MonthlyBilling;
import com.rayvolt.backend.service.BillingService;
import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/billing")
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
    public List<MonthlyBilling> monthly() { return billing.lastTwelveMonths(); }
}
