package com.rayvolt.backend.support;

import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.service.TokenService;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.util.ReflectionTestUtils;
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

    public static RequestPostProcessor technician(String id) {
        return jwt().jwt(token -> token.subject(id))
                .authorities(new SimpleGrantedAuthority("ROLE_TECHNICIAN"));
    }

    /** A real signed token for HTTP calls to a running server ("Authorization: Bearer ..."). */
    public static String bearer(TokenService tokens, Role role) {
        UserAccount user = new UserAccount("Test " + role, role.name().toLowerCase() + "@test.valdren.example",
                "hash", role, null);
        ReflectionTestUtils.setField(user, "id", 1L);
        return "Bearer " + tokens.issue(user).value();
    }
}
