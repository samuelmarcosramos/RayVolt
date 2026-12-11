package com.rayvolt.backend.repository;

import com.rayvolt.backend.model.RiderCategory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("PT-16")
class TripPolicyMigrationIT {
    @Test
    @Tag("PT-52")
    void migrationPreservesExistingPolicyAndTypeRestrictions() throws Exception {
        try (var postgres = new PostgreSQLContainer("postgres:18")) {
            postgres.start();
            Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                    .target("8").load().migrate();
            try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(),
                    postgres.getPassword()); var statement = connection.createStatement()) {
                statement.executeUpdate("""
                        INSERT INTO trip_policies VALUES
                        ('WORKER', '08:00:00', '18:00:00', 'Europe/Lisbon', 20, 45, 0.75)
                        """);
                statement.executeUpdate("INSERT INTO trip_policy_types VALUES ('WORKER', 'standard')");
                statement.executeUpdate("INSERT INTO scooters (id, type, hub_id, status) VALUES (9100, 'Standard', 1, 'IN_USE')");
                statement.executeUpdate("""
                        INSERT INTO trips (scooter_id, started_at, start_hub_id, start_odometer_km, max_minutes, overtime_rate)
                        VALUES (9100, TIMESTAMP WITH TIME ZONE '2026-12-08 12:00:00+00', 1, 0, 45, 0.75)
                        """);
                Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                        .load().migrate();
                try (var rows = statement.executeQuery("SELECT overtime_rate, rules_id FROM trips WHERE scooter_id = 9100")) {
                    assertThat(rows.next()).as("Migration preserves the legacy trip").isTrue();
                    assertThat(rows.getBigDecimal("overtime_rate")).as("Legacy pricing is kept on the trip")
                            .isEqualByComparingTo("0.75");
                    assertThat(rows.getObject("rules_id")).as("Legacy trips keep their original pricing fallback").isNull();
                }
                try (var rows = statement.executeQuery("SELECT * FROM trip_policies WHERE category = 'WORKER'")) {
                    assertThat(rows.next()).as("Configured worker policy remains present").isTrue();
                    assertThat(rows.getInt("max_minutes")).isEqualTo(45);
                    assertThat(rows.getTime("allowed_from").toLocalTime()).isEqualTo(java.time.LocalTime.of(8, 0));
                    assertThat(rows.getTime("allowed_until").toLocalTime()).isEqualTo(java.time.LocalTime.of(18, 0));
                }
                try (var rows = statement.executeQuery("SELECT scooter_type FROM trip_policy_types WHERE category = 'WORKER'")) {
                    var types = new ArrayList<String>();
                    while (rows.next()) types.add(rows.getString(1));
                    assertThat(types).as("Upgrade preserves configured type restrictions").containsExactly("standard");
                }
                try (var rows = statement.executeQuery("SELECT count(*) FROM trip_policies")) {
                    rows.next();
                    assertThat(rows.getInt(1)).as("Upgrade supplies missing categories").isEqualTo(RiderCategory.values().length);
                }
            }
        }
    }

    @Test
    void migrationsSeedEveryRiderCategoryWithoutADevelopmentProfile() throws Exception {
        try (var postgres = new PostgreSQLContainer("postgres:18")) {
            postgres.start();
            var flyway = Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(),
                    postgres.getPassword()).load();
            flyway.migrate();
            try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(),
                    postgres.getPassword()); var statement = connection.createStatement()) {
                try (var rows = statement.executeQuery("SELECT * FROM trip_policies ORDER BY category")) {
                    var categories = new ArrayList<String>();
                    while (rows.next()) {
                        categories.add(rows.getString("category"));
                        assertThat(rows.getTime("allowed_from").toLocalTime()).as("Default start of all-day access")
                                .isEqualTo(java.time.LocalTime.MIN);
                        assertThat(rows.getTime("allowed_until").toLocalTime()).as("Equal times allow all-day access")
                                .isEqualTo(java.time.LocalTime.MIN);
                        assertThat(rows.getString("time_zone")).isEqualTo("Europe/Lisbon");
                        assertThat(rows.getInt("max_minutes")).isEqualTo(30);
                    }
                    assertThat(categories).as("Every rider category has a default policy")
                            .containsExactlyInAnyOrderElementsOf(Arrays.stream(RiderCategory.values()).map(Enum::name).toList());
                }
                for (var category : RiderCategory.values()) {
                    try (var query = connection.prepareStatement("SELECT scooter_type FROM trip_policy_types WHERE category = ?")) {
                        query.setString(1, category.name());
                        try (var rows = query.executeQuery()) {
                            var types = new ArrayList<String>();
                            while (rows.next()) types.add(rows.getString(1));
                            assertThat(types).as("Default allowed types for %s", category)
                                    .containsExactlyInAnyOrder("standard", "cargo", "patrol");
                        }
                    }
                }
            }
            assertThat(flyway.migrate().migrationsExecuted).as("Restart does not reapply seed migrations").isZero();
        }
    }
}
