package com.rayvolt.backend.service;

import com.rayvolt.backend.model.PositionStatus;
import com.rayvolt.backend.model.Scooter;
import com.rayvolt.backend.model.ScooterState;
import com.rayvolt.backend.model.ScooterStatus;
import com.rayvolt.backend.model.TelemetryReading;
import com.rayvolt.backend.repository.ScooterRepository;
import com.rayvolt.backend.repository.ScooterStateRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import com.rayvolt.backend.repository.HubRepository;
import com.rayvolt.backend.repository.MaintenanceTicketRepository;
import com.rayvolt.backend.repository.ScooterStateHistoryRepository;
import com.rayvolt.backend.model.Hub;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.mockito.ArgumentCaptor;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@Tag("PT-46")
class TelemetryServiceTest {
    private static final Instant NOW = Instant.parse("2026-11-24T10:00:01Z");
    private final ScooterRepository scooters = mock(ScooterRepository.class);
    private final ScooterStateRepository states = mock(ScooterStateRepository.class);
    private final SseService sse = mock(SseService.class);
    private final HubRepository hubs = mock(HubRepository.class);
    private final MaintenanceTicketRepository tickets = mock(MaintenanceTicketRepository.class);
    private final ScooterStateHistoryRepository history = mock(ScooterStateHistoryRepository.class);
    private final ScooterLifecycleService lifecycle = new ScooterLifecycleService(scooters, hubs, tickets, history,
            Clock.fixed(NOW, ZoneOffset.UTC));
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final SpeedingService speeding = mock(SpeedingService.class);
    private final TelemetryService service = new TelemetryService(scooters, states, Clock.fixed(NOW, ZoneOffset.UTC),
            sse, lifecycle, hubs, speeding, meters);

    @BeforeEach
    void prepareLifecycle() {
        when(hubs.findByIdForUpdate(1L)).thenReturn(Optional.of(new Hub(1L, "Synthetic hub", 2, null, null)));
        when(scooters.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    private TelemetryReading reading(int second, double lat, PositionStatus status) {
        return new TelemetryReading(7L, Instant.parse("2026-11-24T10:00:00Z").plusSeconds(second), 80, false, 15,
                null, lat, -8.7175, status, false);
    }

    private TelemetryReading faultReading() {
        return new TelemetryReading(7L, Instant.parse("2026-11-24T10:00:00Z"), 80, true, 0,
                1L, 40.612, -8.7175, PositionStatus.AT_HUB, true);
    }

    private Scooter scooterIs(ScooterStatus status) {
        Scooter scooter = new Scooter(7L, "Standard", 1L, status);
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.of(scooter));
        return scooter;
    }

    @Test
    void firstReadingCreatesTheStateWithTheReceivedTime() {
        scooterIs(ScooterStatus.AVAILABLE);
        when(states.findById(7L)).thenReturn(Optional.empty());
        service.record(reading(0, 40.612, PositionStatus.MOVING));
        ArgumentCaptor<ScooterState> saved = ArgumentCaptor.forClass(ScooterState.class);
        verify(states).save(saved.capture());
        assertThat(saved.getValue().getScooterId()).isEqualTo(7L);
        assertThat(saved.getValue().getReceivedAt()).isEqualTo(NOW);
        assertThat(saved.getValue().getBattery()).isEqualTo(80);
    }

    @Test
    @Tag("PT-69")
    void everyAcceptedReadingIsCheckedForSpeeding() {
        Scooter scooter = scooterIs(ScooterStatus.IN_USE);
        when(states.findById(7L)).thenReturn(Optional.empty());
        TelemetryReading reading = reading(0, 40.612, PositionStatus.MOVING);
        service.record(reading);
        verify(speeding).check(scooter, reading);
    }

    @Test
    @Tag("PT-69")
    void anOldReadingIsNotCheckedForSpeeding() {
        scooterIs(ScooterStatus.IN_USE);
        when(states.findById(7L)).thenReturn(Optional.of(new ScooterState(reading(5, 40.612, PositionStatus.MOVING), NOW)));
        service.record(reading(0, 40.612, PositionStatus.MOVING));
        verifyNoInteractions(speeding);
    }

    @Test
    void newerReadingUpdatesTheStoredState() {
        scooterIs(ScooterStatus.IN_USE);
        ScooterState state = new ScooterState(reading(0, 40.612, PositionStatus.MOVING), NOW);
        when(states.findById(7L)).thenReturn(Optional.of(state));
        service.record(reading(5, 40.613, PositionStatus.MOVING));
        verify(states).save(state);
        assertThat(state.getLat()).isEqualTo(40.613);
        assertThat(state.getOdometerKm()).isPositive();
    }

    @Test
    void oldOrRepeatedReadingsAreIgnored() {
        scooterIs(ScooterStatus.IN_USE);
        ScooterState state = new ScooterState(reading(5, 40.613, PositionStatus.MOVING), NOW);
        when(states.findById(7L)).thenReturn(Optional.of(state));
        service.record(reading(5, 40.614, PositionStatus.MOVING));
        service.record(reading(4, 40.611, PositionStatus.MOVING));
        verify(states, never()).save(any());
        assertThat(state.getLat()).isEqualTo(40.613);
    }

    @Test
    void unknownScooterIsIgnored() {
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.empty());
        service.record(reading(0, 40.612, PositionStatus.AT_HUB));
        verifyNoInteractions(states);
    }

