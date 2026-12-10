package com.rayvolt.backend.model;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.assertj.core.api.Assertions.*;

@Tag("PT-55")
class DepositSettlementTest {
    @Test void everyHeldCentMustBeEitherCapturedOrReleased() {
        assertThatThrownBy(() -> new DepositSettlement(BigDecimal.TEN, BigDecimal.ONE, BigDecimal.ONE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DepositSettlement(BigDecimal.TEN, new BigDecimal("-1"), new BigDecimal("11")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DepositSettlement(null, BigDecimal.ZERO, BigDecimal.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new DepositSettlement(BigDecimal.TEN, BigDecimal.ONE, new BigDecimal("9")).releasedAmount())
                .isEqualByComparingTo("9");
    }
}
