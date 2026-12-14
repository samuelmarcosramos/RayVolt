package com.rayvolt.backend.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class BusinessEventsTest {

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final BusinessEvents events = new BusinessEvents(meters);

    @AfterEach
    void clearTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void everyEventIsRegisteredAtZeroFromTheStart() {
        assertThat(meters.get("rayvolt.business.events").counters())
                .extracting(counter -> counter.getId().getTag("event"))
                .containsExactlyInAnyOrder("booking_created", "trip_started", "trip_ended",
                        "ticket_opened", "ticket_closed", "damage_confirmed");
        assertThat(meters.get("rayvolt.business.events").counters()).allMatch(counter -> counter.count() == 0);
    }

    @Test
    void anEventInsideATransactionIsCountedOnlyWhenItCommits() {
        TransactionSynchronizationManager.initSynchronization();
        events.count(BusinessEvents.Event.TRIP_ENDED);
        events.count(BusinessEvents.Event.BOOKING_CREATED);

        assertThat(counter("trip_ended").count()).isZero();
        TransactionSynchronizationManager.getSynchronizations().get(0).afterCommit();

        assertThat(counter("trip_ended").count()).isEqualTo(1);
        assertThat(counter("booking_created").count()).as("The rolled back event is never counted").isZero();
    }

    private Counter counter(String event) {
        return meters.get("rayvolt.business.events").tag("event", event).counter();
    }
}
