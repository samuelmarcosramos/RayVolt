package com.rayvolt.backend.model;

import io.swagger.v3.oas.annotations.media.Schema;
import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.errors.ConflictException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "maintenance_tickets", indexes = {
        @Index(name = "maintenance_tickets_scooter_status_idx", columnList = "scooter_id,status")
})
@Schema(description = "A maintenance ticket; the SLA deadline is 4 h (HIGH), 24 h (MEDIUM) or 72 h (LOW) after creation", example = """
        {"id": 31, "scooterId": 12, "type": "REPAIR", "description": "Rear brake is loose", "priority": "HIGH", "createdAt": "2026-12-10T09:15:00Z", "slaDeadline": "2026-12-10T13:15:00Z", "assignedTechnicianId": 6, "faultRelated": false, "closeNote": null, "closedAt": null, "closedLate": false, "status": "IN_PROGRESS"}""")
public class MaintenanceTicket {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "scooter_id", nullable = false)
    private Long scooterId;

    @Enumerated(EnumType.STRING)
    @Column(name = "ticket_type", nullable = false)
    private MaintenanceTicketType type;

    @Column(nullable = false, columnDefinition = "text")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MaintenanceTicketPriority priority;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "sla_deadline", nullable = false)
    private Instant slaDeadline;

    @Column(name = "assigned_technician_id")
    private Long assignedTechnicianId;

    @Column(name = "fault_related", nullable = false)
    private boolean faultRelated;

    @Column(name = "close_note", length = 500)
    private String closeNote;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "closed_late", nullable = false)
    private boolean closedLate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MaintenanceTicketStatus status;

    @Column(name = "trip_id")
    private Long tripId;

    @Enumerated(EnumType.STRING)
    @Column(name = "damage_status")
    private DamageStatus damageStatus;

    protected MaintenanceTicket() {
    }

    public MaintenanceTicket(Long id, Long scooterId, MaintenanceTicketType type, String description,
            MaintenanceTicketPriority priority, Instant createdAt) {
        if (id != null && id <= 0) {
            throw new BadRequestException("Ticket ID must be a positive number");
        }
        if (scooterId == null || scooterId <= 0) {
            throw new BadRequestException("Scooter ID must be a positive number");
        }
        if (description == null || description.isBlank() || description.strip().length() > 500) {
            throw new BadRequestException("Ticket description must contain 1 to 500 characters");
        }
        this.id = id;
        this.scooterId = scooterId;
        this.type = Objects.requireNonNull(type, "Ticket type is required");
        this.description = description.strip();
        this.priority = Objects.requireNonNull(priority, "Ticket priority is required");
        this.createdAt = Objects.requireNonNull(createdAt, "Ticket creation time is required");
        this.slaDeadline = priority.deadlineFrom(createdAt);
        this.status = MaintenanceTicketStatus.OPEN;
    }

    public Long getId() {
        return id;
    }

    public Long getScooterId() {
        return scooterId;
    }

    public MaintenanceTicketType getType() {
        return type;
    }

    public String getDescription() {
        return description;
    }

    public MaintenanceTicketPriority getPriority() {
        return priority;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getSlaDeadline() {
        return slaDeadline;
    }

    public MaintenanceTicketStatus getStatus() {
        return status;
    }

    public Long getAssignedTechnicianId() {
        return assignedTechnicianId;
    }

    public boolean isFaultRelated() {
        return faultRelated;
    }

    public String getCloseNote() {
        return closeNote;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public boolean isClosedLate() {
        return closedLate;
    }

    public Long getTripId() {
        return tripId;
    }

    public DamageStatus getDamageStatus() {
        return damageStatus;
    }

    public void reportedFromTrip(Long tripId) {
        if (tripId == null || tripId <= 0) {
            throw new BadRequestException("Trip ID must be a positive number");
        }
        this.tripId = tripId;
        this.damageStatus = DamageStatus.PENDING;
    }

    public void decideDamage(boolean confirmed) {
        if (damageStatus == null) {
            throw new ConflictException("Only a ticket from a rider's damage report can charge for damage");
        }
        if (damageStatus != DamageStatus.PENDING) {
            throw new ConflictException("The damage on this ticket has already been decided");
        }
        if (status == MaintenanceTicketStatus.CLOSED) {
            throw new ConflictException("The damage cannot be decided on a closed ticket");
        }
        damageStatus = confirmed ? DamageStatus.CONFIRMED : DamageStatus.REJECTED;
    }

    public void markFaultRelated() {
        faultRelated = true;
    }

    public void startWork() {
        if (status != MaintenanceTicketStatus.OPEN) {
            throw new ConflictException("Only open tickets can move to in progress");
        }
        status = MaintenanceTicketStatus.IN_PROGRESS;
    }

    public void close(String note, Instant closedAt) {
        if (status != MaintenanceTicketStatus.IN_PROGRESS) {
            throw new ConflictException("Only in-progress tickets can be closed");
        }
        if (damageStatus == DamageStatus.PENDING) {
            throw new ConflictException("Confirm or reject the reported damage before closing the ticket");
        }
        if (note == null || note.isBlank() || note.strip().length() > 500) {
            throw new BadRequestException("Close note must contain 1 to 500 characters");
        }
        if (closedAt == null) {
            throw new BadRequestException("Ticket close time is required");
        }
        this.closeNote = note.strip();
        this.closedAt = closedAt;
        this.closedLate = closedAt.isAfter(slaDeadline);
        this.status = MaintenanceTicketStatus.CLOSED;
    }

    public void assignToTechnician(Long technicianId) {
        if (technicianId == null || technicianId <= 0) {
            throw new BadRequestException("Technician ID must be a positive number");
        }
        this.assignedTechnicianId = technicianId;
    }
}
