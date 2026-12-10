package com.rayvolt.backend.model;

import jakarta.persistence.Embeddable;
import java.math.BigDecimal;

@Embeddable
public record DepositSettlement(BigDecimal heldAmount, BigDecimal capturedAmount, BigDecimal releasedAmount) {
    public DepositSettlement {
        if (heldAmount == null || capturedAmount == null || releasedAmount == null
                || heldAmount.signum() < 0 || capturedAmount.signum() < 0 || releasedAmount.signum() < 0
                || capturedAmount.add(releasedAmount).compareTo(heldAmount) != 0) {
            throw new IllegalArgumentException("Captured and released amounts must account for the full deposit");
        }
    }
}
