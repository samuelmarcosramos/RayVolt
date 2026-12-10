package com.rayvolt.backend.controller;

import com.rayvolt.backend.dto.TripHistoryResponse;
import com.rayvolt.backend.model.Trip;
import com.rayvolt.backend.service.TripReadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.security.Principal;

@RestController
@RequestMapping("/api/trips")
@Tag(name = "trips")
public class TripReadController {
    private final TripReadService service;
    public TripReadController(TripReadService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "Read the authenticated rider's completed trips",
            description = "Newest first, 20 per page (zero-based). Includes distance, duration, start/end hubs and itemized saved charges. "
                    + "Returns 400 for a negative page, 401 without login and 403 for non-riders.")
    @ApiResponse(responseCode = "200", description = "Rider's trip history (empty array if no trips yet)")
    @ApiResponse(responseCode = "401", description = "Authentication required")
    @ApiResponse(responseCode = "403", description = "Role USER required")
    public TripReadService.History history(@RequestParam(defaultValue = "0") int page, Principal principal) {
        return service.history(UserIdentity.requireId(principal), page);
    }
    @GetMapping("/{id}")
    @Operation(summary = "Read the rider's trip outcome", description = "Returns only the authenticated rider's own trip, "
            + "including its saved summary after an uncertain end response. Returns 401, 403 or 404 as appropriate.")
    public Trip get(@PathVariable Long id, Principal principal) {
        return service.get(id, UserIdentity.requireId(principal));
    }

    @GetMapping("/current")
    @Operation(summary = "Read the authenticated rider's active trip", description = "Returns 204 if there is no active trip. "
            + "A pending unlock can also be confirmed by unlocked telemetry from the current attempt. "
            + "Login through Users/PT-9 must provide the rider's principal ID.")
    public ResponseEntity<Trip> current(Principal principal) {
        return service.current(UserIdentity.requireId(principal))
                .map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }
}
