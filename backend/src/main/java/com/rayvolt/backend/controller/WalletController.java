package com.rayvolt.backend.controller;

import com.rayvolt.backend.service.WorkerWalletService;
import com.rayvolt.backend.service.WorkerWalletService.WalletSummary;
import java.math.BigDecimal;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/wallet")
public class WalletController {
    private final WorkerWalletService wallet;

    public WalletController(WorkerWalletService wallet) {
        this.wallet = wallet;
    }

    @GetMapping
    public WalletSummary get(Authentication auth) {
        return wallet.summary(Long.valueOf(auth.getName()));
    }

    @PostMapping("/card")
    public WalletSummary linkCard(Authentication auth, @RequestBody LinkCardRequest body) {
        return wallet.linkCard(Long.valueOf(auth.getName()), body.cardNumber(), body.expiry(), body.cvc());
    }

    @PostMapping("/top-up")
    public WalletSummary topUp(Authentication auth, @RequestBody TopUpRequest body) {
        return wallet.topUp(Long.valueOf(auth.getName()), body.amount());
    }

    public record LinkCardRequest(String cardNumber, String expiry, String cvc) { }
    public record TopUpRequest(BigDecimal amount) { }
}
