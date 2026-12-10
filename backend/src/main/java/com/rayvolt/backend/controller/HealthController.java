package com.rayvolt.backend.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "health")
public class HealthController {

    @GetMapping("/api/health")
    @Operation(summary = "Check that the API is up", description = "Open to everyone, no login. Answers status OK "
            + "while the backend runs; used by Docker Compose and the deploy checks.")
    @ApiResponse(responseCode = "200", description = "The API is up", content = @Content(mediaType = "application/json",
            schema = @Schema(type = "object"), examples = @ExampleObject(value = "{\"status\": \"OK\"}")))
    public Map<String, String> health() {
        return Map.of("status", "OK");
    }
}
