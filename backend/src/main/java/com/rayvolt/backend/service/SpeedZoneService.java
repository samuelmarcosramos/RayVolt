package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.SpeedZone;
import com.rayvolt.backend.repository.SpeedZoneRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
public class SpeedZoneService {
    private final SpeedZoneRepository zones;

    public SpeedZoneService(SpeedZoneRepository zones) { this.zones = zones; }

    @Transactional(readOnly = true)
    public List<SpeedZone> list() { return zones.findAllByOrderByIdAsc(); }

    @Transactional
    public SpeedZone changeSpeedLimit(Long id, Integer kmh) {
        SpeedZone zone = zones.findById(id).orElseThrow(() -> new NotFoundException("Speed zone not found"));
        zone.changeSpeedLimit(kmh);
        return zones.save(zone);
    }
}
