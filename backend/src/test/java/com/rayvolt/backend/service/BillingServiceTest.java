package com.rayvolt.backend.service;

import com.rayvolt.backend.repository.BillingRepository;
import java.math.BigDecimal;
import java.time.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("PT-102")
class BillingServiceTest {
    private final BillingRepository trips = mock(BillingRepository.class);
    @BeforeEach void totals() {
        var totals = mock(BillingRepository.Totals.class);
        when(totals.getKmRidden()).thenReturn(new BigDecimal("2.5"));
        when(totals.getAmountOwed()).thenReturn(new BigDecimal("0.25"));
        when(trips.totals(any(), any())).thenReturn(totals);
    }
    @Test void twelveMonthsIncludeCurrentMonthAndCrossYearBoundaryNewestFirst() {
        var service = new BillingService(trips, Clock.fixed(Instant.parse("2026-01-15T12:00:00Z"), ZoneOffset.UTC));
        var reports = service.lastTwelveMonths();
        assertThat(reports).hasSize(12);
        assertThat(reports).extracting(x -> x.month()).containsExactly("2026-01", "2025-12", "2025-11", "2025-10",
                "2025-09", "2025-08", "2025-07", "2025-06", "2025-05", "2025-04", "2025-03", "2025-02");
        assertThat(reports.getFirst().kmRidden()).isEqualByComparingTo("2.5");
        assertThat(reports.getFirst().amountOwed()).isEqualByComparingTo("0.25");
        verify(trips, times(12)).totals(any(), any());
    }
    @ParameterizedTest @CsvSource({
        "2026-03,2026-03-01T00:00:00Z,2026-03-31T23:00:00Z",
        "2026-10,2026-09-30T23:00:00Z,2026-11-01T00:00:00Z",
        "2024-02,2024-02-01T00:00:00Z,2024-03-01T00:00:00Z"
    })
    void usesLisbonCalendarBoundariesIncludingDaylightSavingAndLeapYear(String month, String start, String end) {
        new BillingService(trips, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)).month(YearMonth.parse(month));
        verify(trips).totals(Instant.parse(start), Instant.parse(end));
    }
    @Test void currentMonthUsesLisbonRatherThanUtcAtSummerMidnight() {
        var reports = new BillingService(trips, Clock.fixed(Instant.parse("2026-06-30T23:30:00Z"), ZoneOffset.UTC)).lastTwelveMonths();
        assertThat(reports.getFirst().month()).isEqualTo("2026-07");
        assertThat(reports.getLast().month()).isEqualTo("2025-08");
    }
}
