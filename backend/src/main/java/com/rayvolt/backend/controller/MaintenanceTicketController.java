package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketPriority;
import com.rayvolt.backend.model.MaintenanceTicketType;
import com.rayvolt.backend.service.MaintenanceTicketService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/maintenance-tickets")
// TODO: enforce operator authorization when Users is integrated.
public class MaintenanceTicketController {
    private final MaintenanceTicketService service;

    public MaintenanceTicketController(MaintenanceTicketService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a maintenance ticket",
            description = "Creates an open ticket and sets its SLA deadline from its priority.")
    public MaintenanceTicket create(@Valid @RequestBody CreateMaintenanceTicketRequest request) {
        return service.create(request.scooterId(), request.type(), request.description(), request.priority());
    }

    public record CreateMaintenanceTicketRequest(
            @NotNull @Positive Long scooterId,
            @NotNull MaintenanceTicketType type,
            @NotBlank String description,
            @NotNull MaintenanceTicketPriority priority) {
    }
}
