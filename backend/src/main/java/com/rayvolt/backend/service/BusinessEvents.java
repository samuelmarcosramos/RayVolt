package com.rayvolt.backend.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class BusinessEvents {

    public enum Event {
        BOOKING_CREATED, TRIP_STARTED, TRIP_ENDED, TICKET_OPENED, TICKET_CLOSED, DAMAGE_CONFIRMED
    }

    private final Map<Event, Counter> counters = new EnumMap<>(Event.class);

    public BusinessEvents(MeterRegistry meters) {
        for (Event event : Event.values()) {
            counters.put(event, Counter.builder("rayvolt.business.events")
                    .description("Business operations done in the platform")
                    .tag("event", event.name().toLowerCase(Locale.ROOT))
                    .register(meters));
        }
    }

    public void count(Event event) {
        Counter counter = counters.get(event);
        AfterCommit.run(counter::increment);
    }
}
