package com.rayvolt.backend.repository;

import com.rayvolt.backend.model.TripRules;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface TripRulesRepository extends JpaRepository<TripRules, Long> {
    Optional<TripRules> findFirstByOrderByIdDesc();
    List<TripRules> findAllByOrderByIdDesc();
}
