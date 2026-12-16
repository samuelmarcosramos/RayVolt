package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.MonthlyBilling;
import com.rayvolt.backend.service.BillingService;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.*;

@WebMvcTest(BillingController.class)
@com.rayvolt.backend.config.ImportApiSecurity
@Tag("PT-102")
class BillingControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean BillingService billing;
    @Test void operatorAndClientManagerReceiveExactlyTheSameMonthlyNumbers() throws Exception {
        when(billing.lastTwelveMonths()).thenReturn(List.of(new MonthlyBilling("2026-12", new BigDecimal("2.5"), new BigDecimal("0.25"))));
        String operator = mvc.perform(get("/api/billing/monthly").with(com.rayvolt.backend.support.TestTokens.operator()))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].month").value("2026-12"))
                .andExpect(jsonPath("$[0].kmRidden").value(2.5)).andExpect(jsonPath("$[0].amountOwed").value(0.25))
                .andReturn().getResponse().getContentAsString();
        String manager = mvc.perform(get("/api/billing/monthly").with(
                org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt()
                        .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_CLIENT_MANAGER"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(operator).as("Both roles use one billing calculation and identical response values").isEqualTo(manager);
        verify(billing, times(2)).lastTwelveMonths();
    }
}
