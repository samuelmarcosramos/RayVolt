package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.SpeedZone;
import com.rayvolt.backend.config.SecurityConfig;
import com.rayvolt.backend.service.AuthService;
import com.rayvolt.backend.service.SpeedZoneService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/rules/zones")
@SecurityRequirement(name = "bearer")
@Tag(name = "rules")
@ApiResponse(responseCode = "401", description = AuthService.LOGIN_REQUIRED)
@ApiResponse(responseCode = "403", description = SecurityConfig.ACCESS_DENIED)
public class SpeedZoneController {
    private final SpeedZoneService service;

    public SpeedZoneController(SpeedZoneService service) { this.service = service; }

    @Schema(description = "Speed limit in whole km/h, from 5 to 25", example = """
            {"speedLimitKmh": 15}""")
    public record SpeedLimitRequest(Integer speedLimitKmh) { }

    @GetMapping
    @Operation(summary = "Read the speed zones of the site", description = "Client managers only. The zones are "
            + "fixed circles of the site (centre lat/lon and radiusMeters), each with its speed limit in km/h.")
    @ApiResponse(responseCode = "200", description = "Every speed zone with its limit")
    public List<SpeedZone> list() {
        return service.list();
    }

    @PutMapping("/{id}/speed-limit")
    @Operation(summary = "Set the speed limit of a zone", description = "Client managers only. The limit is a whole "
            + "number of km/h from 5 to 25 inclusive (400 otherwise). From the next telemetry reading, a rider going "
            + "faster than the limit inside the zone is charged the speeding fee, at most once per zone per trip.")
    @ApiResponse(responseCode = "200", description = "The zone with its new speed limit")
    @ApiResponse(responseCode = "400", description = "Speed limit must be between 5 and 25 km/h")
    @ApiResponse(responseCode = "404", description = "Speed zone not found")
    public SpeedZone changeSpeedLimit(
            @Parameter(description = "Speed zone ID", example = "2") @PathVariable Long id,
            @RequestBody SpeedLimitRequest request) {
        return service.changeSpeedLimit(id, request.speedLimitKmh());
    }
}
