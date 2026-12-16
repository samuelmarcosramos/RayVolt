package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.BadRequestException;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Simulated payment sandbox: validates test cards, rejects refused test cards,
 * and returns a non-reversible sandbox token without ever persisting PAN/CVC.
 */
@Component
public class SandboxCardClient {
    private static final DateTimeFormatter EXPIRY_FORMAT = DateTimeFormatter.ofPattern("MM/yy");

    public TokenizedCard tokenize(String rawCardNumber, String expiry, String cvc, YearMonth currentMonth) {
        if (rawCardNumber == null || rawCardNumber.isBlank()) {
            throw new BadRequestException("Card number is required");
        }
        String digits = rawCardNumber.replaceAll("[\\s-]+", "");
        if (!digits.matches("\\d{16}")) {
            throw new BadRequestException("Enter a 16-digit sandbox card number");
        }
        if (expiry == null || expiry.isBlank()) {
            throw new BadRequestException("Expiry date is required");
        }
        YearMonth expMonth;
        try {
            expMonth = YearMonth.parse(expiry.trim(), EXPIRY_FORMAT);
        } catch (DateTimeParseException ex) {
            throw new BadRequestException("Expiry date must be in MM/YY format");
        }
        if (expMonth.isBefore(currentMonth)) {
            throw new BadRequestException("Card is expired");
        }
        if (cvc == null || !cvc.trim().matches("\\d{3,4}")) {
            throw new BadRequestException("Security code must be 3 or 4 digits");
        }
        if (!passesLuhn(digits)) {
            throw new BadRequestException("Card number failed validation");
        }
        // Sandbox refused test cards (e.g. Stripe-style declined test card 4000000000000002 or prefix 5000)
        if ("4000000000000002".equals(digits) || digits.startsWith("5000")) {
            throw new BadRequestException("Card was refused by the payment sandbox");
        }
        if (!digits.startsWith("4")) {
            throw new BadRequestException("Only sandbox Visa test cards (starting with 4) are accepted");
        }
        String token = "sbx_tok_" + UUID.randomUUID().toString().replace("-", "");
        String last4 = digits.substring(digits.length() - 4);
        return new TokenizedCard(token, last4);
    }

    private boolean passesLuhn(String digits) {
        int sum = 0;
        boolean alternate = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int n = digits.charAt(i) - '0';
            if (alternate) {
                n *= 2;
                if (n > 9) n -= 9;
            }
            sum += n;
            alternate = !alternate;
        }
        return sum % 10 == 0;
    }

    public record TokenizedCard(String token, String last4) { }
}