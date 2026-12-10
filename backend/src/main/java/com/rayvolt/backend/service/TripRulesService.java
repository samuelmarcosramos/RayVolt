package com.rayvolt.backend.service;

import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.TripRulesRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.util.List;

@Service
public class TripRulesService {
    private final TripRulesRepository rules;
    private final Clock clock;

    public TripRulesService(TripRulesRepository rules, Clock clock) {
        this.rules = rules;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public TripRules current() {
        return rules.findFirstByOrderByIdDesc().orElseThrow(() -> new IllegalStateException("Trip rules are not configured"));
    }

    @Transactional(readOnly = true)
    public List<TripRules> history() { return rules.findAllByOrderByIdDesc(); }

    @Transactional
    public TripRules update(RuleValues values, String author) {
        return rules.save(new TripRules(values, author, clock.instant()));
    }
}
