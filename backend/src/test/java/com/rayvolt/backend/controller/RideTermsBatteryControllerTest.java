package com.rayvolt.backend.controller;

import com.rayvolt.backend.RulesFixture;
import com.rayvolt.backend.config.ImportApiSecurity;
import com.rayvolt.backend.model.*;
import com.rayvolt.backend.service.RiderPolicyService;
import com.rayvolt.backend.service.TripRulesService;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static com.rayvolt.backend.support.TestTokens.rider;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ImportApiSecurity
@WebMvcTest(RideTermsController.class)
@Tag("PT-52")
class RideTermsBatteryControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean RiderPolicyService policies;
    @MockitoBean TripRulesService rules;

    @ParameterizedTest
    @ValueSource(ints = {0, 30, 100})
    void includesTheConfiguredBatteryMinimumAtBothBoundaries(int minimum) throws Exception {
        var defaults = RulesFixture.defaults().getValues();
        when(rules.current()).thenReturn(new TripRules(
                new RuleValues(minimum, defaults.graceMinutes(), defaults.overtimeRate(), defaults.noHubFee(),
                        defaults.damageFee(), defaults.speedingFee(), defaults.depositAmount()), "manager", Instant.EPOCH));
        when(policies.forRider(7L)).thenReturn(new TripPolicy(RiderCategory.WORKER,
                LocalTime.MIN, LocalTime.MIN, "Europe/Lisbon", 45, Set.of("Standard")));
        mvc.perform(get("/api/trips/terms").with(rider("7"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.minimumBattery").value(minimum));
    }
}
