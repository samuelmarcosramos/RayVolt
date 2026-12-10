package com.rayvolt.backend.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

final class E2eSelect {
    private E2eSelect() { }

    static Locator dropdown(Page page, String label) {
        return page.getByRole(AriaRole.COMBOBOX, new Page.GetByRoleOptions().setName(label).setExact(true));
    }

    static void choose(Page page, String label, String option) {
        Locator dropdown = dropdown(page, label);
        assertThat(dropdown).hasJSProperty("tagName", "BUTTON");
        dropdown.click();
        page.getByRole(AriaRole.OPTION, new Page.GetByRoleOptions().setName(option)).click();
    }
}
