package com.rayvolt.backend.config;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.rayvolt.backend.service.TokenService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;

@Configuration
public class JwtConfig {
    private static final Logger LOG = LoggerFactory.getLogger(JwtConfig.class);
    private static final int MIN_KEY_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    @Bean
    SecretKey jwtKey(@Value("${rayvolt.jwt.secret:}") String secret) {
        return new SecretKeySpec(keyBytes(secret), "HmacSHA256");
    }

    static byte[] keyBytes(String secret) {
        if (secret == null || secret.isBlank()) {
            LOG.warn("rayvolt.jwt.secret is not set: using a random key, so tokens stop working after a restart");
            byte[] random = new byte[MIN_KEY_BYTES];
            RANDOM.nextBytes(random);
            return random;
        }
        byte[] bytes = Base64.getDecoder().decode(secret.trim());
        if (bytes.length < MIN_KEY_BYTES) {
            throw new IllegalStateException("rayvolt.jwt.secret must be Base64 for at least 32 bytes");
        }
        return bytes;
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey jwtKey) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(jwtKey));
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey jwtKey, Clock clock) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtKey).macAlgorithm(MacAlgorithm.HS256).build();
        JwtTimestampValidator expiry = new JwtTimestampValidator(Duration.ZERO);
        expiry.setClock(clock);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(expiry, new JwtIssuerValidator(TokenService.ISSUER)));
        return decoder;
    }
}
