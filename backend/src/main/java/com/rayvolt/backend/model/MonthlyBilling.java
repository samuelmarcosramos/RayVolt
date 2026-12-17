package com.rayvolt.backend.model;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

@Schema(description = "Revenue of one month: km ridden on finished trips and what the client owes in EUR", example = """
        {"month": "2026-12", "kmRidden": 152.400000, "amountOwed": 15.24}""")
public record MonthlyBilling(String month, BigDecimal kmRidden, BigDecimal amountOwed) { }
