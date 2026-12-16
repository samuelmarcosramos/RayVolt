package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.CurrentUser;
import com.rayvolt.backend.model.LoginResponse;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.service.TokenService;
import com.rayvolt.backend.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "auth")
public class AuthController {
    private final AuthService service;

    public AuthController(AuthService service) { this.service = service; }

    @Schema(description = "Email and password of the account; the email ignores case", example = """
            {"email": "ana.costa@valdren.example", "password": "correct-horse-42"}""")
    public record LoginRequest(@NotBlank String email, @NotBlank String password) { }

    @PostMapping("/login")
    @Operation(summary = "Log in", description = "Returns a bearer token valid for 8 hours and the user with "
            + "their role. Returns 401 \"Invalid email or password\" for a wrong email or password, and 401 "
            + "\"This account has expired\" when the account end date has passed. Logging out is done by "
            + "discarding the token.")
    @ApiResponse(responseCode = "200", description = "Logged in")
    @ApiResponse(responseCode = "400", description = "email: must not be blank\n" + "password: must not be blank")
    @ApiResponse(responseCode = "401", description = AuthService.INVALID_CREDENTIALS + "\n" + AuthService.ACCOUNT_EXPIRED)
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        return service.login(request.email(), request.password());
    }

    @GetMapping("/me")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Current user", description = "Returns the logged-in user with the role of their "
            + "token: a role changed by an admin shows from the next login. Returns 401 without a valid token or "
            + "when the account has expired.")
    @ApiResponse(responseCode = "200", description = "The logged-in account")
    @ApiResponse(responseCode = "401", description = AuthService.LOGIN_REQUIRED + "\n" + AuthService.ACCOUNT_EXPIRED)
    public CurrentUser me(@AuthenticationPrincipal Jwt jwt) {
        UserAccount user = service.current(Long.valueOf(jwt.getSubject()));
        Role tokenRole = Role.valueOf(jwt.getClaimAsString(TokenService.ROLE_CLAIM));
        return new CurrentUser(user.getId(), user.getName(), user.getEmail(), tokenRole);
    }
}
