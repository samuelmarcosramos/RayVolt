package com.rayvolt.backend.config;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import java.util.Base64;
import static org.assertj.core.api.Assertions.*;

@Tag("PT-9")
class JwtConfigTest {
    @Test
    void missingSecretFallsBackToARandom256BitKey() {
        byte[] first = JwtConfig.keyBytes("");
        assertThat(first).hasSize(32);
        assertThat(JwtConfig.keyBytes(null)).hasSize(32).isNotEqualTo(first);
    }

    @Test
    void secretMustDecodeToAtLeast32Bytes() {
        String exactly32 = Base64.getEncoder().encodeToString(new byte[32]);
        String only31 = Base64.getEncoder().encodeToString(new byte[31]);
        assertThat(JwtConfig.keyBytes(exactly32)).hasSize(32);
        assertThatIllegalStateException().isThrownBy(() -> JwtConfig.keyBytes(only31))
                .withMessageContaining("at least 32 bytes");
    }
}
