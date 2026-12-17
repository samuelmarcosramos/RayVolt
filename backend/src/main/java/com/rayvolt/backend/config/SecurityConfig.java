package com.rayvolt.backend.config;

import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.service.AuthService;
import com.rayvolt.backend.service.TokenService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import java.io.IOException;

@Configuration
public class SecurityConfig {
    static final String STREAM_PATH = "/api/scooters/stream";
    public static final String ACCESS_DENIED = "Your role does not have access to this feature";

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(SecurityConfig::accessRules)
                .oauth2ResourceServer(server -> server
                        .bearerTokenResolver(tokenResolver())
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(roleConverter()))
                        .authenticationEntryPoint(SecurityConfig::unauthorized)
                        .accessDeniedHandler(SecurityConfig::forbidden))
                .exceptionHandling(errors -> errors.authenticationEntryPoint(SecurityConfig::unauthorized)
                        .accessDeniedHandler(SecurityConfig::forbidden));
        return http.build();
    }

    /** Who may call what. Keep in sync with the frontend's ACCESS map (frontend/src/auth/access.ts). */
    static void accessRules(
            AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry rules) {
        String operator = Role.OPERATOR.name();
        String[] fleetReaders = {operator, Role.TECHNICIAN.name(), Role.CLIENT_MANAGER.name()};
        // Riders are USER accounts: the rider endpoints look up the trip_riders row with the user's id.
        String rider = Role.USER.name();
        rules.requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                .requestMatchers("/api/health", "/api/docs", "/api/docs/**", "/api/swagger-ui/**").permitAll()
                .requestMatchers("/api/auth/me").authenticated()
                .requestMatchers("/api/users", "/api/users/**").hasRole(Role.ADMIN.name())
                .requestMatchers(HttpMethod.GET, "/api/hubs", "/api/hubs/*").authenticated()
                .requestMatchers("/api/hubs", "/api/hubs/**").hasRole(operator)
                .requestMatchers(HttpMethod.GET, "/api/scooters/available").hasRole(rider)
                .requestMatchers("/api/bookings", "/api/bookings/**").hasRole(rider)
                .requestMatchers("/api/trips", "/api/trips/**").hasRole(rider)
                .requestMatchers("/api/wallet", "/api/wallet/**").hasRole(rider)
                .requestMatchers(HttpMethod.POST, "/api/maintenance-tickets").hasRole(operator)
                .requestMatchers(HttpMethod.GET, "/api/maintenance-tickets/open",
                        "/api/maintenance-tickets/technicians").hasRole(operator)
                .requestMatchers(HttpMethod.PATCH, "/api/maintenance-tickets/*/assignee").hasRole(operator)
                .requestMatchers(HttpMethod.GET, "/api/maintenance-tickets/assigned")
                        .hasRole(Role.TECHNICIAN.name())
                .requestMatchers(HttpMethod.PATCH, "/api/maintenance-tickets/*/start")
                        .hasRole(Role.TECHNICIAN.name())
                .requestMatchers(HttpMethod.POST, "/api/maintenance-tickets/*/close",
                        "/api/maintenance-tickets/*/damage/confirm", "/api/maintenance-tickets/*/damage/reject")
                        .hasRole(Role.TECHNICIAN.name())
                .requestMatchers("/api/rules", "/api/rules/**").hasRole(Role.CLIENT_MANAGER.name())
                .requestMatchers("/api/kpis", "/api/kpis/**").hasRole(Role.CLIENT_MANAGER.name())
                .requestMatchers("/api/billing").hasRole(Role.CLIENT_MANAGER.name())
                .requestMatchers("/api/billing/monthly").hasAnyRole(operator, Role.CLIENT_MANAGER.name())
                .requestMatchers("/api/pricing").hasRole(Role.ADMIN.name())
                .requestMatchers("/api/metrics/**").hasAnyRole(Role.CLIENT_MANAGER.name(), Role.ADMIN.name())
                .requestMatchers(HttpMethod.GET, "/api/scooters", "/api/scooters/**").hasAnyRole(fleetReaders)
                .requestMatchers("/api/scooters", "/api/scooters/**").hasRole(operator)
                // New endpoints need login until a rule above names their roles.
                .requestMatchers("/api/**").authenticated()
                .anyRequest().permitAll();
    }

    /**
     * Browsers cannot send headers with EventSource, so only the live stream also accepts
     * the token as the access_token query parameter.
     */
    static BearerTokenResolver tokenResolver() {
        DefaultBearerTokenResolver headerOnly = new DefaultBearerTokenResolver();
        DefaultBearerTokenResolver headerOrQuery = new DefaultBearerTokenResolver();
        headerOrQuery.setAllowUriQueryParameter(true);
        return request -> STREAM_PATH.equals(request.getRequestURI())
                ? headerOrQuery.resolve(request) : headerOnly.resolve(request);
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    static JwtAuthenticationConverter roleConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName(TokenService.ROLE_CLAIM);
        authorities.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    static void unauthorized(HttpServletRequest request, HttpServletResponse response,
            AuthenticationException exception) throws IOException {
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        problem(response, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized", AuthService.LOGIN_REQUIRED);
    }

    static void forbidden(HttpServletRequest request, HttpServletResponse response,
            AccessDeniedException exception) throws IOException {
        problem(response, HttpServletResponse.SC_FORBIDDEN, "Forbidden", ACCESS_DENIED);
    }

    private static void problem(HttpServletResponse response, int status, String title, String detail)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"" + title + "\",\"status\":" + status
                + ",\"detail\":\"" + detail + "\"}");
    }
}
