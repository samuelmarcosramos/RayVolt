package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.SecurityConfig;
import com.rayvolt.backend.service.AuthService;
import com.rayvolt.backend.model.Hub;
import com.rayvolt.backend.model.HubDetails;
import com.rayvolt.backend.service.HubService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/hubs")
@SecurityRequirement(name = "bearer")
@Tag(name = "hubs")
@ApiResponse(responseCode = "401", description = AuthService.LOGIN_REQUIRED)
public class HubController {
    private static final String NOT_FOUND = "Hub not found";
    private static final String HUB_INVALID = "Hub name and department must contain 1 to 120 characters\n"
            + "Hub capacity must be greater than 0\n"
            + "Hub latitude must be between -90 and 90 and longitude between -180 and 180";
    private static final String OPERATORS_ONLY = SecurityConfig.ACCESS_DENIED;
    private final HubService service;

    public HubController(HubService service) { this.service = service; }

    @Operation(summary = "List hubs", description = "All hubs ordered by name. Any logged-in account can read them.")
    @ApiResponse(responseCode = "200", description = "Every hub")
    @GetMapping
    public List<Hub> list() { return service.list(); }

    @Operation(summary = "Get a hub", description = "One hub with its capacity and position. Any logged-in account "
            + "can read it.")
    @ApiResponse(responseCode = "200", description = "The hub")
    @ApiResponse(responseCode = "404", description = NOT_FOUND)
    @GetMapping("/{id}")
    public Hub get(@Parameter(description = "Id of the hub", example = "1") @PathVariable Long id) {
        return service.get(id);
    }

    @Operation(summary = "Add a hub", description = "Operators only. Names are trimmed and case-sensitive unique. "
            + "Capacity must be positive; both coordinates are required.")
    @ApiResponse(responseCode = "201", description = "Hub created; Location header identifies the resource")
    @ApiResponse(responseCode = "400", description = HUB_INVALID)
    @ApiResponse(responseCode = "403", description = OPERATORS_ONLY)
    @ApiResponse(responseCode = "409", description = "Hub name must be unique")
    @PostMapping
    public ResponseEntity<Hub> add(@RequestBody HubDetails request) {
        Hub hub = service.add(request);
        return ResponseEntity.created(URI.create("/api/hubs/" + hub.getId())).body(hub);
    }

    @Operation(summary = "Edit a hub", description = "Operators only. Capacity must be at least the number of "
            + "non-retired scooters assigned to the hub. Equality is allowed. Returns 409 for a duplicate name or a "
            + "capacity below that number.")
    @ApiResponse(responseCode = "200", description = "The edited hub")
    @ApiResponse(responseCode = "400", description = "Hub capacity must be at least 1.")
    @ApiResponse(responseCode = "403", description = OPERATORS_ONLY)
    @ApiResponse(responseCode = "404", description = NOT_FOUND)
    @ApiResponse(responseCode = "409", description = "Hub name must be unique\n" + "Hub capacity cannot be below its current scooter count (12)")
    @PutMapping("/{id}")
    public Hub edit(@Parameter(description = "Id of the hub", example = "1") @PathVariable Long id,
            @RequestBody HubDetails request) {
        return service.edit(id, request);
    }
}
