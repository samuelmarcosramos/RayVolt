package com.rayvolt.backend.model;

import com.rayvolt.backend.errors.BadRequestException;
import java.time.Instant;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

@Tag("PT-38")
class MaintenanceTicketTest {
    private static final Instant CREATED_AT = Instant.parse("2026-12-02T10:00:00Z");

    @ParameterizedTest
    @CsvSource({"HIGH, 2026-12-02T14:00:00Z", "MEDIUM, 2026-12-03T10:00:00Z",
            "LOW, 2026-12-05T10:00:00Z"})
    void prioritySetsDeadlineFromCreationTime(String priority, String deadline) {
        MaintenanceTicket ticket = new MaintenanceTicket(null, 7L, MaintenanceTicketType.REPAIR, "Brake fault",
                MaintenanceTicketPriority.valueOf(priority), CREATED_AT);

        assertThat(ticket.getCreatedAt()).isEqualTo(CREATED_AT);
        assertThat(ticket.getSlaDeadline()).isEqualTo(Instant.parse(deadline));
        assertThat(ticket.getStatus()).isEqualTo(MaintenanceTicketStatus.OPEN);
    }

    @Test
    void requiredFieldsAreValidated() {
        assertThatThrownBy(() -> new MaintenanceTicket(null, 0L, MaintenanceTicketType.REPAIR, "Fault",
                MaintenanceTicketPriority.HIGH, CREATED_AT)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> new MaintenanceTicket(null, 7L, MaintenanceTicketType.REPAIR, " ",
                MaintenanceTicketPriority.HIGH, CREATED_AT)).isInstanceOf(BadRequestException.class);
    }
}
