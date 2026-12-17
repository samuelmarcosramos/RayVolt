package com.rayvolt.backend.config;

import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.service.*;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import java.util.*;
import java.util.stream.Stream;
import static com.rayvolt.backend.model.Role.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/** Every endpoint against every role and against no login, with real signed tokens. */
@WebMvcTest
@ImportApiSecurity
@Import(TokenService.class)
@Tag("PT-24")
class AccessRulesTest {
    private static final Set<Role> ALL = EnumSet.allOf(Role.class);
    private static final Set<Role> RIDERS = EnumSet.of(USER);
    private static final Set<Role> FLEET_READERS = EnumSet.of(OPERATOR, TECHNICIAN, CLIENT_MANAGER);
    private static final Set<Role> OPERATORS = EnumSet.of(OPERATOR);
    private static final Set<Role> TECHNICIANS = EnumSet.of(TECHNICIAN);
    private static final Set<Role> ADMINS = EnumSet.of(ADMIN);
    private static final Set<Role> METRICS_READERS = EnumSet.of(CLIENT_MANAGER, ADMIN);

    @Autowired MockMvc mvc;
    @Autowired TokenService tokens;
    @MockitoBean AuthService auth;
    @MockitoBean UserService users;
    @MockitoBean HubService hubs;
    @MockitoBean FleetService fleet;
    @MockitoBean TripService trips;
    @MockitoBean TripEndService tripEnds;
    @MockitoBean SseService sse;
    @MockitoBean RiderPolicyService riderPolicies;
    @MockitoBean PaymentGateway payments;
    @MockitoBean TripRulesService rules;
    @MockitoBean CategoryRulesService categoryRules;
    @MockitoBean SpeedZoneService speedZones;
    @MockitoBean BookingService bookings;
    @MockitoBean TripStartService tripStarts;
    @MockitoBean TripReadService tripReads;
    @MockitoBean MaintenanceTicketService tickets;
    @MockitoBean TechMetricsService techMetrics;
    @MockitoBean WorkerWalletService wallet;
    @MockitoBean BusinessKpiService businessKpis;
    @MockitoBean ClientPricingService pricing;
    @MockitoBean BillingService billing;

    record Endpoint(HttpMethod method, String path, Set<Role> roles) {
        @Override public String toString() { return method + " " + path; }
    }

    static List<Endpoint> endpoints() {
        return List.of(
                new Endpoint(HttpMethod.GET, "/api/auth/me", ALL),
                new Endpoint(HttpMethod.GET, "/api/users", ADMINS),
                new Endpoint(HttpMethod.POST, "/api/users", ADMINS),
                new Endpoint(HttpMethod.PUT, "/api/users/1/role", ADMINS),
                new Endpoint(HttpMethod.GET, "/api/hubs", ALL),
                new Endpoint(HttpMethod.GET, "/api/hubs/1", ALL),
                new Endpoint(HttpMethod.POST, "/api/hubs", OPERATORS),
                new Endpoint(HttpMethod.PUT, "/api/hubs/1", OPERATORS),
                new Endpoint(HttpMethod.GET, "/api/scooters/available?hubId=1", RIDERS),
                new Endpoint(HttpMethod.POST, "/api/trips/1/end", RIDERS),
                new Endpoint(HttpMethod.POST, "/api/trips", RIDERS),
                new Endpoint(HttpMethod.GET, "/api/trips", RIDERS),
                new Endpoint(HttpMethod.GET, "/api/trips/1", RIDERS),
                new Endpoint(HttpMethod.GET, "/api/trips/current", RIDERS),
                new Endpoint(HttpMethod.GET, "/api/trips/terms", RIDERS),
                new Endpoint(HttpMethod.GET, "/api/wallet", RIDERS),
                new Endpoint(HttpMethod.POST, "/api/wallet/card", RIDERS),
                new Endpoint(HttpMethod.POST, "/api/wallet/top-up", RIDERS),
                new Endpoint(HttpMethod.GET, "/api/bookings/current", RIDERS),
                new Endpoint(HttpMethod.POST, "/api/bookings", RIDERS),
                new Endpoint(HttpMethod.DELETE, "/api/bookings/1", RIDERS),
                new Endpoint(HttpMethod.POST, "/api/maintenance-tickets", OPERATORS),
                new Endpoint(HttpMethod.GET, "/api/maintenance-tickets/open", OPERATORS),
                new Endpoint(HttpMethod.GET, "/api/maintenance-tickets/technicians", OPERATORS),
                new Endpoint(HttpMethod.PATCH, "/api/maintenance-tickets/1/assignee", OPERATORS),
                new Endpoint(HttpMethod.GET, "/api/maintenance-tickets/assigned", TECHNICIANS),
                new Endpoint(HttpMethod.PATCH, "/api/maintenance-tickets/1/start", TECHNICIANS),
                new Endpoint(HttpMethod.POST, "/api/maintenance-tickets/1/close", TECHNICIANS),
                new Endpoint(HttpMethod.POST, "/api/maintenance-tickets/1/damage/confirm", TECHNICIANS),
                new Endpoint(HttpMethod.POST, "/api/maintenance-tickets/1/damage/reject", TECHNICIANS),
                new Endpoint(HttpMethod.GET, "/api/rules", EnumSet.of(CLIENT_MANAGER)),
                new Endpoint(HttpMethod.GET, "/api/rules/history", EnumSet.of(CLIENT_MANAGER)),
                new Endpoint(HttpMethod.PUT, "/api/rules", EnumSet.of(CLIENT_MANAGER)),
                new Endpoint(HttpMethod.GET, "/api/rules/categories", EnumSet.of(CLIENT_MANAGER)),
                new Endpoint(HttpMethod.PUT, "/api/rules/categories/WORKER/max-minutes", EnumSet.of(CLIENT_MANAGER)),
                new Endpoint(HttpMethod.PUT, "/api/rules/categories/WORKER/hours", EnumSet.of(CLIENT_MANAGER)),
                new Endpoint(HttpMethod.GET, "/api/rules/zones", EnumSet.of(CLIENT_MANAGER)),
                new Endpoint(HttpMethod.PUT, "/api/rules/zones/1/speed-limit", EnumSet.of(CLIENT_MANAGER)),
                new Endpoint(HttpMethod.PUT, "/api/rules/categories/WORKER/types", EnumSet.of(CLIENT_MANAGER)),
                new Endpoint(HttpMethod.GET, "/api/kpis?period=7d", EnumSet.of(CLIENT_MANAGER)),
                new Endpoint(HttpMethod.GET, "/api/metrics/tech", METRICS_READERS),
                new Endpoint(HttpMethod.GET, "/api/billing?month=2026-12", EnumSet.of(CLIENT_MANAGER)),
                new Endpoint(HttpMethod.GET, "/api/billing/monthly", EnumSet.of(OPERATOR, CLIENT_MANAGER)),
                new Endpoint(HttpMethod.GET, "/api/pricing", ADMINS),
                new Endpoint(HttpMethod.PUT, "/api/pricing", ADMINS),
                new Endpoint(HttpMethod.GET, "/api/scooters", FLEET_READERS),
                new Endpoint(HttpMethod.GET, "/api/scooters/1", FLEET_READERS),
                new Endpoint(HttpMethod.GET, "/api/scooters/state", FLEET_READERS),
                new Endpoint(HttpMethod.GET, "/api/scooters/1/state", FLEET_READERS),
                new Endpoint(HttpMethod.GET, "/api/scooters/1/state-history", FLEET_READERS),
                new Endpoint(HttpMethod.POST, "/api/scooters", OPERATORS),
                new Endpoint(HttpMethod.PUT, "/api/scooters/1", OPERATORS),
                new Endpoint(HttpMethod.DELETE, "/api/scooters/1", OPERATORS),
                new Endpoint(HttpMethod.PATCH, "/api/scooters/1/state", OPERATORS));
    }

