package com.rayvolt.backend.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;

@Embeddable
@Schema(description = "What happened to the deposit held at start, in EUR: captured for charges and released back to the rider", example = """
        {"heldAmount": 20.00, "capturedAmount": 1.50, "releasedAmount": 18.50}""")
public record DepositSettlement(BigDecimal heldAmount, BigDecimal capturedAmount, BigDecimal releasedAmount) {
    public DepositSettlement {
        if (heldAmount == null || capturedAmount == null || releasedAmount == null
                || heldAmount.signum() < 0 || capturedAmount.signum() < 0 || releasedAmount.signum() < 0
                || capturedAmount.add(releasedAmount).compareTo(heldAmount) != 0) {
            throw new IllegalArgumentException("Captured and released amounts must account for the full deposit");
        }
    }
}
