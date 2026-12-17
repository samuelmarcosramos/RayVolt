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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("PT-56")
class WorkerWalletServiceTest {
    private final TripRiderRepository riders = mock(TripRiderRepository.class);
    private final DepositAccountRepository accounts = mock(DepositAccountRepository.class);
    private final TripRepository trips = mock(TripRepository.class);
    private final SandboxCardClient sandbox = new SandboxCardClient();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-15T10:00:00Z"), ZoneOffset.UTC);
    private final WorkerWalletService service = new WorkerWalletService(riders, accounts, trips, sandbox, clock);

    @Test
    void linksValidSandboxCardStoresOnlyTokenAndTopsUpBalance() {
        when(riders.findById(1L)).thenReturn(Optional.of(new TripRider(1L, RiderCategory.WORKER, true, null)));
        DepositAccount account = DepositAccount.empty(1L);
        when(accounts.findByRiderIdForUpdate(1L)).thenReturn(Optional.of(account));
        when(accounts.findById(1L)).thenReturn(Optional.of(account));
        when(trips.sumPendingChargesByRiderId(1L)).thenReturn(BigDecimal.ZERO);

        WorkerWalletService.WalletSummary linked = service.linkCard(1L, "4242 4242 4242 4242", "12/29", "123");
        assertThat(linked.hasCard()).isTrue();
        assertThat(linked.cardToken()).startsWith("sbx_tok_");
        assertThat(linked.cardToken()).doesNotContain("4242");
        assertThat(linked.cardLast4()).isEqualTo("4242");

        WorkerWalletService.WalletSummary toppedUp = service.topUp(1L, new BigDecimal("30.00"));
        assertThat(toppedUp.availableBalance()).isEqualByComparingTo("30.00");
    }

