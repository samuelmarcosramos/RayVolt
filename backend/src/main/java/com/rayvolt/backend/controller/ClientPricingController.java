package com.rayvolt.backend.controller;

import com.rayvolt.backend.model.ClientPricing;
import com.rayvolt.backend.service.ClientPricingService;
import com.rayvolt.backend.config.SecurityConfig;
import com.rayvolt.backend.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.security.Principal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/pricing")
@SecurityRequirement(name = "bearer")
@Tag(name = "billing")
@ApiResponse(responseCode = "401", description = AuthService.LOGIN_REQUIRED)
@ApiResponse(responseCode = "403", description = SecurityConfig.ACCESS_DENIED)
public class ClientPricingController {
    private final ClientPricingService service;
    public ClientPricingController(ClientPricingService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "Read the client price per km", description = "ADMIN only. Default 0.10 EUR. "
            + "This is the amount charged to Valdren, separate from rider penalties and deposits.")
    @ApiResponse(responseCode = "200", description = "The current price per km")
    public ClientPricing current() { return service.current(); }

    @PutMapping
    @Operation(summary = "Set the client price per km", description = "ADMIN only. Positive EUR amount, "
            + "at most two decimal places and 9999999999.99. Returns 400 for invalid input. "
            + "The server records author/time. The new price applies when trips finish; completed trips keep their saved price.")
    @ApiResponse(responseCode = "200", description = "The new price per km")
    @ApiResponse(responseCode = "400", description = "pricePerKm: must not be null\npricePerKm: must be greater than 0\n"
            + "pricePerKm: numeric value out of bounds (<10 digits>.<2 digits> expected)")
    public ClientPricing update(@Valid @RequestBody PriceRequest request, Principal principal) {
        return service.update(request.pricePerKm(), principal.getName());
    }

    @Schema(description = "The new price per km in EUR, more than 0 with at most two decimal places", example = """
            {"pricePerKm": 0.12}""")
    public record PriceRequest(@NotNull @DecimalMin(value = "0", inclusive = false)
            @Digits(integer = 10, fraction = 2) BigDecimal pricePerKm) { }
}
