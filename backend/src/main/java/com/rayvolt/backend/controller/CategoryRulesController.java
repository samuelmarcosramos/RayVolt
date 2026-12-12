package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.CategoryRules;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.service.CategoryRulesService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.web.bind.annotation.*;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/rules/categories")
@SecurityRequirement(name = "bearer")
public class CategoryRulesController {
    private final CategoryRulesService service;

    public CategoryRulesController(CategoryRulesService service) { this.service = service; }

    public record MaxMinutesRequest(Integer maxMinutes) { }

    public record HoursRequest(LocalTime allowedFrom, LocalTime allowedUntil) { }

    public record TypesRequest(Set<String> types) { }

    @GetMapping
    @Operation(summary = "Read the rules of each rider category", description = "Client managers only. One entry per "
            + "rider category (WORKER, SECURITY_GUARD, CONTRACTOR, VISITOR) with its max trip time in minutes and the "
            + "hours its riders may book or start trips (allowedFrom, allowedUntil, in timeZone), and the scooter types they "
            + "may use (allowedTypes, lower case, in the order standard, cargo, patrol).")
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

    @PutMapping("/{category}/hours")
    @Operation(summary = "Set the hours a rider category may use scooters", description = "Client managers only. "
            + "allowedFrom and allowedUntil are times of day (HH:mm) in the policy time zone; the start is inclusive and "
            + "the end exclusive. The same start and end means all day, and an end before the start crosses midnight. "
            + "Outside these hours bookings and trip starts return 403 with the allowed hours; trips already running "
            + "are not stopped. Returns 400 when a time is missing or invalid and 404 when the category has no trip "
            + "policy.")
    public CategoryRules changeHours(@PathVariable RiderCategory category, @RequestBody HoursRequest request) {
        return service.changeHours(category, request.allowedFrom(), request.allowedUntil());
    }

    @PutMapping("/{category}/types")
    @Operation(summary = "Set the scooter types a rider category may use", description = "Client managers only. "
            + "types is a list of standard, cargo and patrol (any case) with at least one entry. Riders of the category "
            + "only see these types in the available list, and bookings and trip starts on another type return 403; "
            + "trips already running are not stopped. Returns 400 when the list is empty or has an unknown type and "
            + "404 when the category has no trip policy.")
    public CategoryRules changeTypes(@PathVariable RiderCategory category, @RequestBody TypesRequest request) {
        return service.changeTypes(category, request.types());
    }
}
