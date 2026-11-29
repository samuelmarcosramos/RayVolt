package com.rayvolt.backend.config;

import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.*;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.*;
import java.util.Set;

@Component
@Profile("dev")
public class DevRideData implements ApplicationRunner {
    private final TripRiderRepository riders;
    private final TripPolicyRepository policies;
    private final DepositAccountRepository accounts;
    private final Clock clock;

    public DevRideData(TripRiderRepository riders, TripPolicyRepository policies,
            DepositAccountRepository accounts, Clock clock) {
        this.riders = riders;
        this.policies = policies;
        this.accounts = accounts;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        long id = 8101;
        for (RiderCategory category : RiderCategory.values()) {
            if (!policies.existsById(category)) {
                policies.save(new TripPolicy(category, LocalTime.MIN, LocalTime.MIN, "Europe/Lisbon",
                        Scooter.MINIMUM_BATTERY_PERCENT, 30, new BigDecimal("0.50"), Set.of("Standard", "Cargo", "Patrol")));
            }
            if (!riders.existsById(id)) {
                riders.save(new TripRider(id, category, true, category.requiresDeposit()
                        ? LocalDate.now(clock).plusDays(30) : null));
            }
            if (category.requiresDeposit() && !accounts.existsById(id)) {
                accounts.save(new DepositAccount(id, new BigDecimal("40.00")));
            }
            id++;
        }
    }
}
