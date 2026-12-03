package com.rayvolt.backend.e2e;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;

final class E2eLogin {
    private E2eLogin() { }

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
}
