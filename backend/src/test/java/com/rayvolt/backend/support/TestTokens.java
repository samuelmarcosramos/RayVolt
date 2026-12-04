package com.rayvolt.backend.support;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

/** A request authenticated like a logged-in USER: the JWT subject is the user (and rider) id. */
public final class TestTokens {
    private TestTokens() { }

    public static RequestPostProcessor rider(String id) {
        return jwt().jwt(token -> token.subject(id)).authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    /** A request authenticated like a logged-in OPERATOR. */
    public static RequestPostProcessor operator() {
        return jwt().jwt(token -> token.subject("1")).authorities(new SimpleGrantedAuthority("ROLE_OPERATOR"));
    }
}
