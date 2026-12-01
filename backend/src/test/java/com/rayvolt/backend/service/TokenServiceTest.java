package com.rayvolt.backend.service;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.rayvolt.backend.model.IssuedToken;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserAccount;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.test.util.ReflectionTestUtils;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.time.*;
import java.util.Arrays;
import static org.assertj.core.api.Assertions.*;

@Tag("PT-9")
class TokenServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");

    private static SecretKey key(int fill) {
        byte[] bytes = new byte[32];
        Arrays.fill(bytes, (byte) fill);
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    private static JwtDecoder decoderAt(SecretKey key, Instant instant) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        JwtTimestampValidator expiry = new JwtTimestampValidator(Duration.ZERO);
        expiry.setClock(Clock.fixed(instant, ZoneOffset.UTC));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(expiry, new JwtIssuerValidator("rayvolt")));
        return decoder;
    }

    private IssuedToken issue() {
        UserAccount user = new UserAccount("Ana", "ana@valdren.example", "hash", Role.TECHNICIAN, null);
        ReflectionTestUtils.setField(user, "id", 5L);
        TokenService service = new TokenService(new NimbusJwtEncoder(new ImmutableSecret<>(key(1))),
                Clock.fixed(NOW, ZoneOffset.UTC));
        return service.issue(user);
    }

    @Test
    void tokenCarriesUserIdRoleAndExpiresAfterOneShift() {
        IssuedToken token = issue();
        Jwt jwt = decoderAt(key(1), NOW).decode(token.value());
        assertThat(jwt.getSubject()).isEqualTo("5");
        assertThat(jwt.getClaimAsString("role")).isEqualTo("TECHNICIAN");
        assertThat(jwt.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(8))).isEqualTo(token.expiresAt());
    }

    @Test
    void tokenIsValidUntilItsExpiryAndRejectedJustAfter() {
        String token = issue().value();
        Instant expiry = NOW.plus(TokenService.LIFETIME);
        assertThatNoException().isThrownBy(() -> decoderAt(key(1), expiry.minusSeconds(1)).decode(token));
        assertThatThrownBy(() -> decoderAt(key(1), expiry.plusSeconds(1)).decode(token))
                .isInstanceOf(JwtValidationException.class);
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        String token = issue().value();
        assertThatThrownBy(() -> decoderAt(key(2), NOW).decode(token)).isInstanceOf(BadJwtException.class);
    }
}
