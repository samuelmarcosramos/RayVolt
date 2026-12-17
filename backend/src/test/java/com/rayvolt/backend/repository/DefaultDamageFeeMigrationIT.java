package com.rayvolt.backend.repository;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("PT-59")
class DefaultDamageFeeMigrationIT {

    @Test
    void aZeroDamageFeeSetByTheClientManagerIsKept() throws Exception {
        assertThat(damageFeesAfterUpgradeWithManagerFee("0.00")).containsExactly("0.00", "0.00");
    }

    @Test
    void aPositiveDamageFeeSetByTheClientManagerIsKept() throws Exception {
        assertThat(damageFeesAfterUpgradeWithManagerFee("30.00")).containsExactly("0.00", "30.00");
    }

    private List<String> damageFeesAfterUpgradeWithManagerFee(String fee) throws Exception {
        try (var postgres = new PostgreSQLContainer("postgres:18")) {
            postgres.start();
            Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                    .target("16").load().migrate();
            try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(),
                    postgres.getPassword()); var statement = connection.createStatement()) {
                try (var insert = connection.prepareStatement("""
                        INSERT INTO trip_rules (minimum_battery, grace_minutes, overtime_rate, no_hub_fee,
                                                damage_fee, speeding_fee, deposit_amount, changed_by, changed_at)
                        VALUES (10, 5, 0.50, 5.00, ?, 2.00, 20.00, 'synthetic-manager', CURRENT_TIMESTAMP)
                        """)) {
                    insert.setBigDecimal(1, new BigDecimal(fee));
                    insert.executeUpdate();
                }
                Flyway.configure().dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                        .load().migrate();
                var fees = new ArrayList<String>();
                try (var rows = statement.executeQuery("SELECT damage_fee FROM trip_rules ORDER BY id")) {
                    while (rows.next()) fees.add(rows.getBigDecimal(1).toPlainString());
                }
                return fees;
            }
        }
    }
}
