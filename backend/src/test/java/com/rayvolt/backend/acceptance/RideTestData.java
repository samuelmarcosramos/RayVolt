package com.rayvolt.backend.acceptance;

import com.rayvolt.backend.support.TestRiders;
import com.rayvolt.backend.service.CommandService;
import org.springframework.jdbc.core.simple.JdbcClient;
import java.util.List;
import static org.mockito.Mockito.clearInvocations;

final class RideTestData {
    private RideTestData() { }

    static void clear(JdbcClient jdbc, CommandService commands) {
        for (String table : List.of("deposit_holds", "deposit_accounts", "trip_bookings", "trips",
                "trip_riders", "trip_policy_types", "trip_policies")) {
            jdbc.sql("DELETE FROM " + table).update();
        }
        TestRiders.deleteAccounts(jdbc);
        clearInvocations(commands);
    }
}
