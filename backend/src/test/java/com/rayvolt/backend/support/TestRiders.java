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

    /** Other tests in the same database may clear trip_policies: put back the seeded WORKER policy (V9). */
    public static void ensureDefaultWorkerPolicy(JdbcClient jdbc) {
        jdbc.sql("""
                INSERT INTO trip_policies (category, allowed_from, allowed_until, time_zone,
                                           minimum_battery, max_minutes, overtime_rate)
                SELECT 'WORKER', TIME '00:00:00', TIME '00:00:00', 'Europe/Lisbon', 10, 30, 0.50
                WHERE NOT EXISTS (SELECT 1 FROM trip_policies WHERE category = 'WORKER')""").update();
        jdbc.sql("""
                INSERT INTO trip_policy_types (category, scooter_type)
                SELECT 'WORKER', types.scooter_type FROM (VALUES ('standard'), ('cargo'), ('patrol')) AS types(scooter_type)
                WHERE NOT EXISTS (SELECT 1 FROM trip_policy_types WHERE category = 'WORKER')""").update();
    }

    /** Removes the accounts created by {@link #save} once their rider rows are gone. */
    public static void deleteAccounts(JdbcClient jdbc) {
        jdbc.sql("DELETE FROM users WHERE email LIKE :pattern AND id NOT IN (SELECT id FROM trip_riders)")
                .param("pattern", "%" + DOMAIN)
                .update();
    }
}
