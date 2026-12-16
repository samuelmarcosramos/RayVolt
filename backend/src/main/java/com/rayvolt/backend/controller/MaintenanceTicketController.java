package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.SecurityConfig;
import com.rayvolt.backend.service.AuthService;
import com.rayvolt.backend.model.MaintenanceTicket;
import com.rayvolt.backend.model.MaintenanceTicketPriority;
import com.rayvolt.backend.model.MaintenanceTicketType;
import com.rayvolt.backend.service.MaintenanceTicketService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "tickets")
@ApiResponse(responseCode = "401", description = AuthService.LOGIN_REQUIRED)
public class MaintenanceTicketController {
    private static final String TICKET_ID = "Id of the maintenance ticket";
    private static final String OPERATORS_ONLY = SecurityConfig.ACCESS_DENIED;
    private static final String NOT_ASSIGNED = SecurityConfig.ACCESS_DENIED + "\nTicket is not assigned to this technician";
    private static final String NOT_FOUND = "Maintenance ticket not found";
    private static final String DAMAGE_DECIDED = "Only a ticket from a rider's damage report can charge for damage\n"
            + "The damage on this ticket has already been decided\nThe damage cannot be decided on a closed ticket";
    private final MaintenanceTicketService service;

    public MaintenanceTicketController(MaintenanceTicketService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a maintenance ticket",
            description = "Operators only. Creates an open ticket and sets its SLA deadline from its priority: "
                    + "4 h for HIGH, 24 h for MEDIUM and 72 h for LOW. Returns 404 for an unknown scooter and 409 for "
                    + "a retired scooter.")
    @ApiResponse(responseCode = "201", description = "Ticket created")
    @ApiResponse(responseCode = "400", description = "description: must not be blank\n" + "priority: must not be null\n" + "scooterId: must be greater than 0\n" + "type: must not be null\n" + "Ticket description must contain 1 to 500 characters")
    @ApiResponse(responseCode = "403", description = OPERATORS_ONLY)
    @ApiResponse(responseCode = "404", description = "Scooter not found")
    @ApiResponse(responseCode = "409", description = "A ticket cannot be opened for a retired scooter")
    public MaintenanceTicket create(@Valid @RequestBody CreateMaintenanceTicketRequest request) {
        return service.create(request.scooterId(), request.type(), request.description(), request.priority());
    }

    @GetMapping("/open")
    @Operation(summary = "List open maintenance tickets", description = "Operators only. Returns the tickets that are "
            + "not closed (OPEN and IN_PROGRESS), ordered by SLA deadline.")
    @ApiResponse(responseCode = "200", description = "Open tickets, earliest deadline first")
    @ApiResponse(responseCode = "403", description = OPERATORS_ONLY)
    public List<MaintenanceTicket> openTickets() {
        return service.openTickets();
    }

    @GetMapping("/technicians")
    @Operation(summary = "List technician accounts", description = "Operators only. Returns the accounts whose role "
            + "is TECHNICIAN, to pick an assignee.")
    @ApiResponse(responseCode = "200", description = "Technician accounts")
    @ApiResponse(responseCode = "403", description = OPERATORS_ONLY)
    public List<MaintenanceTicketService.TechnicianOption> technicians() {
        return service.technicians();
    }

    @GetMapping("/assigned")
    @Operation(summary = "List the authenticated technician's tickets",
            description = "Technicians only. Returns only this technician's non-closed tickets ordered by SLA deadline.")
    @ApiResponse(responseCode = "200", description = "The technician's tickets, earliest deadline first")
    @ApiResponse(responseCode = "403", description = SecurityConfig.ACCESS_DENIED + "\n" + "Technician account is required")
    public List<MaintenanceTicketService.TechnicianTicket> assignedTickets(Principal principal) {
        return service.assignedTickets(UserIdentity.requireId(principal));
    }

    @PatchMapping("/{ticketId}/start")
    @Operation(summary = "Start work on an assigned ticket",
            description = "Technicians only. Moves this technician's open ticket to IN_PROGRESS. Returns 403 for a "
                    + "ticket assigned to someone else.")
    @ApiResponse(responseCode = "200", description = "The ticket in progress")
    @ApiResponse(responseCode = "403", description = NOT_ASSIGNED)
    @ApiResponse(responseCode = "404", description = NOT_FOUND)
    public MaintenanceTicket startWork(
            @Parameter(description = TICKET_ID, example = "31") @PathVariable Long ticketId, Principal principal) {
        return service.startWork(ticketId, UserIdentity.requireId(principal));
    }

