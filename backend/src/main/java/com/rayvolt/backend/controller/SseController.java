package com.rayvolt.backend.controller;

import com.rayvolt.backend.service.AuthService;
import com.rayvolt.backend.model.ScooterLive;
import io.swagger.v3.oas.annotations.Operation;
import com.rayvolt.backend.service.SseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import java.util.List;

@RestController
@RequestMapping("/api/scooters")
@SecurityRequirement(name = "bearer")
@Tag(name = "scooters")
@ApiResponse(responseCode = "401", description = AuthService.LOGIN_REQUIRED)
@ApiResponse(responseCode = "403", description = FleetController.FLEET_READERS)
public class SseController {
    private final SseService service;

    public SseController(SseService service) {
        this.service = service;
    }

    @GetMapping("/state")
    @Operation(summary = "Read the live state of the fleet", description = "Operators, technicians and client managers. "
            + "Latest telemetry of every scooter joined with its fleet data, for the fleet dashboard.")
    @ApiResponse(responseCode = "200", description = "Live state of every scooter")
    public List<ScooterLive> list() {
        return service.list();
    }

    @GetMapping("/{id}/state")
    @Operation(summary = "Read the live state of a scooter", description = "Operators, technicians and client "
            + "managers. Latest telemetry of one scooter joined with its fleet data.")
    @ApiResponse(responseCode = "200", description = "Live state of the scooter")
    @ApiResponse(responseCode = "404", description = "Scooter not found")
    public ScooterLive get(@Parameter(description = FleetController.SCOOTER_ID, example = "12") @PathVariable Long id) {
        return service.get(id);
    }

    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "Stream live scooter updates", description = "Operators, technicians and client managers. "
            + "Server-sent events: a \"connected\" comment first, then one event per telemetry update and per "
            + "committed scooter addition, edit, state change or retirement, whose data is the scooter's live state "
            + "as JSON. A RETIRED event removes a scooter from active fleet views. The stream stays open until the "
            + "client closes it; after a reconnect, load /api/scooters/state to recover a current snapshot.")
    @ApiResponse(responseCode = "200", description = "Event stream of live scooter states",
            content = @Content(mediaType = MediaType.TEXT_EVENT_STREAM_VALUE,
                    schema = @Schema(implementation = ScooterLive.class),
                    examples = @ExampleObject(value = """
                            :connected

                            data:{"scooterId": 12, "type": "Standard", "status": "IN_USE", "battery": 79, "lat": 40.6318, "lon": -8.6583, "positionStatus": "MOVING", "hubId": 1, "hubName": "North Gate", "fault": false, "lastSeen": "2026-12-10T10:05:00Z", "lowBattery": false}
                            """)))
    public SseEmitter stream() {
        return service.subscribe();
    }
}