    @Test
    void retiredScooterIsIgnored() {
        scooterIs(ScooterStatus.RETIRED);
        service.record(reading(0, 40.612, PositionStatus.AT_HUB));
        verifyNoInteractions(states);
    }

    @Test
    void readingWithoutFaultDoesNotTouchTheScooterStatus() {
        scooterIs(ScooterStatus.AVAILABLE);
        when(states.findById(7L)).thenReturn(Optional.empty());
        service.record(reading(0, 40.612, PositionStatus.AT_HUB));
        verify(scooters, never()).save(any());
    }

    @Test
    void readingLocksTheScooterBeforeCheckingItsStatus() {
        scooterIs(ScooterStatus.AVAILABLE);
        when(states.findById(7L)).thenReturn(Optional.empty());
        service.record(faultReading());
        verify(scooters, times(2)).findByIdForUpdate(7L);
        verify(scooters, never()).findById(any());
    }

    @Test
    void faultInTelemetryMovesAnAvailableScooterToMaintenance() {
        Scooter scooter = scooterIs(ScooterStatus.AVAILABLE);
        when(states.findById(7L)).thenReturn(Optional.empty());
        service.record(faultReading());
        assertThat(scooter.getStatus()).isEqualTo(ScooterStatus.MAINTENANCE);
        verify(scooters).save(scooter);
    }

    @Test
    void faultInTelemetryDuringARideKeepsTheScooterInUseAndStoresTheFault() {
        Scooter scooter = scooterIs(ScooterStatus.IN_USE);
        when(states.findById(7L)).thenReturn(Optional.empty());
        service.record(faultReading());
        assertThat(scooter.getStatus()).isEqualTo(ScooterStatus.IN_USE);
        verify(scooters, never()).save(any());
        ArgumentCaptor<ScooterState> saved = ArgumentCaptor.forClass(ScooterState.class);
        verify(states).save(saved.capture());
        assertThat(saved.getValue().isFault()).isTrue();
    }

    @Test
    void faultEventMovesAReservedScooterToMaintenance() {
        Scooter scooter = scooterIs(ScooterStatus.RESERVED);
        service.recordFault(7L);
        assertThat(scooter.getStatus()).isEqualTo(ScooterStatus.MAINTENANCE);
        verify(scooters).save(scooter);
    }

    @Test
    void repeatedFaultOnAScooterInMaintenanceSavesNothing() {
        scooterIs(ScooterStatus.MAINTENANCE);
        service.recordFault(7L);
        verify(scooters, never()).save(any());
    }

