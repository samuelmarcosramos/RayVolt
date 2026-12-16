package com.rayvolt.backend.service;

import com.rayvolt.backend.model.MonthlyBilling;
import com.rayvolt.backend.repository.BillingRepository;
import java.time.*;
import java.util.List;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BillingService {
    public static final ZoneId BILLING_ZONE = ZoneId.of("Europe/Lisbon");
    private final BillingRepository trips;
    private final Clock clock;
    public BillingService(BillingRepository trips, Clock clock) { this.trips = trips; this.clock = clock; }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<MonthlyBilling> lastTwelveMonths() {
        YearMonth current = YearMonth.from(clock.instant().atZone(BILLING_ZONE));
        return IntStream.range(0, 12).mapToObj(offset -> month(current.minusMonths(offset))).toList();
    }

    // Shared by operator revenue and client billing so both use the same trip prices and rounding.
    @Transactional(readOnly = true)
    public MonthlyBilling month(YearMonth month) {
        Instant start = month.atDay(1).atStartOfDay(BILLING_ZONE).toInstant();
        Instant end = month.plusMonths(1).atDay(1).atStartOfDay(BILLING_ZONE).toInstant();
        var totals = trips.totals(start, end);
        return new MonthlyBilling(month.toString(), totals.getKmRidden().setScale(6), totals.getAmountOwed().setScale(2));
    }
}
