package com.rayvolt.backend.support;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import org.springframework.jdbc.core.simple.JdbcClient;

public final class BillingTestData {
    private BillingTestData() { }
    public static void clear(JdbcClient jdbc) {
        jdbc.sql("DELETE FROM trips WHERE scooter_id IN (99101,99102)").update();
        jdbc.sql("DELETE FROM scooters WHERE id IN (99101,99102)").update();
        jdbc.sql("DELETE FROM trip_riders WHERE id IN (99101,99102)").update();
        jdbc.sql("DELETE FROM users WHERE id IN (99101,99102)").update();
    }
    public static void seed(JdbcClient jdbc) {
        clear(jdbc);
        jdbc.sql("INSERT INTO scooters (id,type,hub_id,status) VALUES (99101,'Standard',1,'AVAILABLE'), (99102,'Cargo',2,'AVAILABLE')").update();
        jdbc.sql("INSERT INTO users (id,name,email,password_hash,role) VALUES (99101,'Billing worker','billing-worker@rayvolt.test','no-login','USER'),(99102,'Billing guard','billing-guard@rayvolt.test','no-login','USER')").update();
        jdbc.sql("INSERT INTO trip_riders (id,category,enabled) VALUES (99101,'WORKER',true),(99102,'SECURITY_GUARD',true)").update();
        trip(jdbc, 99101, 99101L, 1, "2026-12-01T00:00:00Z", "2.5", "0.10", false);
        trip(jdbc, 99101, 99101L, 1, "2026-12-20T12:00:00Z", "0.05", "0.10", false);
        trip(jdbc, 99102, 99102L, 2, "2026-12-31T23:59:59.999999Z", "3", "0.20", false);
        trip(jdbc, 99102, null, 1, "2026-12-08T12:00:00Z", "1", "0.10", false);
        trip(jdbc, 99101, 99101L, 1, "2026-11-30T23:59:59.999999Z", "4", "0.30", false);
        trip(jdbc, 99101, 99101L, 1, "2027-01-01T00:00:00Z", "100", "0.10", false);
        trip(jdbc, 99101, 99101L, 1, null, "99", null, false);
        trip(jdbc, 99101, 99101L, 1, "2026-12-09T12:00:00Z", "99", "0.10", true);
    }
    private static void trip(JdbcClient jdbc, long scooter, Long rider, long hub, String end, String km, String rate, boolean cancelled) {
        jdbc.sql("""
                INSERT INTO trips (scooter_id,rider_id,started_at,start_hub_id,start_odometer_km,max_minutes,overtime_rate,
                    ended_at,km_ridden,client_price_per_km,cancelled_at,no_hub_charge)
                VALUES (:scooter,:rider,'2025-01-01T00:00:00Z',:hub,0,30,0.50,:end,:km,:rate,:cancelled,5.00)
                """).param("scooter",scooter).param("rider",rider).param("hub",hub)
                .param("end",end == null ? null : OffsetDateTime.parse(end)).param("km",new BigDecimal(km))
                .param("rate",rate == null ? null : new BigDecimal(rate))
                .param("cancelled",cancelled ? OffsetDateTime.parse("2026-12-09T12:00:00Z") : null).update();
    }
}
