package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.ForbiddenException;
import com.rayvolt.backend.model.TripPolicy;
import com.rayvolt.backend.model.TripRider;
import com.rayvolt.backend.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;

@Service
public class RiderPolicyService {
    private final TripRiderRepository riders;
    private final TripPolicyRepository policies;
    private final Clock clock;
    private final TripRulesService rules;

    public RiderPolicyService(TripRiderRepository riders, TripPolicyRepository policies, Clock clock, TripRulesService rules) {
        this.riders = riders;
        this.policies = policies;
        this.clock = clock;
        this.rules = rules;
    }

    @Transactional(readOnly = true)
    public TripPolicy forRider(Long id) {
        TripRider rider = riders.findById(id).orElseThrow(() -> new ForbiddenException("Rider account not found"));
        TripPolicy policy = policies.findById(rider.getCategory())
                .orElseThrow(() -> new ForbiddenException("No trip policy configured for this rider category"));
        rider.requireActive(clock.instant().atZone(policy.zone()).toLocalDate());
        return policy.withRules(rules.current().getValues());
    }
}