    @Test
    void faultForUnknownOrRetiredScooterIsIgnored() {
        when(scooters.findByIdForUpdate(8L)).thenReturn(Optional.empty());
        service.recordFault(8L);
        Scooter retired = scooterIs(ScooterStatus.RETIRED);
        service.recordFault(7L);
        assertThat(retired.getStatus()).isEqualTo(ScooterStatus.RETIRED);
        verify(scooters, never()).save(any());
    }

    @Test
    void savedReadingIsSentToTheLiveDashboard() {
        Scooter scooter = scooterIs(ScooterStatus.AVAILABLE);
        when(states.findById(7L)).thenReturn(Optional.empty());
        service.record(reading(0, 40.612, PositionStatus.AT_HUB));
        ArgumentCaptor<ScooterState> sent = ArgumentCaptor.forClass(ScooterState.class);
        verify(sse).publish(eq(scooter), sent.capture());
        assertThat(sent.getValue().getBattery()).isEqualTo(80);
        assertThat(sent.getValue().getReceivedAt()).isEqualTo(NOW);
    }

    @Test
    void faultInTelemetryIsSentWithTheNewStatus() {
        scooterIs(ScooterStatus.AVAILABLE);
        when(states.findById(7L)).thenReturn(Optional.empty());
        service.record(faultReading());
        ArgumentCaptor<Scooter> scooter = ArgumentCaptor.forClass(Scooter.class);
        ArgumentCaptor<ScooterState> state = ArgumentCaptor.forClass(ScooterState.class);
        verify(sse).publish(scooter.capture(), state.capture());
        assertThat(scooter.getValue().getStatus()).isEqualTo(ScooterStatus.MAINTENANCE);
        assertThat(state.getValue().isFault()).isTrue();
    }

