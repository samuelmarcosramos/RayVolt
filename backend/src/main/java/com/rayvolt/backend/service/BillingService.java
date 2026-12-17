package com.rayvolt.backend.service;

import com.rayvolt.backend.model.MonthlyBilling;
import com.rayvolt.backend.repository.BillingRepository;
import java.time.*;
import java.util.*;
import java.math.BigDecimal;
import java.util.function.Function;
import com.rayvolt.backend.model.ClientBilling;
import com.rayvolt.backend.errors.BadRequestException;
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

    @Transactional(readOnly = true)
    public ClientBilling detail(String requestedMonth) {
        YearMonth current = YearMonth.from(clock.instant().atZone(BILLING_ZONE));
        YearMonth selected = current;
        if (requestedMonth != null) {
            if (!requestedMonth.matches("[0-9]{4}-(0[1-9]|1[0-2])")) {
                throw new BadRequestException("Choose a month in YYYY-MM format.");
            }
            selected = YearMonth.parse(requestedMonth);
            if (selected.getYear() < 1 || selected.isAfter(current)) {
                throw new BadRequestException("Choose the current month or an earlier month from year 0001.");
            }
        }
        Instant start = selected.atDay(1).atStartOfDay(BILLING_ZONE).toInstant();
        Instant end = selected.plusMonths(1).atDay(1).atStartOfDay(BILLING_ZONE).toInstant();
        var groups = trips.breakdown(start, end);
        BigDecimal km = groups.stream().map(BillingRepository.GroupTotals::getKmRidden).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal amount = groups.stream().map(BillingRepository.GroupTotals::getAmountOwed).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ClientBilling(selected.toString(), km.setScale(6), amount.setScale(2),
                group(groups, g -> g.getHubId() == null ? "UNKNOWN" : g.getHubId().toString(),
                        g -> g.getHubName() == null ? "Unknown hub" : g.getHubName()),
                group(groups, BillingRepository.GroupTotals::getRiderCategory, BillingRepository.GroupTotals::getRiderCategory),
                group(groups, BillingRepository.GroupTotals::getScooterType, BillingRepository.GroupTotals::getScooterType));
    }

    private List<ClientBilling.Breakdown> group(List<BillingRepository.GroupTotals> groups,
            Function<BillingRepository.GroupTotals, String> key, Function<BillingRepository.GroupTotals, String> label) {
        Map<String, ClientBilling.Breakdown> rows = new TreeMap<>();
        for (var g : groups) {
            rows.merge(key.apply(g), new ClientBilling.Breakdown(key.apply(g), label.apply(g),
                    g.getKmRidden().setScale(6), g.getAmountOwed().setScale(2)),
                    (a, b) -> new ClientBilling.Breakdown(a.key(), a.label(),
                            a.kmRidden().add(b.kmRidden()), a.amountOwed().add(b.amountOwed())));
        }
        return rows.values().stream().sorted(Comparator.comparing(ClientBilling.Breakdown::label)
                .thenComparing(ClientBilling.Breakdown::key)).toList();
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
