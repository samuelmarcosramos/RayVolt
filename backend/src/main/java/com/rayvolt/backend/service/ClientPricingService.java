package com.rayvolt.backend.service;

import com.rayvolt.backend.model.ClientPricing;
import com.rayvolt.backend.repository.ClientPricingRepository;
import java.math.BigDecimal;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClientPricingService {
    private final ClientPricingRepository prices;
    private final Clock clock;

    public ClientPricingService(ClientPricingRepository prices, Clock clock) {
        this.prices = prices;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ClientPricing current() {
        return prices.findById(1L).orElseThrow(() -> new IllegalStateException("Client price is not configured"));
    }

    @Transactional
    public ClientPricing update(BigDecimal amount, String author) {
        ClientPricing.requirePrice(amount);
        ClientPricing current = locked();
        current.change(amount, clock.instant(), author);
        return prices.save(current);
    }

    // Joins the trip-end transaction, keeping price updates ordered with completed trips.
    @Transactional
    public BigDecimal lockedRate() { return locked().getPricePerKm(); }

    private ClientPricing locked() {
        return prices.findCurrentForUpdate().orElseThrow(() -> new IllegalStateException("Client price is not configured"));
    }
}
