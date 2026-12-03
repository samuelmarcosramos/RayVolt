package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.BadRequestException;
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

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MaintenanceTicketStatus status;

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
        if (description == null || description.isBlank()) {
            throw new BadRequestException("Ticket description is required");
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

    public void startWork() {
        if (status != MaintenanceTicketStatus.OPEN) {
            throw new com.rayvolt.backend.errors.ConflictException("Only open tickets can move to in progress");
        }
        status = MaintenanceTicketStatus.IN_PROGRESS;
    }

    public void assignToTechnician(Long technicianId) {
        if (technicianId == null || technicianId <= 0) {
            throw new BadRequestException("Technician ID must be a positive number");
        }
        this.assignedTechnicianId = technicianId;
    }
}
