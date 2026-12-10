package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.BadRequestException;

public record DamageReport(String description) {
    public static final int MAX_DESCRIPTION_LENGTH = 500;

    public DamageReport {
        if (description == null || description.isBlank()) {
            throw new BadRequestException("Describe the damage to report it");
        }
        description = description.strip();
        if (description.length() > MAX_DESCRIPTION_LENGTH) {
            throw new BadRequestException("Damage description must have at most "
                    + MAX_DESCRIPTION_LENGTH + " characters");
        }
    }
}
