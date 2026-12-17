package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.ClientBilling;
import com.rayvolt.backend.service.BillingService;
import com.rayvolt.backend.errors.BadRequestException;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(BillingController.class)
@com.rayvolt.backend.config.ImportApiSecurity
@Tag("PT-100")
class ClientBillingControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean BillingService billing;
    private org.springframework.test.web.servlet.request.RequestPostProcessor manager() {
        return jwt().authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_CLIENT_MANAGER"));
    }
    @Test void managerGetsCurrentAndSelectedMonthWithBreakdowns() throws Exception {
        var row=new ClientBilling.Breakdown("1","Main Gate",new BigDecimal("2.5"),new BigDecimal("0.25"));
        var report=new ClientBilling("2026-12",row.kmRidden(),row.amountOwed(),List.of(row),List.of(row),List.of(row));
        when(billing.detail(null)).thenReturn(report); when(billing.detail("2026-12")).thenReturn(report);
        for(String path:List.of("/api/billing","/api/billing?month=2026-12")) {
            mvc.perform(get(path).with(manager())).andExpect(status().isOk())
                .andExpect(jsonPath("$.month").value("2026-12")).andExpect(jsonPath("$.kmRidden").value(2.5))
                .andExpect(jsonPath("$.amountOwed").value(0.25)).andExpect(jsonPath("$.byHub[0].label").value("Main Gate"))
                .andExpect(jsonPath("$.byRole[0].amountOwed").value(0.25)).andExpect(jsonPath("$.byScooterType[0].kmRidden").value(2.5));
        }
    }
    @Test void invalidMonthReturnsProblemDetails() throws Exception {
        when(billing.detail("bad")).thenThrow(new BadRequestException("Choose a month in YYYY-MM format."));
        mvc.perform(get("/api/billing?month=bad").with(manager())).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Choose a month in YYYY-MM format."));
    }
}
