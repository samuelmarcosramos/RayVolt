package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketPriority;
import com.rayvolt.backend.model.MaintenanceTicketType;
import com.rayvolt.backend.service.MaintenanceTicketService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import java.security.Principal;

@RestController
@RequestMapping("/api/maintenance-tickets")
@SecurityRequirement(name = "bearer")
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

    @GetMapping("/open")
    @Operation(summary = "List open maintenance tickets",
            description = "Returns the tickets that are not closed (OPEN and IN_PROGRESS) ordered by SLA deadline.")
    public List<MaintenanceTicket> openTickets() {
        return service.openTickets();
    }

    @GetMapping("/technicians")
    @Operation(summary = "List technician accounts", description = "Returns accounts whose role is TECHNICIAN.")
    public List<MaintenanceTicketService.TechnicianOption> technicians() {
        return service.technicians();
    }

    @GetMapping("/assigned")
    @Operation(summary = "List the authenticated technician's tickets",
            description = "Returns only this technician's non-closed tickets ordered by SLA deadline.")
    public List<MaintenanceTicketService.TechnicianTicket> assignedTickets(Principal principal) {
        return service.assignedTickets(UserIdentity.requireId(principal));
    }

    @PatchMapping("/{ticketId}/start")
    @Operation(summary = "Start work on an assigned ticket",
            description = "Moves this technician's open ticket to IN_PROGRESS.")
    public MaintenanceTicket startWork(@PathVariable Long ticketId, Principal principal) {
        return service.startWork(ticketId, UserIdentity.requireId(principal));
    }

    @PostMapping("/{ticketId}/close")
    @Operation(summary = "Close an assigned maintenance ticket",
            description = "Records the close note and time, marks late closures, restores eligible scooters, and "
                    + "sends CLEAR_FAULT for tickets created while telemetry reported a fault.")
    public MaintenanceTicket close(@PathVariable Long ticketId, Principal principal,
            @Valid @RequestBody CloseMaintenanceTicketRequest request) {
        return service.close(ticketId, UserIdentity.requireId(principal), request.note());
    }

    @PostMapping("/{ticketId}/damage/confirm")
    @Operation(summary = "Confirm the damage a rider reported",
            description = "On a ticket opened from a rider's damage report, charges the fee to that rider's trip. "
                    + "The fee must be more than 0 and at most the client manager's damage fee. "
                    + "A ticket decides its damage only once (409).")
    public MaintenanceTicket confirmDamage(@PathVariable Long ticketId, Principal principal,
            @Valid @RequestBody ConfirmDamageRequest request) {
        return service.confirmDamage(ticketId, UserIdentity.requireId(principal), request.fee());
    }

    @PostMapping("/{ticketId}/damage/reject")
    @Operation(summary = "Reject the damage a rider reported",
            description = "Marks the reported damage as not confirmed, so the rider is not charged.")
    public MaintenanceTicket rejectDamage(@PathVariable Long ticketId, Principal principal) {
        return service.rejectDamage(ticketId, UserIdentity.requireId(principal));
    }

    @PatchMapping("/{ticketId}/assignee")
    @Operation(summary = "Assign an open ticket", description = "Assigns or reassigns an open ticket to a technician.")
    public MaintenanceTicket assign(@PathVariable Long ticketId,
            @Valid @RequestBody AssignMaintenanceTicketRequest request) {
        return service.assign(ticketId, request.technicianId());
    }

    public record CreateMaintenanceTicketRequest(
            @NotNull @Positive Long scooterId,
            @NotNull MaintenanceTicketType type,
            @NotBlank String description,
            @NotNull MaintenanceTicketPriority priority) {
    }

    public record AssignMaintenanceTicketRequest(@NotNull @Positive Long technicianId) {
    }

    public record ConfirmDamageRequest(@NotNull @Positive @Digits(integer = 10, fraction = 2) BigDecimal fee) {
    }

    public record CloseMaintenanceTicketRequest(@NotBlank @Size(max = 500) String note) {
    }
}
