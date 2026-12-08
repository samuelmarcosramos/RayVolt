package com.rayvolt.backend.model;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.Locale;

@Entity
@Table(name = "users")
public class UserAccount {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String email;
    private String passwordHash;
    @Enumerated(EnumType.STRING)
    private Role role;
    private LocalDate endDate;

    protected UserAccount() { }

    public UserAccount(String name, String email, String passwordHash, Role role, LocalDate endDate) {
        if (name == null || name.isBlank() || email == null || email.isBlank()
                || passwordHash == null || passwordHash.isBlank() || role == null) {
            throw new IllegalArgumentException("Name, email, password and role are required");
        }
        this.name = name.trim();
        this.email = normalizeEmail(email);
        this.passwordHash = passwordHash;
        this.role = role;
        this.endDate = endDate;
    }

    public static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    /** The end date is the last day the account may be used. */
    public boolean isActiveOn(LocalDate day) {
        return endDate == null || !day.isAfter(endDate);
    }

    public void changeRole(Role newRole) {
        if (newRole == null) {
            throw new IllegalArgumentException("Role is required");
        }
        this.role = newRole;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public Role getRole() { return role; }
    public LocalDate getEndDate() { return endDate; }
}