    @Test
    void ignoredReadingsAreNotSent() {
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.empty());
        service.record(reading(0, 40.612, PositionStatus.AT_HUB));
        verifyNoInteractions(sse);
    }

    @Test
    void faultEventIsSentOnlyWhenSomethingChanges() {
        scooterIs(ScooterStatus.AVAILABLE);
        when(states.findById(7L)).thenReturn(Optional.empty());
        service.recordFault(7L);
        service.recordFault(7L);
        ArgumentCaptor<Scooter> sent = ArgumentCaptor.forClass(Scooter.class);
        verify(sse, times(1)).publish(sent.capture(), isNull());
        assertThat(sent.getValue().getStatus()).isEqualTo(ScooterStatus.MAINTENANCE);
    }

    @Test
    void faultEventDuringARideKeepsTheScooterInUseAndStoresTheFault() {
        Scooter scooter = scooterIs(ScooterStatus.IN_USE);
        ScooterState state = new ScooterState(reading(0, 40.612, PositionStatus.MOVING), NOW);
        when(states.findById(7L)).thenReturn(Optional.of(state));
        service.recordFault(7L);
        assertThat(scooter.getStatus()).isEqualTo(ScooterStatus.IN_USE);
        verify(scooters, never()).save(any());
        verify(states).save(state);
        assertThat(state.isFault()).isTrue();
    }

    @Test
    void faultEventDuringARideIsSentToTheLiveDashboard() {
        scooterIs(ScooterStatus.IN_USE);
        ScooterState state = new ScooterState(reading(0, 40.612, PositionStatus.MOVING), NOW);
        when(states.findById(7L)).thenReturn(Optional.of(state));
        service.recordFault(7L);
        service.recordFault(7L);
        ArgumentCaptor<Scooter> sent = ArgumentCaptor.forClass(Scooter.class);
        verify(sse, times(1)).publish(sent.capture(), eq(state));
        assertThat(sent.getValue().getStatus()).isEqualTo(ScooterStatus.IN_USE);
        assertThat(state.isFault()).isTrue();
    }

    private TelemetryReading atHub(int second, Long hubId) {
        return new TelemetryReading(7L, Instant.parse("2026-11-24T10:00:00Z").plusSeconds(second), 80, true, 0,
                hubId, 40.601, -8.714, PositionStatus.AT_HUB, false);
    }

    @Test
    @Tag("PT-36")
    void arrivingAtAnotherHubChangesTheScooterHub() {
        Scooter scooter = scooterIs(ScooterStatus.IN_USE);
        when(states.findById(7L)).thenReturn(Optional.empty());
        when(hubs.existsById(3L)).thenReturn(true);
        service.record(atHub(0, 3L));
        assertThat(scooter.getHubId()).isEqualTo(3L);
        verify(scooters).save(scooter);
    }

    @Test
    @Tag("PT-36")
    void movingKeepsTheHubTheScooterLeft() {
        Scooter scooter = scooterIs(ScooterStatus.IN_USE);
        when(states.findById(7L)).thenReturn(Optional.empty());
        service.record(reading(0, 40.612, PositionStatus.MOVING));
        assertThat(scooter.getHubId()).isEqualTo(1L);
        verify(scooters, never()).save(any());
    }

    @Test
    @Tag("PT-36")
    void parkingOutsideAHubKeepsTheHubTheScooterLeft() {
        Scooter scooter = scooterIs(ScooterStatus.IN_USE);
        when(states.findById(7L)).thenReturn(Optional.empty());
        service.record(reading(0, 40.612, PositionStatus.OUTSIDE_HUB));
        assertThat(scooter.getHubId()).isEqualTo(1L);
        verify(scooters, never()).save(any());
    }

    @Test
    @Tag("PT-36")
    void stayingAtTheSameHubSavesNothing() {
        Scooter scooter = scooterIs(ScooterStatus.AVAILABLE);
        when(states.findById(7L)).thenReturn(Optional.empty());
        service.record(atHub(0, 1L));
        assertThat(scooter.getHubId()).isEqualTo(1L);
        verify(scooters, never()).save(any());
    }

    @Test
    @Tag("PT-36")
    void unknownHubLeavesTheHubButKeepsTheReading() {
        Scooter scooter = scooterIs(ScooterStatus.IN_USE);
        when(states.findById(7L)).thenReturn(Optional.empty());
        when(hubs.existsById(99L)).thenReturn(false);
        service.record(atHub(0, 99L));
        assertThat(scooter.getHubId()).isEqualTo(1L);
        verify(scooters, never()).save(any());
        verify(states).save(any());
    }

    private Timer lag() {
        return meters.get("rayvolt.telemetry.lag").timer();
    }

    @Test
    @Tag("PT-563")
    void savedReadingRecordsTheTimeBetweenTheReadingAndItsArrival() {
        scooterIs(ScooterStatus.AVAILABLE);
        when(states.findById(7L)).thenReturn(Optional.empty());
        service.record(reading(-2, 40.612, PositionStatus.MOVING));
        assertThat(lag().count()).isEqualTo(1);
        assertThat(lag().totalTime(TimeUnit.MILLISECONDS)).isEqualTo(Duration.ofSeconds(3).toMillis());
    }

    @Test
    @Tag("PT-563")
    void readingFromTheFutureCountsAsNoLag() {
        scooterIs(ScooterStatus.AVAILABLE);
        when(states.findById(7L)).thenReturn(Optional.empty());
        service.record(reading(5, 40.612, PositionStatus.MOVING));
        assertThat(lag().count()).isEqualTo(1);
        assertThat(lag().totalTime(TimeUnit.MILLISECONDS)).isZero();
    }

    @Test
    @Tag("PT-563")
    void ignoredReadingsRecordNoLag() {
        when(scooters.findByIdForUpdate(7L)).thenReturn(Optional.empty());
        service.record(reading(0, 40.612, PositionStatus.MOVING));
        assertThat(lag().count()).isZero();
    }
}
