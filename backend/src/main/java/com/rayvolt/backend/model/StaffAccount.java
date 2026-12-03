package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.BadRequestException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "staff_accounts")
public class StaffAccount {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StaffAccountRole role;

    protected StaffAccount() {
    }

    public StaffAccount(Long id, String displayName, StaffAccountRole role) {
        if (id != null && id <= 0) {
            throw new BadRequestException("Staff account ID must be a positive number");
        }
        if (displayName == null || displayName.isBlank()) {
            throw new BadRequestException("Staff account name is required");
        }
        this.id = id;
        this.displayName = displayName.strip();
        this.role = java.util.Objects.requireNonNull(role, "Staff account role is required");
    }

    public Long getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public StaffAccountRole getRole() {
        return role;
    }
}
