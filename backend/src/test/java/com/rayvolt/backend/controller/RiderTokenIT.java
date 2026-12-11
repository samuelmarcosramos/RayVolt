package com.rayvolt.backend.controller;

import com.jayway.jsonpath.JsonPath;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.TripRider;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.repository.DepositAccountRepository;
import com.rayvolt.backend.repository.TripRiderRepository;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import static org.assertj.core.api.Assertions.assertThat;

/** The login token must identify the rider on the rider endpoints (users.id = trip_riders.id). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Tag("PT-9")
class RiderTokenIT {
    private static final String EMAIL = "rider-token@valdren.example";
    private static final String PASSWORD = "Rider-pass-1";

    @LocalServerPort private int port;
    @Autowired private UserAccountRepository users;
    @Autowired private TripRiderRepository riders;
    @Autowired private DepositAccountRepository deposits;
    @Autowired private PasswordEncoder passwords;
    private final HttpClient client = HttpClient.newHttpClient();
    private static final String ADMIN_EMAIL = "admin-token@valdren.example";
    private static final String CREATED_EMAIL = "created-rider@valdren.example";
    private static final String OPERATOR_EMAIL = "operator-token@valdren.example";
    private Long userId;

    @AfterEach
    void removeAccounts() {
        for (String email : new String[] {EMAIL, ADMIN_EMAIL, CREATED_EMAIL, OPERATOR_EMAIL}) {
            users.findByEmail(email).ifPresent(user -> {
                deposits.deleteById(user.getId());
                riders.findById(user.getId()).ifPresent(riders::delete);
                users.delete(user);
            });
        }
    }

    @Test
    void loggedInUserFindsAvailableScootersWithTheirToken() throws Exception {
        userId = users.save(new UserAccount("Rita Rider", EMAIL, passwords.encode(PASSWORD), Role.USER, null)).getId();
        riders.save(new TripRider(userId, RiderCategory.WORKER, true, null));

        HttpResponse<String> login = send(HttpRequest.newBuilder(uri("/api/auth/login"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"email\":\"" + EMAIL + "\",\"password\":\"" + PASSWORD + "\"}")));
        assertThat(login.statusCode()).as("Login status").isEqualTo(200);
        String token = JsonPath.read(login.body(), "$.token");

        HttpResponse<String> available = send(HttpRequest.newBuilder(uri("/api/scooters/available"))
                .header("Authorization", "Bearer " + token).GET());

        assertThat(available.statusCode()).as("Available scooters status for a logged-in rider").isEqualTo(200);
    }

    @Test
    @Tag("PT-10")
    void userCreatedByAnAdminCanLogInAndFindAvailableScooters() throws Exception {
        users.save(new UserAccount("Ada Admin", ADMIN_EMAIL, passwords.encode(PASSWORD), Role.ADMIN, null));
        String adminToken = token(ADMIN_EMAIL);

        HttpResponse<String> created = send(HttpRequest.newBuilder(uri("/api/users"))
                .header("Content-Type", "application/json").header("Authorization", "Bearer " + adminToken)
                .POST(HttpRequest.BodyPublishers.ofString("{\"name\":\"Carl Contractor\",\"email\":\"" + CREATED_EMAIL
                        + "\",\"password\":\"" + PASSWORD + "\",\"role\":\"USER\",\"endDate\":\"2099-12-31\","
                        + "\"riderCategory\":\"CONTRACTOR\"}")));
        assertThat(created.statusCode()).as("Create account status").isEqualTo(201);

        HttpResponse<String> available = send(HttpRequest.newBuilder(uri("/api/scooters/available"))
                .header("Authorization", "Bearer " + token(CREATED_EMAIL)).GET());

        assertThat(available.statusCode()).as("Available scooters status for the created rider").isEqualTo(200);
    }

    @Test
    @Tag("PT-24")
    void operatorIsNotARiderAndGets403OnAvailableScooters() throws Exception {
        users.save(new UserAccount("Otto Operator", OPERATOR_EMAIL, passwords.encode(PASSWORD), Role.OPERATOR, null));

        HttpResponse<String> available = send(HttpRequest.newBuilder(uri("/api/scooters/available"))
                .header("Authorization", "Bearer " + token(OPERATOR_EMAIL)).GET());

        assertThat(available.statusCode()).as("Available scooters status for an operator").isEqualTo(403);
    }

    private String token(String email) throws Exception {
        HttpResponse<String> login = send(HttpRequest.newBuilder(uri("/api/auth/login"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}")));
        assertThat(login.statusCode()).as("Login status for " + email).isEqualTo(200);
        return JsonPath.read(login.body(), "$.token");
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
