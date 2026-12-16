package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.ClientPricing;
import com.rayvolt.backend.service.ClientPricingService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.security.Principal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/pricing")
public class ClientPricingController {
    private final ClientPricingService service;
    public ClientPricingController(ClientPricingService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "Read the client price per km", description = "ADMIN only. Default 0.10 EUR. "
            + "This is the amount charged to Valdren, separate from rider penalties and deposits.")
    public ClientPricing current() { return service.current(); }

    @PutMapping
    @Operation(summary = "Set the client price per km", description = "ADMIN only. Positive EUR amount, "
            + "at most two decimal places and 9999999999.99. Returns 400 for invalid input. "
            + "The server records author/time. The new price applies when trips finish; completed trips keep their saved price.")
    public ClientPricing update(@Valid @RequestBody PriceRequest request, Principal principal) {
        return service.update(request.pricePerKm(), principal.getName());
    }

    public record PriceRequest(@NotNull @DecimalMin(value = "0", inclusive = false)
            @Digits(integer = 10, fraction = 2) BigDecimal pricePerKm) { }
}
