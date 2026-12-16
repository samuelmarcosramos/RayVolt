package com.rayvolt.backend.service;

import com.rayvolt.backend.model.*;
import com.rayvolt.backend.repository.TripRulesRepository;
import com.rayvolt.backend.repository.UserAccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class TripRulesService {
    private final TripRulesRepository rules;
    private final Clock clock;
    private final UserAccountRepository users;

    public TripRulesService(TripRulesRepository rules, Clock clock, UserAccountRepository users) {
        this.rules = rules;
        this.clock = clock;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public TripRules current() {
        return rules.findFirstByOrderByIdDesc().orElseThrow(() -> new IllegalStateException("Trip rules are not configured"));
    }

    @Transactional(readOnly = true)
    public List<TripRules> history() { return rules.findAllByOrderByIdDesc(); }

    @Transactional(readOnly = true)
    public Map<String, String> authorNames(List<TripRules> revisions) {
        List<Long> ids = revisions.stream().map(revision -> authorId(revision.getChangedBy()))
                .filter(Objects::nonNull).distinct().toList();
        Map<Long, String> names = ids.isEmpty() ? Map.of() : users.findAllById(ids).stream()
                .collect(Collectors.toMap(UserAccount::getId, UserAccount::getName));
        Map<String, String> result = new HashMap<>();
        for (TripRules revision : revisions) {
            String author = revision.getChangedBy();
            Long id = authorId(author);
            String label = "system".equalsIgnoreCase(author) ? "System" : author;
            result.put(author, id == null ? label : names.getOrDefault(id, "Unknown account"));
        }
        return result;
    }

    private static Long authorId(String author) {
        try { return Long.valueOf(author); }
        catch (NumberFormatException exception) { return null; }
    }

    @Transactional
    public TripRules update(RuleValues values, String author) {
        return rules.save(new TripRules(values, author, clock.instant()));
    }
}
