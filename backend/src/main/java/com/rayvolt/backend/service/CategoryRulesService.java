package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.CategoryRules;
import com.rayvolt.backend.model.RiderCategory;
import com.rayvolt.backend.model.TripPolicy;
import com.rayvolt.backend.repository.TripPolicyRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

@Service
public class CategoryRulesService {
    public static final String NO_POLICY = "No trip policy configured for this rider category";

    private final TripPolicyRepository policies;

    public CategoryRulesService(TripPolicyRepository policies) {
        this.policies = policies;
    }

    @Transactional(readOnly = true)
    public List<CategoryRules> list() {
        return policies.findAll().stream()
                .sorted(Comparator.comparing(TripPolicy::getCategory))
                .map(CategoryRules::from)
                .toList();
    }

    @Transactional
    public CategoryRules changeMaxMinutes(RiderCategory category, Integer minutes) {
        TripPolicy policy = policyOf(category);
        policy.changeMaxMinutes(minutes);
        return CategoryRules.from(policies.save(policy));
    }

    @Transactional
    public CategoryRules changeHours(RiderCategory category, LocalTime from, LocalTime until) {
        TripPolicy policy = policyOf(category);
        policy.changeHours(from, until);
        return CategoryRules.from(policies.save(policy));
    }

    @Transactional
    public CategoryRules changeTypes(RiderCategory category, Set<String> types) {
        TripPolicy policy = policyOf(category);
        policy.changeTypes(types);
        return CategoryRules.from(policies.save(policy));
    }

    private TripPolicy policyOf(RiderCategory category) {
        return policies.findById(category).orElseThrow(() -> new NotFoundException(NO_POLICY));
    }
}