    @Test
    void refusedSandboxCardIsNotSaved() {
        when(riders.findById(1L)).thenReturn(Optional.of(new TripRider(1L, RiderCategory.WORKER, true, null)));

        assertThatThrownBy(() -> service.linkCard(1L, "4000 0000 0000 0002", "12/29", "123"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("refused");

        verify(accounts, never()).save(any());
    }

    @Test
    void nonWorkersCannotLinkCompanyCardOrTopUp() {
        when(riders.findById(2L)).thenReturn(Optional.of(
                new TripRider(2L, RiderCategory.CONTRACTOR, true, LocalDate.of(2027, 1, 1))));

        assertThatThrownBy(() -> service.linkCard(2L, "4242424242424242", "12/29", "123"))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("Only workers");

        assertThatThrownBy(() -> service.topUp(2L, new BigDecimal("10.00")))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void topUpRequiresLinkedCardAndRespectsMaxLimit() {
        when(riders.findById(1L)).thenReturn(Optional.of(new TripRider(1L, RiderCategory.WORKER, true, null)));
        when(accounts.findByRiderIdForUpdate(1L)).thenReturn(Optional.of(DepositAccount.empty(1L)));

        assertThatThrownBy(() -> service.topUp(1L, new BigDecimal("10.00")))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Link a company card");

        assertThatThrownBy(() -> service.topUp(1L, new BigDecimal("500.01")))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("500.00");
    }

    @Test
    void penaltyLeavesPendingChargeWhenBalanceTooLowAndTopUpSettlesIt() {
        when(riders.findById(1L)).thenReturn(Optional.of(new TripRider(1L, RiderCategory.WORKER, true, null)));
        DepositAccount account = new DepositAccount(1L, new BigDecimal("4.00"));
        account.linkCard("sbx_tok_abc", "4242");
        when(accounts.findByRiderIdForUpdate(1L)).thenReturn(Optional.of(account));
        when(accounts.findById(1L)).thenReturn(Optional.of(account));

        Trip trip = new Trip(1L, 7L, Instant.parse("2026-12-15T09:00:00Z"), 2L, 10.0, 30, new BigDecimal("0.50"));
        service.chargePenalty(1L, trip, new BigDecimal("10.00"));

        assertThat(account.getAvailableBalance()).isEqualByComparingTo("0.00");
        assertThat(trip.getPendingCharge()).isEqualByComparingTo("6.00");

        when(trips.sumPendingChargesByRiderId(1L)).thenReturn(new BigDecimal("6.00"));
        assertThatThrownBy(() -> service.requireNoPendingCharges(1L))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("6.00");

        when(trips.findPendingTripsByRiderIdForUpdate(1L)).thenReturn(List.of(trip));
        when(trips.sumPendingChargesByRiderId(1L)).thenReturn(BigDecimal.ZERO);
        WorkerWalletService.WalletSummary settled = service.topUp(1L, new BigDecimal("20.00"));

        assertThat(trip.getPendingCharge()).isEqualByComparingTo("0.00");
        assertThat(settled.availableBalance()).isEqualByComparingTo("14.00");
        assertThat(settled.pendingCharge()).isEqualByComparingTo("0.00");
    }

    // In order to cover >80% code analysis
        @Test
    void summaryHandlesMissingAccountAndNullPending() {
        when(riders.findById(1L)).thenReturn(Optional.of(new TripRider(1L, RiderCategory.WORKER, true, null)));
        when(accounts.findById(1L)).thenReturn(Optional.empty());
        when(trips.sumPendingChargesByRiderId(1L)).thenReturn(null);

        WorkerWalletService.WalletSummary result = service.summary(1L);
        assertThat(result.hasCard()).isFalse();
        assertThat(result.cardToken()).isNull();
        assertThat(result.cardLast4()).isNull();
        assertThat(result.availableBalance()).isEqualByComparingTo("0.00");
        assertThat(result.pendingCharge()).isEqualByComparingTo("0.00");
    }

    @Test
    void summaryThrowsWhenRiderNotFound() {
        when(riders.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.summary(99L))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("Rider account not found");
    }

    @Test
    void topUpRejectsInvalidAmountsAndMissingAccount() {
        when(riders.findById(1L)).thenReturn(Optional.of(new TripRider(1L, RiderCategory.WORKER, true, null)));

        assertThatThrownBy(() -> service.topUp(1L, null))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("greater than 0");
        assertThatThrownBy(() -> service.topUp(1L, BigDecimal.ZERO))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("greater than 0");
        assertThatThrownBy(() -> service.topUp(1L, new BigDecimal("10.123")))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("at most 2 decimal places");

        when(accounts.findByRiderIdForUpdate(1L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.topUp(1L, new BigDecimal("10.00")))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("Link a company card");
    }

    @Test
    void topUpStopsSettlingPendingTripsWhenBalanceRunsOut() {
        when(riders.findById(1L)).thenReturn(Optional.of(new TripRider(1L, RiderCategory.WORKER, true, null)));
        DepositAccount account = DepositAccount.empty(1L);
        account.linkCard("sbx_tok_abc", "4242");
        when(accounts.findByRiderIdForUpdate(1L)).thenReturn(Optional.of(account));
        when(accounts.findById(1L)).thenReturn(Optional.of(account));

        Trip t1 = new Trip(1L, 7L, Instant.parse("2026-12-15T08:00:00Z"), 2L, 10.0, 30, new BigDecimal("0.50"));
        t1.setPendingCharge(new BigDecimal("15.00"));
        Trip t2 = new Trip(1L, 7L, Instant.parse("2026-12-15T09:00:00Z"), 2L, 10.0, 30, new BigDecimal("0.50"));
        t2.setPendingCharge(new BigDecimal("8.00"));

        when(trips.findPendingTripsByRiderIdForUpdate(1L)).thenReturn(List.of(t1, t2));
        when(trips.sumPendingChargesByRiderId(1L)).thenReturn(new BigDecimal("13.00"));

        WorkerWalletService.WalletSummary result = service.topUp(1L, new BigDecimal("10.00"));
        assertThat(t1.getPendingCharge()).isEqualByComparingTo("5.00");
        assertThat(t2.getPendingCharge()).isEqualByComparingTo("8.00");
        assertThat(result.availableBalance()).isEqualByComparingTo("0.00");
        assertThat(result.pendingCharge()).isEqualByComparingTo("13.00");
    }

    @Test
    void chargePenaltyIgnoresInvalidInputsAndNonWorkers() {
        Trip trip = new Trip(1L, 7L, Instant.parse("2026-12-15T09:00:00Z"), 2L, 10.0, 30, new BigDecimal("0.50"));

        service.chargePenalty(null, trip, new BigDecimal("5.00"));
        service.chargePenalty(1L, null, new BigDecimal("5.00"));
        service.chargePenalty(1L, trip, null);
        service.chargePenalty(1L, trip, BigDecimal.ZERO);

        when(riders.findById(99L)).thenReturn(Optional.empty());
        service.chargePenalty(99L, trip, new BigDecimal("5.00"));

        when(riders.findById(2L)).thenReturn(Optional.of(
                new TripRider(2L, RiderCategory.CONTRACTOR, true, LocalDate.of(2027, 1, 1))));
        service.chargePenalty(2L, trip, new BigDecimal("5.00"));

        verify(accounts, never()).save(any());
        verify(trips, never()).save(any());
    }

    @Test
    void chargeAdditionalPenaltyDeductsAndAddsRemainderToPending() {
        Trip trip = new Trip(1L, 7L, Instant.parse("2026-12-15T09:00:00Z"), 2L, 10.0, 30, new BigDecimal("0.50"));
        trip.setPendingCharge(new BigDecimal("2.00"));

        service.chargeAdditionalPenalty(null, trip, new BigDecimal("5.00"));
        service.chargeAdditionalPenalty(1L, null, new BigDecimal("5.00"));
        service.chargeAdditionalPenalty(1L, trip, BigDecimal.ZERO);

        when(riders.findById(2L)).thenReturn(Optional.of(
                new TripRider(2L, RiderCategory.CONTRACTOR, true, LocalDate.of(2027, 1, 1))));
        service.chargeAdditionalPenalty(2L, trip, new BigDecimal("5.00"));
        verify(accounts, never()).save(any());

        when(riders.findById(1L)).thenReturn(Optional.of(new TripRider(1L, RiderCategory.WORKER, true, null)));
        DepositAccount account = new DepositAccount(1L, new BigDecimal("3.00"));
        when(accounts.findByRiderIdForUpdate(1L)).thenReturn(Optional.of(account));

        service.chargeAdditionalPenalty(1L, trip, new BigDecimal("10.00"));

        assertThat(account.getAvailableBalance()).isEqualByComparingTo("0.00");
        assertThat(trip.getPendingCharge()).isEqualByComparingTo("9.00");
        verify(accounts).save(account);
        verify(trips).save(trip);
    }

    @Test
    void requireNoPendingChargesAllowsNullOrZero() {
        when(trips.sumPendingChargesByRiderId(1L)).thenReturn(null);
        service.requireNoPendingCharges(1L);

        when(trips.sumPendingChargesByRiderId(1L)).thenReturn(BigDecimal.ZERO);
        service.requireNoPendingCharges(1L);
    }

}