    @PostMapping("/{ticketId}/close")
    @Operation(summary = "Close an assigned maintenance ticket",
            description = "Technicians only. Records the close note and time, marks late closures, restores eligible "
                    + "scooters, and sends CLEAR_FAULT for tickets created while telemetry reported a fault. Returns "
                    + "403 for a ticket assigned to someone else.")
    @ApiResponse(responseCode = "200", description = "The closed ticket")
    @ApiResponse(responseCode = "400", description = "note: must not be blank\n" + "note: size must be between 0 and 500")
    @ApiResponse(responseCode = "403", description = NOT_ASSIGNED)
    @ApiResponse(responseCode = "404", description = NOT_FOUND)
    public MaintenanceTicket close(@Parameter(description = TICKET_ID, example = "31") @PathVariable Long ticketId,
            Principal principal, @Valid @RequestBody CloseMaintenanceTicketRequest request) {
        return service.close(ticketId, UserIdentity.requireId(principal), request.note());
    }

    @PostMapping("/{ticketId}/damage/confirm")
    @Operation(summary = "Confirm the damage a rider reported",
            description = "Technicians only. On a ticket opened from a rider's damage report, charges the fee to that "
                    + "rider's trip. The fee must be more than 0 and at most the client manager's damage fee. "
                    + "A ticket decides its damage only once (409). Returns 403 for a ticket assigned to someone else.")
    @ApiResponse(responseCode = "200", description = "The ticket with the damage confirmed")
    @ApiResponse(responseCode = "400", description = "The fee is missing, not more than 0, has more than 2 decimal "
            + "places or is above the damage fee.")
    @ApiResponse(responseCode = "403", description = NOT_ASSIGNED)
    @ApiResponse(responseCode = "404", description = NOT_FOUND)
    @ApiResponse(responseCode = "409", description = DAMAGE_DECIDED)
    public MaintenanceTicket confirmDamage(
            @Parameter(description = TICKET_ID, example = "31") @PathVariable Long ticketId, Principal principal,
            @Valid @RequestBody ConfirmDamageRequest request) {
        return service.confirmDamage(ticketId, UserIdentity.requireId(principal), request.fee());
    }

    @PostMapping("/{ticketId}/damage/reject")
    @Operation(summary = "Reject the damage a rider reported",
            description = "Technicians only. Marks the reported damage as not confirmed, so the rider is not "
                    + "charged. Returns 403 for a ticket assigned to someone else.")
    @ApiResponse(responseCode = "200", description = "The ticket with the damage rejected")
    @ApiResponse(responseCode = "403", description = NOT_ASSIGNED)
    @ApiResponse(responseCode = "404", description = NOT_FOUND)
    @ApiResponse(responseCode = "409", description = DAMAGE_DECIDED)
    public MaintenanceTicket rejectDamage(
            @Parameter(description = TICKET_ID, example = "31") @PathVariable Long ticketId, Principal principal) {
        return service.rejectDamage(ticketId, UserIdentity.requireId(principal));
    }

    @PatchMapping("/{ticketId}/assignee")
    @Operation(summary = "Assign an open ticket", description = "Operators only. Assigns or reassigns an open ticket "
            + "to a technician. Returns 404 for an unknown ticket or technician and 409 for a ticket that is not open.")
    @ApiResponse(responseCode = "200", description = "The assigned ticket")
    @ApiResponse(responseCode = "400", description = "technicianId: must not be null\n" + "technicianId: must be greater than 0")
    @ApiResponse(responseCode = "403", description = OPERATORS_ONLY)
    @ApiResponse(responseCode = "404", description = NOT_FOUND)
    @ApiResponse(responseCode = "409", description = "Only open tickets can be assigned")
    public MaintenanceTicket assign(@Parameter(description = TICKET_ID, example = "31") @PathVariable Long ticketId,
            @Valid @RequestBody AssignMaintenanceTicketRequest request) {
        return service.assign(ticketId, request.technicianId());
    }

    @Schema(description = "Scooter, type (REPAIR or BATTERY_SWAP), what is wrong and priority (HIGH, MEDIUM or LOW)",
            example = """
            {"scooterId": 12, "type": "REPAIR", "description": "Rear brake is loose", "priority": "HIGH"}""")
    public record CreateMaintenanceTicketRequest(
            @NotNull @Positive Long scooterId,
            @NotNull MaintenanceTicketType type,
            @NotBlank String description,
            @NotNull MaintenanceTicketPriority priority) {
    }

    @Schema(description = "Id of the technician account that gets the ticket", example = """
            {"technicianId": 6}""")
    public record AssignMaintenanceTicketRequest(@NotNull @Positive Long technicianId) {
    }

    @Schema(description = "The damage fee to charge in EUR, more than 0 and at most the client manager's damage fee",
            example = """
            {"fee": 25.00}""")
    public record ConfirmDamageRequest(@NotNull @Positive @Digits(integer = 10, fraction = 2) BigDecimal fee) {
    }

    @Schema(description = "What was done, at most 500 characters", example = """
            {"note": "Replaced the rear brake pads"}""")
    public record CloseMaintenanceTicketRequest(@NotBlank @Size(max = 500) String note) {
    }
}
