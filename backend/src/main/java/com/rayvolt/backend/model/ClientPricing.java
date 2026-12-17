package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.BadRequestException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Schema(description = "The price per km the client pays, in EUR, with who changed it last and when", example = """
        {"pricePerKm": 0.10, "changedAt": "2026-12-01T09:00:00Z", "changedBy": "1"}""")
@Table(name = "client_pricing")
public class ClientPricing {
    public static final BigDecimal DEFAULT_PRICE = new BigDecimal("0.10");
    private static final BigDecimal MAX_PRICE = new BigDecimal("9999999999.99");
    @Id private Long id = 1L;
    private BigDecimal pricePerKm;
    private Instant changedAt;
    private String changedBy;

    protected ClientPricing() { }

    public ClientPricing(BigDecimal pricePerKm, Instant changedAt, String changedBy) {
        change(pricePerKm, changedAt, changedBy);
    }

    public static BigDecimal requirePrice(BigDecimal price) {
        if (price == null || price.signum() <= 0 || price.compareTo(MAX_PRICE) > 0
                || price.stripTrailingZeros().scale() > 2) {
            throw new BadRequestException("Price per km must be between 0.01 and 9999999999.99 EUR with at most two decimal places");
        }
        return price.setScale(2);
    }

    public void change(BigDecimal price, Instant now, String author) {
        BigDecimal validated = requirePrice(price);
        if (now == null || author == null || author.isBlank()) throw new IllegalArgumentException("Price author and time are required");
        pricePerKm = validated;
        changedAt = now;
        changedBy = author;
    }

    public BigDecimal getPricePerKm() { return pricePerKm; }
    public Instant getChangedAt() { return changedAt; }
    public String getChangedBy() { return changedBy; }
}
