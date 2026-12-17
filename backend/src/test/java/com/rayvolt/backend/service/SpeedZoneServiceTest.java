package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.errors.NotFoundException;
import com.rayvolt.backend.model.SpeedZone;
import com.rayvolt.backend.repository.SpeedZoneRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Optional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("PT-68")
class SpeedZoneServiceTest {
    private final SpeedZoneRepository zones = mock(SpeedZoneRepository.class);
    private final SpeedZoneService service = new SpeedZoneService(zones);

    private SpeedZone stored() {
        SpeedZone zone = new SpeedZone(2L, "Production yard", 40.6043, -8.7202, 120, 10);
        when(zones.findById(2L)).thenReturn(Optional.of(zone));
        when(zones.save(any())).thenAnswer(call -> call.getArgument(0));
        return zone;
    }

    @Test
    void listsEveryZoneInOrder() {
        List<SpeedZone> all = List.of(new SpeedZone(1L, "Gate plaza", 40.61, -8.7188, 100, 10));
        when(zones.findAllByOrderByIdAsc()).thenReturn(all);
        assertThat(service.list()).isEqualTo(all);
    }

    @Test
    void savesTheNewLimit() {
        SpeedZone zone = stored();
        assertThat(service.changeSpeedLimit(2L, 15).getSpeedLimitKmh()).isEqualTo(15);
        verify(zones).save(zone);
    }

    @Test
    void anInvalidLimitIsNotSaved() {
        stored();
        assertThatThrownBy(() -> service.changeSpeedLimit(2L, 26)).isInstanceOf(BadRequestException.class);
        verify(zones, never()).save(any());
    }

    @Test
    void anUnknownZoneIsNotFound() {
        when(zones.findById(9L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.changeSpeedLimit(9L, 15)).isInstanceOf(NotFoundException.class)
                .hasMessage("Speed zone not found");
    }
}
