package com.rayvolt.backend.controller;

import com.rayvolt.backend.service.WorkerWalletService;
import com.rayvolt.backend.config.SecurityConfig;
import com.rayvolt.backend.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@SecurityRequirement(name = "bearer")
@Tag(name = "wallet")
@ApiResponse(responseCode = "401", description = AuthService.LOGIN_REQUIRED)
public class WalletController {
    private static final String NOT_A_WORKER = SecurityConfig.ACCESS_DENIED + "\nRider account not found\n"
            + "Only workers can link a company card and top up balance";
    private final WorkerWalletService wallet;

    public WalletController(WorkerWalletService wallet) {
        this.wallet = wallet;
    }

    @GetMapping
    @Operation(summary = "Read the worker's wallet", description = "Workers (USER with the WORKER category) only. "
            + "Shows whether a company card is linked (masked: token and last 4 digits), the sandbox balance and any "
            + "pending penalty charge in EUR.")
    @ApiResponse(responseCode = "200", description = "The wallet")
    @ApiResponse(responseCode = "403", description = NOT_A_WORKER)
    public WalletSummary get(Authentication auth) {
        return wallet.summary(Long.valueOf(auth.getName()));
    }

    @PostMapping("/card")
    @Operation(summary = "Link a company card", description = "Workers only. The sandbox tokenizes the card; only the "
            + "token and the last 4 digits are stored. Only sandbox Visa test cards (16 digits, starting with 4, "
            + "expiry MM/YY not in the past, CVC of 3 or 4 digits) are accepted.")
    @ApiResponse(responseCode = "200", description = "The wallet with the linked card")
    @ApiResponse(responseCode = "400", description = "Card number is required\nEnter a 16-digit sandbox card number\nExpiry date is required\n"
            + "Expiry date must be in MM/YY format\nCard is expired\nSecurity code must be 3 or 4 digits\n"
            + "Card number failed validation\nCard was refused by the payment sandbox\n"
            + "Only sandbox Visa test cards (starting with 4) are accepted")
    @ApiResponse(responseCode = "403", description = NOT_A_WORKER)
    public WalletSummary linkCard(Authentication auth, @RequestBody LinkCardRequest body) {
        return wallet.linkCard(Long.valueOf(auth.getName()), body.cardNumber(), body.expiry(), body.cvc());
    }

    @PostMapping("/top-up")
    @Operation(summary = "Top up the sandbox balance", description = "Workers only, with a linked card. The amount is "
            + "more than 0, at most 500.00 EUR, with at most two decimals. A pending penalty charge is paid first.")
    @ApiResponse(responseCode = "200", description = "The wallet with the new balance")
    @ApiResponse(responseCode = "400", description = "Top-up amount must be greater than 0\n"
            + "Top-up amount can have at most 2 decimal places\nTop-up amount cannot exceed 500.00 EUR")
    @ApiResponse(responseCode = "403", description = NOT_A_WORKER)
    @ApiResponse(responseCode = "409", description = "Link a company card before topping up")
    public WalletSummary topUp(Authentication auth, @RequestBody TopUpRequest body) {
        return wallet.topUp(Long.valueOf(auth.getName()), body.amount());
    }

    @Schema(description = "A sandbox Visa test card: 16 digits, expiry MM/YY and a 3 or 4 digit security code", example = """
            {"cardNumber": "4242424242424242", "expiry": "12/28", "cvc": "123"}""")
    public record LinkCardRequest(String cardNumber, String expiry, String cvc) { }
    @Schema(description = "Amount to add in EUR, more than 0 and at most 500.00", example = """
            {"amount": 20.00}""")
    public record TopUpRequest(BigDecimal amount) { }
}
