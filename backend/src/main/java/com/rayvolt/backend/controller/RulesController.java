package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.SecurityConfig;
import com.rayvolt.backend.service.AuthService;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.service.TripRulesService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.time.Instant;

@RestController
@RequestMapping("/api/rules")
@SecurityRequirement(name = "bearer")
@Tag(name = "rules")
@ApiResponse(responseCode = "401", description = AuthService.LOGIN_REQUIRED)
@ApiResponse(responseCode = "403", description = SecurityConfig.ACCESS_DENIED)
public class RulesController {
    private final TripRulesService rules;

    public RulesController(TripRulesService rules) { this.rules = rules; }

    @GetMapping
    @Operation(summary = "Read current trip rules", description = "Client managers only. The latest revision of the "
            + "global trip rules: minimum battery, grace minutes and the fees and deposit in EUR. Keeps changedBy as "
            + "the stored audit identifier and adds changedByName for display; missing accounts show Unknown account "
            + "and system or legacy text authors stay readable.")
    @ApiResponse(responseCode = "200", description = "The current revision")
    public RuleRevision current() { return views(List.of(rules.current())).getFirst(); }

    @GetMapping("/history")
    @Operation(summary = "Read every trip rule revision, newest first", description = "Client managers only. Every "
            + "revision with who changed it (changedBy and changedByName) and when.")
    @ApiResponse(responseCode = "200", description = "Every revision, newest first")
    public List<RuleRevision> history() {
        return views(rules.history());
    }

    @PutMapping
    @Operation(summary = "Set rules for new trips", description = "Client managers only. "
            + "Creates an immutable revision with the server principal and time; changedByName is resolved for display. "
            + "Existing trips retain their rules. "
            + "Amounts are non-negative EUR values with at most two decimal places; battery is 0–100 inclusive.")
    @ApiResponse(responseCode = "200", description = "The new revision")
    @ApiResponse(responseCode = "400", description = "Battery must be between 0 and 100%; grace minutes must be non-negative\n"
            + "Amounts must be non-negative EUR values with at most two decimal places and below 10 billion")
    public RuleRevision update(@RequestBody RuleValues values, HttpServletRequest request) {
        return views(List.of(rules.update(values, request.getUserPrincipal().getName()))).getFirst();
    }

    private List<RuleRevision> views(List<TripRules> revisions) {
        var names = rules.authorNames(revisions);
        return revisions.stream().map(revision -> new RuleRevision(revision.getId(), revision.getValues(),
                revision.getChangedBy(), names.getOrDefault(revision.getChangedBy(), "Unknown account"),
                revision.getChangedAt())).toList();
    }

    @Schema(description = "One revision of the trip rules; changedByName is the name of the account in changedBy", example = """
            {"id": 3, "values": {"minimumBattery": 10, "graceMinutes": 5, "overtimeRate": 0.50, "noHubFee": 5.00, "damageFee": 0.00, "speedingFee": 2.00, "depositAmount": 20.00}, "changedBy": "7", "changedByName": "Ana Costa", "changedAt": "2026-12-01T09:00:00Z"}""")
    public record RuleRevision(Long id, RuleValues values, String changedBy, String changedByName, Instant changedAt) { }

}
