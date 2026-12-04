package com.rayvolt.backend.support;

import com.rayvolt.backend.model.TripRider;
import com.rayvolt.backend.repository.TripRiderRepository;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Saves synthetic riders together with the USER account their id must reference. */
public final class TestRiders {
    private static final String DOMAIN = "@riders.test.example";

    private TestRiders() { }

    public static TripRider save(JdbcClient jdbc, TripRiderRepository riders, TripRider rider) {
        jdbc.sql("""
                INSERT INTO users (id, name, email, password_hash, role)
                SELECT :id, 'Synthetic rider', :email, 'no-login', 'USER'
                WHERE NOT EXISTS (SELECT 1 FROM users WHERE id = :id)""")
                .param("id", rider.getId())
                .param("email", "rider-" + rider.getId() + DOMAIN)
                .update();
        return riders.save(rider);
    }

    /** Removes the accounts created by {@link #save} once their rider rows are gone. */
    public static void deleteAccounts(JdbcClient jdbc) {
        jdbc.sql("DELETE FROM users WHERE email LIKE :pattern AND id NOT IN (SELECT id FROM trip_riders)")
                .param("pattern", "%" + DOMAIN)
                .update();
    }
}
