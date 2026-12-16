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
}
