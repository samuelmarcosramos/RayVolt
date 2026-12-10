package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.*;
import com.rayvolt.backend.service.TripRulesService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/rules")
@SecurityRequirement(name = "bearer")
@Tag(name = "rules")
@ApiResponse(responseCode = "401", description = "Log in to continue.")
@ApiResponse(responseCode = "403", description = "Only client managers can read or change the rules.")
public class RulesController {
    private final TripRulesService rules;

    public RulesController(TripRulesService rules) { this.rules = rules; }

    @GetMapping
    @Operation(summary = "Read current trip rules", description = "Client managers only. The latest revision of the "
            + "global trip rules: minimum battery, grace minutes and the fees and deposit in EUR.")
    @ApiResponse(responseCode = "200", description = "The current revision")
    public TripRules current() { return rules.current(); }

    @GetMapping("/history")
    @Operation(summary = "Read every trip rule revision, newest first", description = "Client managers only. Every "
            + "revision with who changed it and when.")
    @ApiResponse(responseCode = "200", description = "Every revision, newest first")
    public List<TripRules> history() {
        return rules.history();
    }

    @PutMapping
    @Operation(summary = "Set rules for new trips", description = "Client managers only. "
            + "Creates an immutable revision with the server principal and time. Existing trips retain their rules. "
            + "Amounts are non-negative EUR values with at most two decimal places; battery is 0–100 inclusive.")
    @ApiResponse(responseCode = "200", description = "The new revision")
    @ApiResponse(responseCode = "400", description = "Battery must be between 0 and 100%; grace minutes must be non-negative")
    public TripRules update(@RequestBody RuleValues values, HttpServletRequest request) {
        return rules.update(values, request.getUserPrincipal().getName());
    }
}
