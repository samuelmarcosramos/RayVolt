package com.rayvolt.backend.config;

import com.rayvolt.backend.repository.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:dev-ride-seed")
@ActiveProfiles("dev")
@Tag("PT-16")
class DevRideDataTest {
    @Autowired DevRideData seed;
    @Autowired TripRiderRepository riders;
    @Autowired TripPolicyRepository policies;
    @Autowired DepositAccountRepository accounts;

    @Test
    void syntheticDevelopmentDataIsIdempotent() {
        seed.run(new DefaultApplicationArguments());
        assertThat(riders.count()).isEqualTo(4);
        assertThat(policies.count()).isEqualTo(4);
        assertThat(accounts.count()).isEqualTo(2);
        assertThat(accounts.findById(8103L).orElseThrow().getAvailableBalance()).isEqualByComparingTo("40.00");
    }
}
