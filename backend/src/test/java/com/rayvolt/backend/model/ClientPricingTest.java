package com.rayvolt.backend.model;

import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import static org.assertj.core.api.Assertions.*;

@Tag("PT-101")
class ClientPricingTest {
    private static final Instant NOW = Instant.parse("2026-12-08T12:00:00Z");
    @ParameterizedTest @ValueSource(strings = {"0.01", "0.10", "9999999999.99"})
    void acceptsPositiveMonetaryBoundaries(String amount) {
        var price = new ClientPricing(new BigDecimal(amount), NOW, "synthetic-admin");
        assertThat(price.getPricePerKm()).as("Positive EUR price is preserved exactly").isEqualByComparingTo(amount);
        assertThat(price.getChangedAt()).isEqualTo(NOW);
        assertThat(price.getChangedBy()).isEqualTo("synthetic-admin");
    }
    @ParameterizedTest @NullSource @ValueSource(strings = {"0", "-0.01", "0.001", "10000000000"})
    void invalidUpdateCannotReplaceTheLastValidPrice(String amount) {
        var price = new ClientPricing(ClientPricing.DEFAULT_PRICE, NOW, "synthetic-admin");
        assertThatThrownBy(() -> price.change(amount == null ? null : new BigDecimal(amount), NOW.plusSeconds(1), "other"))
                .isInstanceOf(com.rayvolt.backend.errors.BadRequestException.class);
        assertThat(price.getPricePerKm()).as("An invalid save leaves the existing price intact").isEqualByComparingTo("0.10");
        assertThat(price.getChangedAt()).isEqualTo(NOW);
        assertThat(price.getChangedBy()).isEqualTo("synthetic-admin");
    }
    @Test void requiresServerAuditFields() {
        assertThatThrownBy(() -> new ClientPricing(ClientPricing.DEFAULT_PRICE, null, "admin")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClientPricing(ClientPricing.DEFAULT_PRICE, NOW, " ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ClientPricing(ClientPricing.DEFAULT_PRICE, NOW, null)).isInstanceOf(IllegalArgumentException.class);
    }
}
