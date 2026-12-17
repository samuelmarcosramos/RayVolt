package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.SecurityConfig;
import com.rayvolt.backend.service.AuthService;
import com.rayvolt.backend.model.Trip;
import com.rayvolt.backend.service.TripReadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;

@RestController
@RequestMapping("/api/trips")
@SecurityRequirement(name = "bearer")
@Tag(name = "trips")
@ApiResponse(responseCode = "401", description = AuthService.LOGIN_REQUIRED)
public class TripReadController {
    private final TripReadService service;
    public TripReadController(TripReadService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "Read the authenticated rider's completed trips",
            description = "Newest first, 20 per page (zero-based). Includes distance, duration, start and end hubs "
                    + "and the itemized saved charges (overtime, no hub, speeding, damage). "
                    + "Riders (USER) only. Returns 400 for a negative page, 401 without login and 403 for non-riders.")
    @ApiResponse(responseCode = "200", description = "One page of ended trips (an empty list when there are none)")
    @ApiResponse(responseCode = "400", description = "Page must be zero or greater")
    @ApiResponse(responseCode = "403", description = SecurityConfig.ACCESS_DENIED)
    public TripReadService.History history(
            @Parameter(description = "Zero-based page number, 20 trips per page", example = "0")
            @RequestParam(defaultValue = "0") int page, Principal principal) {
        return service.history(UserIdentity.requireId(principal), page);
    }
    @GetMapping("/{id}")
    @Operation(summary = "Read the rider's trip outcome", description = "Riders (USER) only. Returns only the "
            + "authenticated rider's own trip, including its saved summary after an uncertain end response. Returns "
            + "401, 403 or 404 as appropriate.")
    @ApiResponse(responseCode = "200", description = "The trip")
    @ApiResponse(responseCode = "403", description = SecurityConfig.ACCESS_DENIED + "\n" + "Only the rider can read this trip")
    @ApiResponse(responseCode = "404", description = "Trip not found")
    public Trip get(@Parameter(description = "Id of the trip", example = "57") @PathVariable Long id,
            Principal principal) {
        return service.get(id, UserIdentity.requireId(principal));
    }

    @GetMapping("/current")
    @Operation(summary = "Read the authenticated rider's active trip", description = "Riders (USER) only. Returns 204 "
            + "if there is no active trip. A pending unlock can also be confirmed by unlocked telemetry from the "
            + "current attempt.")
    @ApiResponse(responseCode = "200", description = "The active trip")
    @ApiResponse(responseCode = "204", description = "No active trip")
    @ApiResponse(responseCode = "403", description = SecurityConfig.ACCESS_DENIED + "\n" + "Rider account not found")
    public ResponseEntity<Trip> current(Principal principal) {
        return service.current(UserIdentity.requireId(principal))
                .map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }
}
