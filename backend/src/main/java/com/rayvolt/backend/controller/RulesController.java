package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.*;
import com.rayvolt.backend.service.TripRulesService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.time.Instant;

@RestController
@RequestMapping("/api/rules")
public class RulesController {
    private final TripRulesService rules;

    public RulesController(TripRulesService rules) { this.rules = rules; }

    @GetMapping
    @Operation(summary = "Read current trip rules", description = "Requires CLIENT_MANAGER. Keeps changedBy as the "
            + "stored audit identifier and adds changedByName for display. Missing accounts use Unknown account; "
            + "system and legacy text authors remain readable.")
    public RuleRevision current() { return views(List.of(rules.current())).getFirst(); }

    @GetMapping("/history")
    @Operation(summary = "Read every trip rule revision, newest first", description = "Requires the CLIENT_MANAGER role. "
            + "Includes changedByName without changing stored audit identifiers or revision timestamps.")
    public List<RuleRevision> history() {
        return views(rules.history());
    }

    @PutMapping
    @Operation(summary = "Set rules for new trips", description = "Requires an authenticated CLIENT_MANAGER. "
            + "Creates an immutable revision with the server principal and time; changedByName is resolved for display. "
            + "Existing trips retain their rules. "
            + "Amounts are non-negative EUR values with at most two decimal places; battery is 0–100 inclusive.")
    public RuleRevision update(@RequestBody RuleValues values, HttpServletRequest request) {
        return views(List.of(rules.update(values, request.getUserPrincipal().getName()))).getFirst();
    }

    private List<RuleRevision> views(List<TripRules> revisions) {
        var names = rules.authorNames(revisions);
        return revisions.stream().map(revision -> new RuleRevision(revision.getId(), revision.getValues(),
                revision.getChangedBy(), names.getOrDefault(revision.getChangedBy(), "Unknown account"),
                revision.getChangedAt())).toList();
    }

    public record RuleRevision(Long id, RuleValues values, String changedBy, String changedByName, Instant changedAt) { }

}
