package com.rayvolt.backend.repository;

import com.rayvolt.backend.model.SpeedZone;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface SpeedZoneRepository extends JpaRepository<SpeedZone, Long> {
    List<SpeedZone> findAllByOrderByIdAsc();
}
