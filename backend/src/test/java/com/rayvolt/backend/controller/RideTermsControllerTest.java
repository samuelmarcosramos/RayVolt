package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.ImportApiSecurity;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.model.TripPolicy;
import com.rayvolt.backend.service.TripRulesService;
import com.rayvolt.backend.service.RiderPolicyService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.Set;

import static com.rayvolt.backend.support.TestTokens.rider;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ImportApiSecurity
@WebMvcTest(RideTermsController.class)
@Tag("PT-16") @Tag("PT-17")
class RideTermsControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean RiderPolicyService policies;
    @MockitoBean TripRulesService rules;

    @org.junit.jupiter.api.BeforeEach void configuredRules() {
        var defaults = com.rayvolt.backend.RulesFixture.defaults().getValues();
        when(rules.current()).thenReturn(new com.rayvolt.backend.model.TripRules(
                new com.rayvolt.backend.model.RuleValues(10, 5, new BigDecimal("0.75"), defaults.noHubFee(),
                defaults.damageFee(), defaults.speedingFee(), new BigDecimal("25.00")), "manager", java.time.Instant.EPOCH));
    }

    @ParameterizedTest
    @EnumSource(value = RiderCategory.class, names = {"CONTRACTOR", "VISITOR"})
    void returnsTheAuthenticatedRidersDepositAndPolicyTerms(RiderCategory category) throws Exception {
        when(policies.forRider(7L)).thenReturn(policy(category));

        mvc.perform(get("/api/trips/terms").with(rider("7")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.depositRequired").value(true))
                .andExpect(jsonPath("$.depositAmount").value(25.00))
                .andExpect(jsonPath("$.maxMinutes").value(45))
                .andExpect(jsonPath("$.graceMinutes").value(5))
                .andExpect(jsonPath("$.overtimeRate").value(0.75))
                .andExpect(jsonPath("$.noHubFee").value(5.00));
        verify(policies).forRider(7L);
        verify(rules).current();
    }

    @ParameterizedTest
    @EnumSource(value = RiderCategory.class, names = {"WORKER", "SECURITY_GUARD"})
    void returnsZeroDepositForCategoriesThatDoNotRequireIt(RiderCategory category) throws Exception {
        when(policies.forRider(7L)).thenReturn(policy(category));

        mvc.perform(get("/api/trips/terms").with(rider("7")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.depositRequired").value(false))
                .andExpect(jsonPath("$.depositAmount").value(0))
                .andExpect(jsonPath("$.maxMinutes").value(45))
                .andExpect(jsonPath("$.overtimeRate").value(0.75));
        verify(rules).current();
    }

    @Test
    void requiresLoginBeforeReadingTerms() throws Exception {
        mvc.perform(get("/api/trips/terms")).andExpect(status().isUnauthorized());
        verifyNoInteractions(policies, rules);
    }

    private TripPolicy policy(RiderCategory category) {
        return new TripPolicy(category, LocalTime.MIN, LocalTime.MIN, "Europe/Lisbon",
                10, 45, new BigDecimal("0.75"), Set.of("Standard"));
    }
}
