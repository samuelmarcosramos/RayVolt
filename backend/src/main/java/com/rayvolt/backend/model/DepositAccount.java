package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.ConflictException;
import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "deposit_accounts")
public class DepositAccount {
    @Id private Long riderId;
    private BigDecimal availableBalance;
    private String cardToken;
    private String cardLast4;

    protected DepositAccount() { }

    public DepositAccount(Long riderId, BigDecimal availableBalance) {
        if (riderId == null || riderId <= 0 || availableBalance == null || availableBalance.signum() < 0) {
            throw new IllegalArgumentException("A valid sandbox account and balance are required");
        }
        this.riderId = riderId;
        this.availableBalance = availableBalance;
    }

    public static DepositAccount fundedSandbox(Long riderId) {
        return new DepositAccount(riderId, new BigDecimal("40.00"));
    }

    public static DepositAccount empty(Long riderId) {
        return new DepositAccount(riderId, BigDecimal.ZERO.setScale(2));
    }

    public void linkCard(String token, String last4) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Sandbox card token is required");
        }
        this.cardToken = token;
        this.cardLast4 = last4;
    }

    public boolean hasCard() {
        return cardToken != null && !cardToken.isBlank();
    }

    public void topUp(BigDecimal amount) {
        if (!hasCard()) {
            throw new ConflictException("Link a company card before topping up");
        }
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Top-up amount must be positive");
        }
        availableBalance = availableBalance.add(amount);
    }

    public BigDecimal deductUpToBalance(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal deducted = availableBalance.min(amount);
        availableBalance = availableBalance.subtract(deducted);
        return deducted;
    }

    public void hold(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Deposit amount must be positive");
        }
        if (availableBalance.compareTo(amount) < 0) {
            throw new ConflictException("Deposit hold failed: insufficient sandbox balance");
        }
        availableBalance = availableBalance.subtract(amount);
    }

    public void release(BigDecimal amount) {
        if (amount == null || amount.signum() < 0) {
            throw new IllegalArgumentException("Released amount must not be negative");
        }
        availableBalance = availableBalance.add(amount);
    }

    public Long getRiderId() { return riderId; }
    public BigDecimal getAvailableBalance() { return availableBalance; }
    public String getCardToken() { return cardToken; }
    public String getCardLast4() { return cardLast4; }
}
