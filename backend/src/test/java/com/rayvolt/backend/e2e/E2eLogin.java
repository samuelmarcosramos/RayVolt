package com.rayvolt.backend.e2e;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.AriaRole;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.time.LocalDate;
import java.util.Locale;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/** Creates synthetic accounts and logs in through the real login page. */
final class E2eLogin {
    static final String PASSWORD = "E2e-pass-1";

    private E2eLogin() { }

    static String account(UserAccountRepository users, PasswordEncoder passwords, String email, Role role,
            LocalDate endDate) {
        return account(users, passwords, email, "E2E " + role.name().toLowerCase(Locale.ROOT), role, endDate);
    }

    static String account(UserAccountRepository users, PasswordEncoder passwords, String email, String name, Role role,
            LocalDate endDate) {
        users.findByEmail(email).ifPresent(users::delete);
        users.save(new UserAccount(name, email, passwords.encode(PASSWORD), role, endDate));
        return email;
    }

    /** Serves index.html for app routes, like nginx try_files does in production. */
    static void serveAppRoutes(Page page, int port) {
        String base = "http://localhost:" + port;
        page.route(url -> url.startsWith(base) && !url.startsWith(base + "/api/")
                        && !url.substring(base.length()).contains("."),
                route -> {
                    if (route.request().isNavigationRequest()) {
                        route.resume(new Route.ResumeOptions().setUrl(base + "/"));
                    } else {
                        route.resume();
                    }
                });
    }

    static void submit(Page page, int port, String email, String password) {
        serveAppRoutes(page, port);
        page.navigate("http://localhost:" + port + "/login");
        page.getByLabel("Email").fill(email);
        page.getByLabel("Password").fill(password);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log in").setExact(true)).click();
    }

    static void as(Page page, int port, Role role, UserAccountRepository users, PasswordEncoder passwords) {
        String email = account(users, passwords, role.name().toLowerCase(Locale.ROOT) + "@e2e.valdren.example",
                role, null);
        submit(page, port, email, PASSWORD);
        assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Log out"))).isVisible();
    }
}
