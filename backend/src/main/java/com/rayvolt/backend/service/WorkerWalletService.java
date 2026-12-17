package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.errors.ConflictException;
import com.rayvolt.backend.errors.ForbiddenException;
import com.rayvolt.backend.model.DepositAccount;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.model.Trip;
import com.rayvolt.backend.model.TripRider;
import com.rayvolt.backend.repository.DepositAccountRepository;
import com.rayvolt.backend.repository.TripRepository;
import com.rayvolt.backend.repository.TripRiderRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkerWalletService {
    private static final BigDecimal MAX_TOP_UP = new BigDecimal("500.00");

    private final TripRiderRepository riders;
    private final DepositAccountRepository accounts;
    private final TripRepository trips;
    private final SandboxCardClient sandbox;
    private final Clock clock;

    public WorkerWalletService(TripRiderRepository riders, DepositAccountRepository accounts,
            TripRepository trips, SandboxCardClient sandbox, Clock clock) {
        this.riders = riders;
        this.accounts = accounts;
        this.trips = trips;
        this.sandbox = sandbox;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public WalletSummary summary(Long riderId) {
        TripRider rider = requireRider(riderId);
        DepositAccount account = accounts.findById(riderId).orElse(null);
        BigDecimal balance = account == null ? BigDecimal.ZERO.setScale(2) : account.getAvailableBalance();
        BigDecimal pending = trips.sumPendingChargesByRiderId(riderId);
        if (pending == null) pending = BigDecimal.ZERO;
        return new WalletSummary(
                rider.getCategory(),
                account != null && account.hasCard(),
                account != null ? account.getCardToken() : null,
                account != null ? account.getCardLast4() : null,
                balance.setScale(2),
                pending.setScale(2));
    }

    @Transactional
    public WalletSummary linkCard(Long riderId, String cardNumber, String expiry, String cvc) {
        requireWorker(riderId);
        YearMonth currentMonth = YearMonth.from(clock.instant().atZone(ZoneOffset.UTC));
        SandboxCardClient.TokenizedCard tokenized = sandbox.tokenize(cardNumber, expiry, cvc, currentMonth);

        DepositAccount account = accounts.findByRiderIdForUpdate(riderId)
                .orElseGet(() -> DepositAccount.empty(riderId));
        account.linkCard(tokenized.token(), tokenized.last4());
        accounts.save(account);
        return summary(riderId);
    }

    @Transactional
    public WalletSummary topUp(Long riderId, BigDecimal amount) {
        requireWorker(riderId);
        if (amount == null || amount.signum() <= 0) {
            throw new BadRequestException("Top-up amount must be greater than 0");
        }
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new BadRequestException("Top-up amount can have at most 2 decimal places");
        }
        if (amount.compareTo(MAX_TOP_UP) > 0) {
            throw new BadRequestException("Top-up amount cannot exceed 500.00 EUR");
        }

        DepositAccount account = accounts.findByRiderIdForUpdate(riderId)
                .orElseThrow(() -> new ConflictException("Link a company card before topping up"));
        account.topUp(amount.setScale(2));

        // Automatically settle oldest pending penalties from the newly topped-up balance
        List<Trip> pendingTrips = trips.findPendingTripsByRiderIdForUpdate(riderId);
        for (Trip trip : pendingTrips) {
            if (account.getAvailableBalance().signum() <= 0) break;
            BigDecimal due = trip.getPendingCharge();
            BigDecimal paid = account.deductUpToBalance(due);
            trip.setPendingCharge(due.subtract(paid));
            trips.save(trip);
        }

        accounts.save(account);
        return summary(riderId);
    }

    /**
     * Charges a worker's penalty against their sandbox balance.
     * Any unpaid remainder stays as pendingCharge on the trip and blocks future trips.
     */
    @Transactional
    public void chargePenalty(Long riderId, Trip trip, BigDecimal penaltyAmount) {
        if (riderId == null || trip == null || penaltyAmount == null || penaltyAmount.signum() <= 0) {
            return;
        }
        TripRider rider = riders.findById(riderId).orElse(null);
        if (rider == null || rider.getCategory() != RiderCategory.WORKER) {
            return;
        }
        DepositAccount account = accounts.findByRiderIdForUpdate(riderId)
                .orElseGet(() -> DepositAccount.empty(riderId));
        BigDecimal paid = account.deductUpToBalance(penaltyAmount);
        BigDecimal remainder = penaltyAmount.subtract(paid);
        trip.setPendingCharge(remainder);
        accounts.save(account);
        trips.save(trip);
    }

    /**
     * Adjusts a worker's penalty when damage is confirmed after trip end,
     * charging only the incremental damage fee (since overtime/no-hub were already charged at trip end).
     */
    @Transactional
    public void chargeAdditionalPenalty(Long riderId, Trip trip, BigDecimal additionalPenalty) {
        if (riderId == null || trip == null || additionalPenalty == null || additionalPenalty.signum() <= 0) {
            return;
        }
        TripRider rider = riders.findById(riderId).orElse(null);
        if (rider == null || rider.getCategory() != RiderCategory.WORKER) {
            return;
        }
        DepositAccount account = accounts.findByRiderIdForUpdate(riderId)
                .orElseGet(() -> DepositAccount.empty(riderId));
        BigDecimal paid = account.deductUpToBalance(additionalPenalty);
        BigDecimal remainder = trip.getPendingCharge().add(additionalPenalty.subtract(paid));
        trip.setPendingCharge(remainder);
        accounts.save(account);
        trips.save(trip);
    }

    @Transactional(readOnly = true)
    public void requireNoPendingCharges(Long riderId) {
        BigDecimal pending = trips.sumPendingChargesByRiderId(riderId);
        if (pending != null && pending.signum() > 0) {
            throw new ConflictException("You have a pending penalty charge of "
                    + pending.setScale(2) + " EUR. Top up your company card balance before starting a new trip.");
        }
    }

    private TripRider requireRider(Long riderId) {
        return riders.findById(riderId)
                .orElseThrow(() -> new ForbiddenException("Rider account not found"));
    }

    private TripRider requireWorker(Long riderId) {
        TripRider rider = requireRider(riderId);
        if (rider.getCategory() != RiderCategory.WORKER) {
            throw new ForbiddenException("Only workers can link a company card and top up balance");
        }
        return rider;
    }

    @io.swagger.v3.oas.annotations.media.Schema(description = "A worker's wallet; amounts in EUR", example = """
            {"category": "WORKER", "hasCard": true, "cardToken": "sbx_tok_3f9c2a7e1b4d4e6f8a0b2c4d6e8f0a1b", "cardLast4": "4242", "availableBalance": 18.00, "pendingCharge": 0.00}""")
    public record WalletSummary(
            RiderCategory category,
            boolean hasCard,
            String cardToken,
            String cardLast4,
            BigDecimal availableBalance,
            BigDecimal pendingCharge) { }
}