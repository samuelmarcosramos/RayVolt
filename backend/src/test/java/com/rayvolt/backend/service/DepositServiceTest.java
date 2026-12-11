package com.rayvolt.backend.service;

import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;

import com.rayvolt.backend.errors.ConflictException;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.math.BigDecimal;
import java.time.*;
import java.util.Optional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("PT-16") @Tag("PT-55")
class DepositServiceTest {
    private final DepositAccountRepository accounts = mock(DepositAccountRepository.class);
    private final DepositHoldRepository holds = mock(DepositHoldRepository.class);
    private final TripRulesService rules = mock(TripRulesService.class);
    private final Instant now = Instant.parse("2026-11-25T10:00:00Z");
    private final DepositService service = new DepositService(accounts, holds, Clock.fixed(now, ZoneOffset.UTC), rules);

    @BeforeEach void configuredRules() { when(rules.current()).thenReturn(com.rayvolt.backend.RulesFixture.defaults()); }

    @ParameterizedTest
    @CsvSource({"19.99,false", "20.00,true", "20.01,true"})
    void holdsTwentyEuroOnlyWhenTheSandboxBalanceCoversIt(String balance, boolean succeeds) {
        DepositAccount account = new DepositAccount(1L, new BigDecimal(balance));
        when(accounts.findByRiderIdForUpdate(1L)).thenReturn(Optional.of(account));
        when(holds.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        if (succeeds) {
            DepositHold hold = service.hold(1L);
            assertThat(hold.getAmount()).isEqualByComparingTo("20.00");
            assertThat(hold.getHeldAt()).isEqualTo(now);
            assertThat(account.getAvailableBalance()).isEqualByComparingTo(new BigDecimal(balance).subtract(new BigDecimal("20")));
            service.attach(hold, 3L);
            assertThat(hold.getTripId()).isEqualTo(3L);
        } else {
            assertThatThrownBy(() -> service.hold(1L)).isInstanceOf(ConflictException.class);
            assertThat(account.getAvailableBalance()).isEqualByComparingTo(balance);
            verifyNoInteractions(holds);
        }
    }

    @Test @Tag("PT-52")
    void holdsTheSnapshotAmountAndReleasesItAfterConfigurationChanges() {
        DepositAccount account = new DepositAccount(1L, new BigDecimal("40.00"));
        when(accounts.findByRiderIdForUpdate(1L)).thenReturn(Optional.of(account));
        when(holds.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        DepositHold hold = service.hold(1L, new BigDecimal("25.00"));
        assertThat(account.getAvailableBalance()).isEqualByComparingTo("15.00");
        assertThat(hold.getAmount()).isEqualByComparingTo("25.00");
        when(holds.findByTripIdForUpdate(3L)).thenReturn(Optional.of(hold));
        service.release(3L);
        assertThat(account.getAvailableBalance()).as("Release uses the held amount, independent of current rules").isEqualByComparingTo("40.00");
    }

    @Test @Tag("PT-52")
    void zeroDepositDoesNotRequireAnAccount() {
        assertThat(service.hold(1L, BigDecimal.ZERO)).isNull();
        verifyNoInteractions(accounts, holds);
    }

    @Test @Tag("PT-52")
    void nullDepositDoesNotRequireAnAccount() {
        assertThat(service.hold(1L, null)).as("A null deposit disables the hold").isNull();
        verifyNoInteractions(accounts, holds);
    }

    @Test
    void missingSandboxAccountRejectsTheHold() {
        assertThatThrownBy(() -> service.hold(1L)).isInstanceOf(ConflictException.class);
        verifyNoInteractions(holds);
    }

    @Test
    void releasingTheSameHoldTwiceRefundsItOnlyOnce() {
        DepositAccount account = new DepositAccount(1L, new BigDecimal("20.00"));
        DepositHold hold = new DepositHold(1L, new BigDecimal("20.00"), now);
        hold.attachTo(3L);
        when(accounts.findByRiderIdForUpdate(1L)).thenReturn(Optional.of(account));
        when(holds.findByTripIdForUpdate(3L)).thenReturn(Optional.of(hold));
        service.release(3L);
        service.release(3L);
        assertThat(account.getAvailableBalance()).isEqualByComparingTo("40.00");
        assertThat(hold.getStatus()).isEqualTo("RELEASED");
        verify(accounts, times(1)).save(account);
    }

    @ParameterizedTest
    @CsvSource({"0,0,20,RELEASED", "0.01,0.01,19.99,CAPTURED", "19.99,19.99,0.01,CAPTURED",
            "20,20,0,CAPTURED", "20.01,20,0,CAPTURED"})
    void settlementReleasesOnlyTheRemainderAndNeverCapturesAboveTheHold(String charges, String captured,
            String released, String status) {
        DepositAccount account = new DepositAccount(1L, BigDecimal.ZERO);
        DepositHold hold = new DepositHold(1L, new BigDecimal("20.00"), now);
        when(accounts.findByRiderIdForUpdate(1L)).thenReturn(Optional.of(account));
        when(holds.findByTripIdForUpdate(3L)).thenReturn(Optional.of(hold));
        var result = service.settle(3L, new BigDecimal(charges));
        assertThat(result.heldAmount()).isEqualByComparingTo("20");
        assertThat(result.capturedAmount()).isEqualByComparingTo(captured);
        assertThat(result.releasedAmount()).isEqualByComparingTo(released);
        assertThat(account.getAvailableBalance()).as("Only the remainder of the hold returns to the available balance")
                .isEqualByComparingTo(released);
        assertThat(hold.getStatus()).isEqualTo(status);
        assertThat(service.settle(3L, new BigDecimal(charges))).as("Repeating settlement is idempotent").isEqualTo(result);
        verify(accounts, times(1)).save(account);
        verify(holds, times(1)).save(hold);
    }

    @Test void noHoldMeansNoDepositSettlement() {
        assertThat(service.settle(3L, BigDecimal.TEN)).isNull();
        verifyNoInteractions(accounts);
    }

    @Test void changingChargesAfterSettlementCannotDebitOrRefundAgain() {
        DepositAccount account = new DepositAccount(1L, BigDecimal.ZERO);
        DepositHold hold = new DepositHold(1L, new BigDecimal("20"), now);
        when(accounts.findByRiderIdForUpdate(1L)).thenReturn(Optional.of(account));
        when(holds.findByTripIdForUpdate(3L)).thenReturn(Optional.of(hold));
        service.settle(3L, new BigDecimal("5"));
        assertThatThrownBy(() -> service.settle(3L, new BigDecimal("6"))).isInstanceOf(ConflictException.class);
        assertThat(account.getAvailableBalance()).isEqualByComparingTo("15");
        verify(accounts, times(1)).save(account);
    }

    @Test void invalidChargesCannotSettleAndMissingAccountCannotReleaseTheHold() {
        assertThatThrownBy(() -> service.settle(3L, null)).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.settle(3L, new BigDecimal("-0.01"))).isInstanceOf(ConflictException.class);
        verifyNoInteractions(holds, accounts);
        DepositHold hold = new DepositHold(1L, new BigDecimal("20"), now);
        when(holds.findByTripIdForUpdate(3L)).thenReturn(Optional.of(hold));
        assertThatThrownBy(() -> service.settle(3L, BigDecimal.ZERO)).isInstanceOf(ConflictException.class);
        assertThat(hold.getStatus()).isEqualTo("HELD");
        verify(holds, never()).save(any());
    }

    @Test
    void captureKeepsTheChargeAndReleasesOnlyTheRemainder() {
        DepositAccount account = new DepositAccount(1L, new BigDecimal("20.00"));
        DepositHold hold = new DepositHold(1L, new BigDecimal("20.00"), now);
        when(accounts.findByRiderIdForUpdate(1L)).thenReturn(Optional.of(account));
        when(holds.findByTripIdForUpdate(3L)).thenReturn(Optional.of(hold));
        service.capture(3L, new BigDecimal("5.00"));
        service.capture(3L, new BigDecimal("5.00"));
        assertThat(account.getAvailableBalance()).isEqualByComparingTo("35.00");
        assertThat(hold.getCapturedAmount()).isEqualByComparingTo("5.00");
        verify(accounts, times(1)).save(account);
    }
}
