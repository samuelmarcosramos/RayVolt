package com.rayvolt.backend.controller;

import com.rayvolt.backend.errors.ForbiddenException;
import com.rayvolt.backend.errors.UnauthorizedException;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.service.TripRulesService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/rules")
public class RulesController {
    private final TripRulesService rules;

    public RulesController(TripRulesService rules) { this.rules = rules; }

    @GetMapping
    @Operation(summary = "Read current trip rules")
    public TripRules current() { return rules.current(); }

    @GetMapping("/history")
    @Operation(summary = "Read every trip rule revision, newest first", description = "Requires the CLIENT_MANAGER role.")
    public List<TripRules> history(HttpServletRequest request) {
        requireManager(request);
        return rules.history();
    }

    @PutMapping
    @Operation(summary = "Set rules for new trips", description = "Requires an authenticated CLIENT_MANAGER. "
            + "Creates an immutable revision with the server principal and time. Existing trips retain their rules. "
            + "Amounts are non-negative EUR values with at most two decimal places; battery is 0–100 inclusive.")
    public TripRules update(@RequestBody RuleValues values, HttpServletRequest request) {
        requireManager(request);
        return rules.update(values, request.getUserPrincipal().getName());
    }

    private void requireManager(HttpServletRequest request) {
        if (request.getUserPrincipal() == null) throw new UnauthorizedException("Login is required");
        if (!request.isUserInRole("CLIENT_MANAGER")) throw new ForbiddenException("Client manager access is required");
    }
}