    static Stream<Arguments> everyEndpointAndRole() {
        return endpoints().stream().flatMap(endpoint -> ALL.stream().map(role -> Arguments.of(endpoint, role)));
    }

    private String tokenFor(Role role) {
        UserAccount user = new UserAccount("Test " + role, role.name().toLowerCase() + "@test.valdren.example",
                "hash", role, null);
        ReflectionTestUtils.setField(user, "id", 1L);
        return tokens.issue(user).value();
    }

    private MockHttpServletRequestBuilder call(Endpoint endpoint) {
        return request(endpoint.method(), endpoint.path()).contentType(MediaType.APPLICATION_JSON).content("{}");
    }

    @ParameterizedTest(name = "{0} as {1}")
    @MethodSource("everyEndpointAndRole")
    void onlyTheListedRolesGetPastSecurity(Endpoint endpoint, Role role) throws Exception {
        int status = mvc.perform(call(endpoint).header("Authorization", "Bearer " + tokenFor(role)))
                .andReturn().getResponse().getStatus();
        if (endpoint.roles().contains(role)) {
            assertThat(status).as(endpoint + " is allowed for " + role).isNotIn(401, 403);
        } else {
            assertThat(status).as(endpoint + " is forbidden for " + role).isEqualTo(403);
        }
    }

    @ParameterizedTest(name = "{0} without login")
    @MethodSource("endpoints")
    void everyProtectedEndpointNeedsLogin(Endpoint endpoint) throws Exception {
        assertThat(mvc.perform(call(endpoint)).andReturn().getResponse().getStatus())
                .as(endpoint + " without login").isEqualTo(401);
    }

    static Stream<Arguments> publicEndpoints() {
        return Stream.of(Arguments.of(HttpMethod.POST, "/api/auth/login"), Arguments.of(HttpMethod.GET, "/api/health"));
    }

    @ParameterizedTest(name = "{0} {1} is public")
    @MethodSource("publicEndpoints")
    void loginAndHealthAreReachableWithoutLogin(HttpMethod method, String path) throws Exception {
        assertThat(mvc.perform(request(method, path).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andReturn().getResponse().getStatus()).isNotIn(401, 403);
    }

    @ParameterizedTest(name = "user cannot {0}")
    @MethodSource("writesAUserMustNotMake")
    void aUserCannotCreateOrChangeScootersOrHubs(Endpoint endpoint) throws Exception {
        assertThat(mvc.perform(call(endpoint).header("Authorization", "Bearer " + tokenFor(USER)))
                .andReturn().getResponse().getStatus()).isEqualTo(403);
    }

    static Stream<Endpoint> writesAUserMustNotMake() {
        return endpoints().stream().filter(endpoint -> endpoint.method() != HttpMethod.GET
                && (endpoint.path().startsWith("/api/scooters") || endpoint.path().startsWith("/api/hubs")));
    }

    @ParameterizedTest(name = "unmapped {0} needs login")
    @MethodSource("unmappedPaths")
    void newEndpointsNeedLoginByDefault(String path) throws Exception {
        assertThat(mvc.perform(request(HttpMethod.GET, path)).andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    static Stream<String> unmappedPaths() {
        return Stream.of("/api/tickets", "/api/rules", "/api/reports");
    }
}
