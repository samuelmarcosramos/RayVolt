package com.rayvolt.backend.controller;

import com.rayvolt.backend.config.ImportApiSecurity;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.model.Role;
import com.rayvolt.backend.model.UserAccount;
import com.rayvolt.backend.service.TokenService;
import com.rayvolt.backend.service.WorkerWalletService;
import java.math.BigDecimal;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(WalletController.class)
@ImportApiSecurity
@Import(TokenService.class)
@Tag("PT-56")
class WalletControllerTest {
    @Autowired MockMvc mvc;
    @Autowired TokenService tokens;
    @MockitoBean WorkerWalletService wallet;

    private String riderToken() {
        UserAccount user = new UserAccount("Worker", "worker@valdren.example", "hash", Role.USER, null);
        ReflectionTestUtils.setField(user, "id", 1L);
        return tokens.issue(user).value();
    }

    @Test
    void returnsWalletSummaryAndAcceptsSandboxCardAndTopUp() throws Exception {
        when(wallet.summary(1L)).thenReturn(new WorkerWalletService.WalletSummary(
                RiderCategory.WORKER, false, null, null, new BigDecimal("0.00"), BigDecimal.ZERO));
        when(wallet.linkCard(1L, "4242424242424242", "12/29", "123"))
                .thenReturn(new WorkerWalletService.WalletSummary(
                        RiderCategory.WORKER, true, "sbx_tok_123", "4242", new BigDecimal("0.00"), BigDecimal.ZERO));
        when(wallet.topUp(1L, new BigDecimal("25.00")))
                .thenReturn(new WorkerWalletService.WalletSummary(
                        RiderCategory.WORKER, true, "sbx_tok_123", "4242", new BigDecimal("25.00"), BigDecimal.ZERO));

        mvc.perform(get("/api/wallet").header("Authorization", "Bearer " + riderToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("WORKER"))
                .andExpect(jsonPath("$.hasCard").value(false));

        mvc.perform(post("/api/wallet/card")
                        .header("Authorization", "Bearer " + riderToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cardNumber\":\"4242424242424242\",\"expiry\":\"12/29\",\"cvc\":\"123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cardToken").value("sbx_tok_123"));

        mvc.perform(post("/api/wallet/top-up")
                        .header("Authorization", "Bearer " + riderToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":25.00}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableBalance").value(25.00));
    }
}
