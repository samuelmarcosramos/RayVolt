package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.TripPolicy;
import com.rayvolt.backend.config.SecurityConfig;
import com.rayvolt.backend.service.AuthService;
import com.rayvolt.backend.model.CategoryRules;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.service.CategoryRulesService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/rules/categories")
@SecurityRequirement(name = "bearer")
@Tag(name = "rules")
@ApiResponse(responseCode = "401", description = AuthService.LOGIN_REQUIRED)
@ApiResponse(responseCode = "403", description = SecurityConfig.ACCESS_DENIED)
public class CategoryRulesController {
    private static final String CATEGORY = "Rider category: WORKER, SECURITY_GUARD, CONTRACTOR or VISITOR";
    private static final String NO_POLICY = "No trip policy configured for this rider category";
    private final CategoryRulesService service;

    public CategoryRulesController(CategoryRulesService service) { this.service = service; }

    @Schema(description = "Max trip time in whole minutes, at least 1", example = """
            {"maxMinutes": 45}""")
    public record MaxMinutesRequest(Integer maxMinutes) { }

    @Schema(description = "Times of day (HH:mm) in the policy time zone; start inclusive, end exclusive", example = """
            {"allowedFrom": "07:00", "allowedUntil": "20:00"}""")
    public record HoursRequest(LocalTime allowedFrom, LocalTime allowedUntil) { }

    @Schema(description = "Scooter types the category may use: standard, cargo and patrol (any case), at least one", example = """
            {"types": ["standard", "patrol"]}""")
    public record TypesRequest(Set<String> types) { }

    @GetMapping
    @Operation(summary = "Read the rules of each rider category", description = "Client managers only. One entry per "
            + "rider category (WORKER, SECURITY_GUARD, CONTRACTOR, VISITOR) with its max trip time in minutes and the "
            + "hours its riders may book or start trips (allowedFrom, allowedUntil, in timeZone), and the scooter types they "
            + "may use (allowedTypes, lower case, in the order standard, cargo, patrol).")
    @ApiResponse(responseCode = "200", description = "The rules of every rider category")
    public List<CategoryRules> list() {
        return service.list();
    }

    @PutMapping("/{category}/max-minutes")
    @Operation(summary = "Set the max trip time of a rider category", description = "Client managers only. The value "
            + "is in minutes and must be greater than 0 (400 otherwise). It applies to trips started after the change; "
            + "running trips keep the max time they started with. Trips longer than the max time plus the grace "
            + "period are charged overtime. Returns 404 when the category has no trip policy.")
    @ApiResponse(responseCode = "200", description = "The rules of the category with the new max trip time")
    @ApiResponse(responseCode = "400", description = TripPolicy.MAX_MINUTES_POSITIVE)
    @ApiResponse(responseCode = "404", description = NO_POLICY)
    public CategoryRules changeMaxMinutes(
            @Parameter(description = CATEGORY, example = "WORKER") @PathVariable RiderCategory category,
            @RequestBody MaxMinutesRequest request) {
        return service.changeMaxMinutes(category, request.maxMinutes());
    }

    @PutMapping("/{category}/hours")
    @Operation(summary = "Set the hours a rider category may use scooters", description = "Client managers only. "
            + "allowedFrom and allowedUntil are times of day (HH:mm) in the policy time zone; the start is inclusive and "
            + "the end exclusive. The same start and end means all day, and an end before the start crosses midnight. "
            + "Outside these hours bookings and trip starts return 403 with the allowed hours; trips already running "
            + "are not stopped. Returns 400 when a time is missing or invalid and 404 when the category has no trip "
            + "policy.")
    @ApiResponse(responseCode = "200", description = "The rules of the category with the new hours")
    @ApiResponse(responseCode = "400", description = TripPolicy.HOURS_REQUIRED)
    @ApiResponse(responseCode = "404", description = NO_POLICY)
    public CategoryRules changeHours(
            @Parameter(description = CATEGORY, example = "WORKER") @PathVariable RiderCategory category,
            @RequestBody HoursRequest request) {
        return service.changeHours(category, request.allowedFrom(), request.allowedUntil());
    }

    @PutMapping("/{category}/types")
    @Operation(summary = "Set the scooter types a rider category may use", description = "Client managers only. "
            + "types is a list of standard, cargo and patrol (any case) with at least one entry. Riders of the category "
            + "only see these types in the available list, and bookings and trip starts on another type return 403; "
            + "trips already running are not stopped. Returns 400 when the list is empty or has an unknown type and "
            + "404 when the category has no trip policy.")
    @ApiResponse(responseCode = "200", description = "The rules of the category with the new scooter types")
    @ApiResponse(responseCode = "400", description = TripPolicy.TYPES_REQUIRED + "\n" + TripPolicy.UNKNOWN_TYPE)
    @ApiResponse(responseCode = "404", description = NO_POLICY)
    public CategoryRules changeTypes(
            @Parameter(description = CATEGORY, example = "WORKER") @PathVariable RiderCategory category,
            @RequestBody TypesRequest request) {
        return service.changeTypes(category, request.types());
    }
}
