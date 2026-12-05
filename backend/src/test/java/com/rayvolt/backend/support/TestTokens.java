package com.rayvolt.backend.support;

import org.springframework.test.web.servlet.request.RequestPostProcessor;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

/** A request authenticated like a logged-in user: the JWT subject is the user (and rider) id. */
public final class TestTokens {
    private TestTokens() { }

    public static RequestPostProcessor rider(String id) {
        return jwt().jwt(token -> token.subject(id));
    }
}
