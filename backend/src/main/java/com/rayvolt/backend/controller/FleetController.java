package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.SecurityConfig;
import com.rayvolt.backend.service.AuthService;
import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.model.Scooter;
import com.rayvolt.backend.model.AvailableScooter;
import com.rayvolt.backend.service.FleetService;
import com.rayvolt.backend.service.RiderPolicyService;
import com.rayvolt.backend.service.TripRulesService;
import com.rayvolt.backend.model.TripPolicy;
import java.security.Principal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/scooters")
@SecurityRequirement(name = "bearer")
@Tag(name = "scooters")
@ApiResponse(responseCode = "401", description = AuthService.LOGIN_REQUIRED)
public class FleetController {
    static final String SCOOTER_ID = "Id of the scooter";
    static final String FLEET_READERS = SecurityConfig.ACCESS_DENIED;
    static final String OPERATORS_ONLY = SecurityConfig.ACCESS_DENIED;
    private static final String NOT_FOUND = "Scooter not found";
    private static final String TYPE_AND_HUB_REQUIRED = "Scooter type and hub ID are required";
    private static final String SCOOTER_INVALID = TYPE_AND_HUB_REQUIRED + "\nScooter type must not be blank\n"
            + "Unsupported scooter type\nHub ID must be positive";
    private final FleetService service;
    private final RiderPolicyService policies;
    private final TripRulesService rules;

    public FleetController(FleetService service, RiderPolicyService policies, TripRulesService rules) {
        this.service = service;
        this.policies = policies;
        this.rules = rules;
    }

    @GetMapping
    @Operation(summary = "List the fleet", description = "Operators, technicians and client managers. Every scooter, "
            + "retired ones included, with its type, home hub and state.")
    @ApiResponse(responseCode = "200", description = "Every scooter")
    @ApiResponse(responseCode = "403", description = FLEET_READERS)
    public List<Scooter> list() {
        return service.list();
    }

    @GetMapping("/available")
    @Operation(summary = "Find available scooters",
            description = "Riders (USER) only. Returns AVAILABLE scooters parked at their hub, locked, without a fault "
                    + "and at or above the minimum battery of the trip rules, at every hub or only at the selected hub. "
                    + "Only types the rider's category may use are listed. Hub and type are optional.")
    @ApiResponse(responseCode = "200", description = "Scooters the rider can book or start now")
    @ApiResponse(responseCode = "400", description = "Unsupported scooter type")
    @ApiResponse(responseCode = "403", description = SecurityConfig.ACCESS_DENIED + "\n" + "Rider account not found\n" + "No trip policy configured for this rider category")
    public List<AvailableScooter> findAvailable(
            @Parameter(description = "Optional positive ID of the selected hub, all hubs when left out", example = "1")
            @RequestParam(required = false) Long hubId,
            @Parameter(description = "Optional scooter type: Standard, Cargo, or Patrol", example = "Standard")
            @RequestParam(required = false) String type, Principal principal) {
        if (principal == null) return service.findAvailable(hubId, type, rules.current().getValues().minimumBattery());
        TripPolicy policy = policies.forRider(UserIdentity.requireId(principal));
        return service.findAvailable(hubId, type, rules.current().getValues().minimumBattery()).stream()
                .filter(scooter -> policy.allowsType(scooter.type())).toList();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a scooter", description = "Operators, technicians and client managers. One scooter "
            + "with its type, home hub and state.")
    @ApiResponse(responseCode = "200", description = "The scooter")
    @ApiResponse(responseCode = "403", description = FLEET_READERS)
    @ApiResponse(responseCode = "404", description = NOT_FOUND)
    public Scooter get(@Parameter(description = SCOOTER_ID, example = "12") @PathVariable Long id) {
        return service.get(id);
    }

    @PostMapping
    @Operation(summary = "Add a scooter", description = "Operators only. The scooter starts AVAILABLE at the given "
            + "hub. Returns 404 for an unknown hub and 409 when the hub is full.")
    @ApiResponse(responseCode = "201", description = "Scooter added; Location header identifies the resource")
    @ApiResponse(responseCode = "400", description = SCOOTER_INVALID)
    @ApiResponse(responseCode = "403", description = OPERATORS_ONLY)
    @ApiResponse(responseCode = "404", description = "Hub not found")
    @ApiResponse(responseCode = "409", description = "Destination hub is full")
    public ResponseEntity<Scooter> add(@RequestBody ScooterRequest request) {
        Scooter scooter = service.add(request.type(), request.hubId());
        return ResponseEntity.created(URI.create("/api/scooters/" + scooter.getId())).body(scooter);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Edit a scooter", description = "Operators only. Changes the type and home hub. A scooter "
            + "that is in use, reserved or retired cannot be changed, and the new hub must have space (409).")
    @ApiResponse(responseCode = "200", description = "The edited scooter")
    @ApiResponse(responseCode = "400", description = SCOOTER_INVALID)
    @ApiResponse(responseCode = "403", description = OPERATORS_ONLY)
    @ApiResponse(responseCode = "404", description = NOT_FOUND + "\nHub not found")
    @ApiResponse(responseCode = "409", description = "An in-use, reserved or retired scooter cannot be changed\n" + "Destination hub is full")
    public Scooter edit(@Parameter(description = SCOOTER_ID, example = "12") @PathVariable Long id,
            @RequestBody ScooterRequest request) {
        return service.edit(id, request.type(), request.hubId());
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Retire a scooter", description = "Operators only. The scooter moves to RETIRED and stays in "
            + "the fleet and its history. Returns 409 when the state change is not allowed, for example while in use.")
    @ApiResponse(responseCode = "204", description = "Scooter retired")
    @ApiResponse(responseCode = "403", description = OPERATORS_ONLY)
    @ApiResponse(responseCode = "404", description = NOT_FOUND)
    @ApiResponse(responseCode = "409", description = "Cannot change scooter state from IN_USE to RETIRED")
    public ResponseEntity<Void> retire(@Parameter(description = SCOOTER_ID, example = "12") @PathVariable Long id) {
        service.retire(id);
        return ResponseEntity.noContent().build();
    }

    @Schema(description = "Type of the scooter (Standard, Cargo or Patrol) and the id of its home hub", example = """
            {"type": "Standard", "hubId": 1}""")
    public record ScooterRequest(String type, Long hubId) {
        public ScooterRequest {
            if (type == null || type.isBlank() || hubId == null || hubId <= 0) {
                throw new BadRequestException(TYPE_AND_HUB_REQUIRED);
            }
        }
    }
}
