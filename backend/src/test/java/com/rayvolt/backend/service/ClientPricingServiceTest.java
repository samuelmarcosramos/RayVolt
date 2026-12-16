package com.rayvolt.backend.service;

import com.rayvolt.backend.model.ClientPricing;
import com.rayvolt.backend.repository.ClientPricingRepository;
import java.math.BigDecimal;
import java.time.*;
import java.util.Optional;
import org.junit.jupiter.api.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("PT-101")
class ClientPricingServiceTest {
    private final ClientPricingRepository repository = mock(ClientPricingRepository.class);
    private static final Instant NOW = Instant.parse("2026-12-08T12:00:00Z");
    private final ClientPricingService service = new ClientPricingService(repository, Clock.fixed(NOW, ZoneOffset.UTC));
    private final ClientPricing current = new ClientPricing(ClientPricing.DEFAULT_PRICE, Instant.EPOCH, "system");
    @Test void readsConfiguredDefault() {
        when(repository.findById(1L)).thenReturn(Optional.of(current));
        assertThat(service.current().getPricePerKm()).isEqualByComparingTo("0.10");
    }
    @Test void locksBeforeChangingPriceAndRecordsServerTimeAndAuthor() {
        when(repository.findCurrentForUpdate()).thenReturn(Optional.of(current));
        when(repository.save(current)).thenReturn(current);
        var result = service.update(new BigDecimal("0.20"), "synthetic-admin");
        assertThat(result.getPricePerKm()).isEqualByComparingTo("0.20");
        assertThat(result.getChangedAt()).isEqualTo(NOW);
        assertThat(result.getChangedBy()).isEqualTo("synthetic-admin");
        var order = inOrder(repository);
        order.verify(repository).findCurrentForUpdate();
        order.verify(repository).save(current);
        assertThat(service.lockedRate()).isEqualByComparingTo("0.20");
    }
    @Test void invalidPriceNeverAcquiresALockOrSaves() {
        assertThatThrownBy(() -> service.update(BigDecimal.ZERO, "synthetic-admin"))
                .isInstanceOf(com.rayvolt.backend.errors.BadRequestException.class);
        verifyNoInteractions(repository);
    }
    @Test void missingConfigurationFailsRatherThanSilentlyChargingAnInventedRate() {
        assertThatThrownBy(service::current).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(service::lockedRate).isInstanceOf(IllegalStateException.class);
    }
}
