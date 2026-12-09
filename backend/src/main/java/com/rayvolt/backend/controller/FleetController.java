package com.rayvolt.backend.controller;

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
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/scooters")
// TODO: restrict these operations to operators when the Users module provides authorization.
public class FleetController {
    private final FleetService service;
    private final RiderPolicyService policies;
    private final TripRulesService rules;

    public FleetController(FleetService service, RiderPolicyService policies, TripRulesService rules) {
        this.service = service;
        this.policies = policies;
        this.rules = rules;
    }

    @GetMapping
    public List<Scooter> list() {
        return service.list();
    }

    @GetMapping("/available")
    @Operation(summary = "Find available scooters",
            description = "Returns AVAILABLE scooters under the authenticated rider policy, or the configured minimum for anonymous discovery, "
                    + "at every hub or only at the selected hub. The inclusive threshold is a server-side business rule; hub and type are optional.")
    public List<AvailableScooter> findAvailable(
            @Parameter(description = "Optional positive ID of the selected hub, all hubs when left out")
            @RequestParam(required = false) Long hubId,
            @Parameter(description = "Optional scooter type: Standard, Cargo, or Patrol")
            @RequestParam(required = false) String type, Principal principal) {
        if (principal == null) return service.findAvailable(hubId, type, rules.current().getValues().minimumBattery());
        TripPolicy policy = policies.forRider(RiderIdentity.requireId(principal));
        return service.findAvailable(hubId, type, policy.getMinimumBattery()).stream()
                .filter(scooter -> policy.allowsType(scooter.type())).toList();
    }

    @GetMapping("/{id}")
    public Scooter get(@PathVariable Long id) {
        return service.get(id);
    }

    @PostMapping
    public ResponseEntity<Scooter> add(@RequestBody ScooterRequest request) {
        Scooter scooter = service.add(request.type(), request.hubId());
        return ResponseEntity.created(URI.create("/api/scooters/" + scooter.getId())).body(scooter);
    }

    @PutMapping("/{id}")
    public Scooter edit(@PathVariable Long id, @RequestBody ScooterRequest request) {
        return service.edit(id, request.type(), request.hubId());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> retire(@PathVariable Long id) {
        service.retire(id);
        return ResponseEntity.noContent().build();
    }

    public record ScooterRequest(String type, Long hubId) {
        public ScooterRequest {
            if (type == null || type.isBlank() || hubId == null || hubId <= 0) {
                throw new BadRequestException("Scooter type and hub ID are required");
            }
        }
    }
}
