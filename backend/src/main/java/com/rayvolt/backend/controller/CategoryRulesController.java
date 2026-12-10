package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.CategoryRules;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.service.CategoryRulesService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/rules/categories")
@SecurityRequirement(name = "bearer")
public class CategoryRulesController {
    private final CategoryRulesService service;

    public CategoryRulesController(CategoryRulesService service) { this.service = service; }

    public record MaxMinutesRequest(Integer maxMinutes) { }

    @GetMapping
    @Operation(summary = "Read the rules of each rider category", description = "Client managers only. One entry per "
            + "rider category (WORKER, SECURITY_GUARD, CONTRACTOR, VISITOR) with its max trip time in minutes.")
    public List<CategoryRules> list() {
        return service.list();
    }

    @PutMapping("/{category}/max-minutes")
    @Operation(summary = "Set the max trip time of a rider category", description = "Client managers only. The value "
            + "is in minutes and must be greater than 0 (400 otherwise). It applies to trips started after the change; "
            + "running trips keep the max time they started with. Trips longer than the max time plus the grace "
            + "period are charged overtime. Returns 404 when the category has no trip policy.")
    public CategoryRules changeMaxMinutes(@PathVariable RiderCategory category, @RequestBody MaxMinutesRequest request) {
        return service.changeMaxMinutes(category, request.maxMinutes());
    }
}
