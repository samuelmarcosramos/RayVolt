package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.ClientPricing;
import com.rayvolt.backend.service.ClientPricingService;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@com.rayvolt.backend.config.ImportApiSecurity
@WebMvcTest(ClientPricingController.class)
@Tag("PT-101")
class ClientPricingControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean ClientPricingService service;
    @Test void readsTheDefaultAndSavesWithAuthenticatedAuthor() throws Exception {
        var price = new ClientPricing(new BigDecimal("0.10"), Instant.EPOCH, "system");
        when(service.current()).thenReturn(price);
        mvc.perform(admin(get("/api/pricing"))).andExpect(status().isOk()).andExpect(jsonPath("$.pricePerKm").value(0.10));
        when(service.update(new BigDecimal("0.20"), "synthetic-admin")).thenReturn(
                new ClientPricing(new BigDecimal("0.20"), Instant.EPOCH, "synthetic-admin"));
        mvc.perform(admin(put("/api/pricing")).contentType("application/json")
                .content("{\"pricePerKm\":0.20,\"changedBy\":\"spoofed\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.pricePerKm").value(0.20))
                .andExpect(jsonPath("$.changedBy").value("synthetic-admin"));
        verify(service).update(new BigDecimal("0.20"), "synthetic-admin");
    }
    @ParameterizedTest @ValueSource(strings = {"{}", "null", "{", "{\"pricePerKm\":null}", "{\"pricePerKm\":0}",
            "{\"pricePerKm\":-0.01}", "{\"pricePerKm\":0.001}", "{\"pricePerKm\":10000000000}"})
    void invalidRequestsNeverReachTheService(String body) throws Exception {
        mvc.perform(admin(put("/api/pricing")).contentType("application/json").content(body)).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
    private MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder request) {
        return request.with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(token -> token.subject("synthetic-admin"))
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN")));
    }
}
