package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.BadRequestException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

public enum KpiPeriod {
    TODAY,
    LAST_7_DAYS,
    LAST_30_DAYS;

    public static KpiPeriod fromParam(String raw) {
        if (raw == null || raw.isBlank()) {
            return LAST_7_DAYS;
        }
        return switch (raw.strip().toLowerCase(Locale.ROOT)) {
            case "today" -> TODAY;
            case "7d", "last_7_days", "last-7-days", "last 7 days" -> LAST_7_DAYS;
            case "30d", "last_30_days", "last-30-days", "last 30 days" -> LAST_30_DAYS;
            default -> throw new BadRequestException("Unsupported KPI period: " + raw);
        };
    }

    public Instant startFrom(Instant now) {
        LocalDate today = now.atZone(ZoneOffset.UTC).toLocalDate();
        return switch (this) {
            case TODAY -> today.atStartOfDay(ZoneOffset.UTC).toInstant();
            case LAST_7_DAYS -> today.minusDays(6).atStartOfDay(ZoneOffset.UTC).toInstant();
            case LAST_30_DAYS -> today.minusDays(29).atStartOfDay(ZoneOffset.UTC).toInstant();
        };
    }

    public int totalDays() {
        return switch (this) {
            case TODAY -> 1;
            case LAST_7_DAYS -> 7;
            case LAST_30_DAYS -> 30;
        };
    }

    public LocalDate firstDate(Instant now) {
        return startFrom(now).atZone(ZoneOffset.UTC).toLocalDate();
    }

    public LocalDate lastDate(Instant now) {
        return now.atZone(ZoneOffset.UTC).toLocalDate();
    }

    public long daysBetweenInclusive(Instant now) {
        return ChronoUnit.DAYS.between(firstDate(now), lastDate(now)) + 1;
    }
}