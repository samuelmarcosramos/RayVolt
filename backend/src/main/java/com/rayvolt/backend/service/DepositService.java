package com.rayvolt.backend.service;

import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import com.rayvolt.backend.errors.ConflictException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.Clock;

@Service
public class DepositService implements PaymentGateway {
    private final TripRulesService rules;
    private final DepositAccountRepository accounts;
    private final DepositHoldRepository holds;
    private final Clock clock;

    public DepositService(DepositAccountRepository accounts, DepositHoldRepository holds, Clock clock, TripRulesService rules) {
        this.accounts = accounts;
        this.holds = holds;
        this.clock = clock;
        this.rules = rules;
    }

    @Override
    public BigDecimal depositAmount() { return rules.current().getValues().depositAmount(); }

    @Override
    @Transactional
    public DepositHold hold(Long riderId) { return hold(riderId, depositAmount()); }

    @Override
    @Transactional
    public DepositHold hold(Long riderId, BigDecimal amount) {
        if (amount == null || amount.signum() == 0) return null;
        DepositAccount account = accounts.findByRiderIdForUpdate(riderId)
                .orElseThrow(() -> new ConflictException("Deposit hold failed: sandbox account not found"));
        account.hold(amount);
        accounts.save(account);
        return holds.save(new DepositHold(riderId, amount, clock.instant()));
    }

    @Override
    @Transactional
    public void attach(DepositHold hold, Long tripId) {
        hold.attachTo(tripId);
        holds.save(hold);
    }

    @Override
    @Transactional
    public void release(Long tripId) {
        DepositHold hold = holds.findByTripIdForUpdate(tripId).orElse(null);
        if (hold == null || !hold.isHeld()) return;
        DepositAccount account = account(hold.getRiderId());
        account.release(hold.getAmount());
        hold.release();
        accounts.save(account);
        holds.save(hold);
    }

    @Override
    @Transactional
    public void capture(Long tripId, BigDecimal amount) {
        DepositHold hold = holds.findByTripIdForUpdate(tripId)
                .orElseThrow(() -> new ConflictException("Deposit hold not found"));
        if (amount == null || amount.signum() < 0 || amount.compareTo(hold.getAmount()) > 0) {
            throw new ConflictException("Captured amount must be within the deposit hold");
        }
        if (!hold.isHeld()) {
            if ("CAPTURED".equals(hold.getStatus()) && amount.compareTo(hold.getCapturedAmount()) == 0) return;
            throw new ConflictException("Deposit hold is already settled");
        }
        DepositAccount account = account(hold.getRiderId());
        account.release(hold.getAmount().subtract(amount));
        hold.capture(amount);
        accounts.save(account);
        holds.save(hold);
    }

    private DepositAccount account(Long riderId) {
        return accounts.findByRiderIdForUpdate(riderId)
                .orElseThrow(() -> new ConflictException("Sandbox account not found"));
    }
}
