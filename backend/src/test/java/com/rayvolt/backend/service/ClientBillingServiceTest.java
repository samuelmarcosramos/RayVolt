package com.rayvolt.backend.service;

import com.rayvolt.backend.errors.BadRequestException;
import com.rayvolt.backend.repository.BillingRepository;
import java.time.*;
import java.util.List;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("PT-100")
class ClientBillingServiceTest {
    BillingRepository trips=mock(BillingRepository.class);
    BillingService service=new BillingService(trips,Clock.fixed(Instant.parse("2026-06-30T23:30:00Z"),ZoneOffset.UTC));
    @BeforeEach void empty() { when(trips.breakdown(any(),any())).thenReturn(List.of()); }
    @Test void omittedMonthUsesCurrentLisbonMonth() {
        assertThat(service.detail(null).month()).isEqualTo("2026-07");
        verify(trips).breakdown(Instant.parse("2026-06-30T23:00:00Z"),Instant.parse("2026-07-31T23:00:00Z"));
    }
    @ParameterizedTest @ValueSource(strings={"","2026-00","2026-13","26-01","2026-1","0000-01","2026-08","2026-12-01","abcd","9999-12"})
    void malformedOrFutureMonthIsRejectedBeforeQuery(String month) {
        assertThatThrownBy(()->service.detail(month)).isInstanceOf(BadRequestException.class);
        verifyNoInteractions(trips);
    }
    @ParameterizedTest @CsvSource({"2026-03,2026-03-01T00:00:00Z,2026-03-31T23:00:00Z","2024-02,2024-02-01T00:00:00Z,2024-03-01T00:00:00Z","0001-01,0001-01-01T00:36:45Z,0001-02-01T00:36:45Z"})
    void selectedMonthUsesLisbonBoundaries(String month,String start,String end) {
        service.detail(month);verify(trips).breakdown(Instant.parse(start),Instant.parse(end));
    }
}
