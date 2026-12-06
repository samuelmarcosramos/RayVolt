package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.ImportApiSecurity;
import com.rayvolt.backend.errors.UnauthorizedException;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.service.AuthService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import java.time.Instant;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AuthController.class)
@ImportApiSecurity
@Tag("PT-9")
class AuthControllerTest {
    private static final Instant EXPIRES = Instant.parse("2026-11-25T18:00:00Z");

    @Autowired MockMvc mvc;
    @MockitoBean AuthService service;

    private static UserAccount user() {
        UserAccount user = new UserAccount("Ana", "ana@valdren.example", "hash", Role.OPERATOR, null);
        ReflectionTestUtils.setField(user, "id", 5L);
        return user;
    }

    private static String body(String email, String password) {
        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }

    @Test
    void loginReturnsTokenExpiryAndUserRole() throws Exception {
        when(service.login("ana@valdren.example", "pass"))
                .thenReturn(new LoginResponse(new IssuedToken("signed-token", EXPIRES), user()));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(body("ana@valdren.example", "pass")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("signed-token"))
                .andExpect(jsonPath("$.expiresAt").value(EXPIRES.toString()))
                .andExpect(jsonPath("$.user.role").value("OPERATOR"))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist());
    }

    @Test
    void wrongCredentialsReturn401WithTheMessageShownToTheUser() throws Exception {
        when(service.login(any(), any())).thenThrow(new UnauthorizedException("Invalid email or password"));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(body("ana@valdren.example", "wrong")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid email or password"));
    }

    @Test
    void expiredAccountReturns401() throws Exception {
        when(service.login(any(), any())).thenThrow(new UnauthorizedException("This account has expired"));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(body("ana@valdren.example", "pass")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("This account has expired"));
    }

    @Test
    void blankFieldsReturn400WithoutCallingTheService() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body("", "pass")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body("a@b.c", " ")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void meWithoutATokenReturns401() throws Exception {
        mvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.detail").value("Login required"));
        verifyNoInteractions(service);
    }

    @Test
    void meWithAMalformedTokenReturns401() throws Exception {
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void meReturnsTheUserNamedByTheToken() throws Exception {
        when(service.current(5L)).thenReturn(user());
        mvc.perform(get("/api/auth/me").with(jwt().jwt(token -> token.subject("5").claim("role", "OPERATOR"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(5))
                .andExpect(jsonPath("$.email").value("ana@valdren.example"))
                .andExpect(jsonPath("$.role").value("OPERATOR"));
    }

    @Test
    @Tag("PT-10")
    void meKeepsTheTokenRoleUntilTheNextLoginAfterARoleChange() throws Exception {
        when(service.current(5L)).thenReturn(user());
        mvc.perform(get("/api/auth/me").with(jwt().jwt(token -> token.subject("5").claim("role", "USER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("USER"));
    }
}
