package com.rayvolt.backend.model;

import java.math.BigDecimal;

public record MonthlyBilling(String month, BigDecimal kmRidden, BigDecimal amountOwed) { }
