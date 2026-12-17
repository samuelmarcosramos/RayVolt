package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.BadRequestException;
import java.time.YearMonth;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("PT-56")
class SandboxCardClientTest {
    private final SandboxCardClient client = new SandboxCardClient();
    private final YearMonth now = YearMonth.of(2026, 12);

    @Test
    void tokenizesValidSandboxVisaCardWithoutExposingPan() {
        SandboxCardClient.TokenizedCard result = client.tokenize("4242-4242-4242-4242", "12/29", "123", now);
        assertThat(result.token()).startsWith("sbx_tok_");
        assertThat(result.token()).doesNotContain("4242");
        assertThat(result.last4()).isEqualTo("4242");
    }

    @Test
    void rejectsRefusedSandboxCards() {
        assertThatThrownBy(() -> client.tokenize("4000000000000002", "12/29", "123", now))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("refused");
    }

    @Test
    void rejectsExpiredInvalidLuhnAndInvalidCvcCards() {
        assertThatThrownBy(() -> client.tokenize("4242424242424242", "11/26", "123", now))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("expired");

        assertThatThrownBy(() -> client.tokenize("4242424242424241", "12/29", "123", now))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("validation");

        assertThatThrownBy(() -> client.tokenize("4242424242424242", "12/29", "12", now))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Security code");
    }
}
