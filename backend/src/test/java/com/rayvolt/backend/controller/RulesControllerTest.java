package com.rayvolt.backend.controller;

import com.rayvolt.backend.RulesFixture;
import com.rayvolt.backend.service.TripRulesService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import java.util.List;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@com.rayvolt.backend.config.ImportApiSecurity
@WebMvcTest(RulesController.class)
@Tag("PT-52")
class RulesControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean TripRulesService rules;
    private static final String VALID = """
            {"minimumBattery":10,"graceMinutes":5,"overtimeRate":0.50,"noHubFee":5,
             "damageFee":0,"speedingFee":2,"depositAmount":20}
            """;

    @Test void readsCurrentValues() throws Exception {
        when(rules.current()).thenReturn(RulesFixture.defaults());
        mvc.perform(manager(get("/api/rules"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.values.minimumBattery").value(10))
                .andExpect(jsonPath("$.values.graceMinutes").value(5))
                .andExpect(jsonPath("$.values.overtimeRate").value(0.5))
                .andExpect(jsonPath("$.values.noHubFee").value(5))
                .andExpect(jsonPath("$.values.damageFee").value(0))
                .andExpect(jsonPath("$.values.speedingFee").value(2))
                .andExpect(jsonPath("$.values.depositAmount").value(20));
    }

    @Test void savesUsingTheAuthenticatedManagerAndIgnoresSpoofedAuditFields() throws Exception {
        when(rules.update(any(), eq("synthetic-manager"))).thenReturn(RulesFixture.defaults());
        mvc.perform(manager(put("/api/rules")).contentType("application/json")
                        .content(VALID.replace("20}", "20,\"changedBy\":\"spoofed\",\"changedAt\":\"2000-01-01T00:00:00Z\"}")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.changedBy").value("synthetic-manager"));
        var captured = org.mockito.ArgumentCaptor.forClass(com.rayvolt.backend.model.RuleValues.class);
        verify(rules).update(captured.capture(), eq("synthetic-manager"));
        org.assertj.core.api.Assertions.assertThat(captured.getValue()).usingRecursiveComparison()
                .withComparatorForType(java.math.BigDecimal::compareTo, java.math.BigDecimal.class)
                .isEqualTo(RulesFixture.defaults().getValues());
    }

    @Test void requiresAuthenticationAndManagerRoleForWritesAndHistory() throws Exception {
        mvc.perform(put("/api/rules").contentType("application/json").content(VALID)).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/rules").with(com.rayvolt.backend.support.TestTokens.rider("1")).contentType("application/json").content(VALID)).andExpect(status().isForbidden());
        mvc.perform(get("/api/rules/history")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/rules/history").with(com.rayvolt.backend.support.TestTokens.rider("1"))).andExpect(status().isForbidden());
        verifyNoInteractions(rules);
    }

    @ParameterizedTest @ValueSource(strings = {"{}", "null", "{", "{\"minimumBattery\":101}", "{\"minimumBattery\":-1}",
            "{\"minimumBattery\":10,\"graceMinutes\":-1}"})
    void malformedOrMissingFieldsNeverReachTheService(String body) throws Exception {
        mvc.perform(manager(put("/api/rules")).contentType("application/json").content(body)).andExpect(status().isBadRequest());
        verifyNoInteractions(rules);
    }

    @Test void returnsAllHistoryToManagers() throws Exception {
        when(rules.history()).thenReturn(List.of(RulesFixture.defaults()));
        mvc.perform(manager(get("/api/rules/history"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].changedBy").value("synthetic-manager"))
                .andExpect(jsonPath("$[0].changedAt").value("2026-11-25T10:00:00Z"));
    }

    @Test void currentSavedAndHistoricalRulesKeepTheAuditIdAndExposeTheServerDisplayName() throws Exception {
        var revision = new com.rayvolt.backend.model.TripRules(RulesFixture.defaults().getValues(), "42",
                java.time.Instant.parse("2026-11-25T10:00:00Z"));
        when(rules.current()).thenReturn(revision);
        when(rules.history()).thenReturn(List.of(revision));
        when(rules.update(any(), eq("synthetic-manager"))).thenReturn(revision);
        when(rules.authorNames(List.of(revision))).thenReturn(java.util.Map.of("42", "Demo manager"));
        mvc.perform(manager(get("/api/rules"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.changedBy").value("42"))
                .andExpect(jsonPath("$.changedByName").value("Demo manager"));
        mvc.perform(manager(put("/api/rules")).contentType("application/json")
                .content(VALID.replace("20}", "20,\"changedByName\":\"Spoofed name\"}")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.changedBy").value("42"))
                .andExpect(jsonPath("$.changedByName").value("Demo manager"));
        mvc.perform(manager(get("/api/rules/history"))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].changedBy").value("42"))
                .andExpect(jsonPath("$[0].changedByName").value("Demo manager"))
                .andExpect(jsonPath("$[0].changedAt").value("2026-11-25T10:00:00Z"));
    }

    private MockHttpServletRequestBuilder manager(MockHttpServletRequestBuilder request) {
        return request.with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(token -> token.subject("synthetic-manager"))
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_CLIENT_MANAGER")));
    }
}
