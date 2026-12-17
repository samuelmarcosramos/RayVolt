package com.rayvolt.backend.model;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;

@Schema(description = "Client billing for a Europe/Lisbon calendar month. Each breakdown independently sums to the total.", example = """
        {"month":"2026-12","kmRidden":2.5,"amountOwed":0.25,
         "byHub":[{"key":"1","label":"Main Gate","kmRidden":2.5,"amountOwed":0.25}],
         "byRole":[{"key":"WORKER","label":"WORKER","kmRidden":2.5,"amountOwed":0.25}],
         "byScooterType":[{"key":"standard","label":"standard","kmRidden":2.5,"amountOwed":0.25}]}""")
public record ClientBilling(String month, BigDecimal kmRidden, BigDecimal amountOwed,
        List<Breakdown> byHub, List<Breakdown> byRole, List<Breakdown> byScooterType) {
    public record Breakdown(String key, String label, BigDecimal kmRidden, BigDecimal amountOwed) { }
}
