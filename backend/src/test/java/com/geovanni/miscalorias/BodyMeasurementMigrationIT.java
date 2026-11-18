package com.geovanni.miscalorias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.sql.Date;
import java.util.List;
import java.util.Map;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * V1..V13 against a real MySQL 8.4. A test-only migration seeded before V8 supplies
 * legacy check-ins, so the backfills are verified with actual rows rather than mocks.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "app.notifications.enabled=false",
        "spring.flyway.locations=classpath:db/migration,classpath:db/test-migration"
})
class BodyMeasurementMigrationIT {

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void appliesAllMigrations() {
        assertThat(flyway.info().current()).isNotNull();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("13");
        assertThat(flyway.info().applied()).extracting(info -> info.getVersion().getVersion())
                .contains("1", "2", "3", "3.1", "4", "5", "6", "7", "8", "9", "9.1", "10", "11", "12", "13");
    }

    @Test
    void migratesCheckInsOnTheirRealDateAndKeepsTheNewestRowPerDate() {
        Integer migrated = jdbc.queryForObject("""
                select count(*) from body_measurements
                where source = 'MIGRATED' and note in ('legacy-latest', 'legacy-second-date')
                """, Integer.class);
        assertThat(migrated).isEqualTo(2);

        List<Map<String, Object>> rows = jdbc.queryForList("""
                select bm.measured_on, bm.weight_kg, bm.waist_cm, bc.checkin_date, bc.note
                from body_measurements bm
                join biweekly_checkins bc on bc.user_id = bm.user_id and bc.checkin_date = bm.measured_on
                where bm.source = 'MIGRATED' and bm.note = bc.note
                """);
        assertThat(rows).hasSize(2);
        for (Map<String, Object> row : rows) {
            assertThat(((Date) row.get("measured_on")).toLocalDate())
                    .isEqualTo(((Date) row.get("checkin_date")).toLocalDate());
        }

        Map<String, Object> deduplicated = jdbc.queryForMap("""
                select weight_kg, waist_cm from body_measurements where measured_on = '2019-03-10'
                """);
        assertThat((BigDecimal) deduplicated.get("weight_kg")).isEqualByComparingTo("71.00");
        assertThat((BigDecimal) deduplicated.get("waist_cm")).isEqualByComparingTo("81.00");
    }

    @Test
    void backfillsCurrentProfileWeightOnTheMigrationDay() {
        Map<String, Object> row = jdbc.queryForMap("""
                select measured_on, weight_kg, source, note, created_at
                from body_measurements where note = 'MIGRATED_PROFILE_WEIGHT'
                """);
        Date migrationDay = jdbc.queryForObject("select current_date()", Date.class);

        assertThat(((Date) row.get("measured_on")).toLocalDate()).isEqualTo(migrationDay.toLocalDate());
        assertThat((BigDecimal) row.get("weight_kg")).isEqualByComparingTo("70.00");
        assertThat(row.get("source")).isEqualTo("MIGRATED");
        assertThat(row.get("created_at")).isNotNull();
    }

    @Test
    void neverDerivesMeasuredOnFromCreatedAt() {
        Integer fromCreatedAt = jdbc.queryForObject("""
                select count(*) from body_measurements
                where measured_on in ('2001-01-01', '2001-01-02', '2001-02-01')
                """, Integer.class);
        assertThat(fromCreatedAt).isZero();

        Integer matchesCheckinTimestamp = jdbc.queryForObject("""
                select count(*) from body_measurements bm
                join biweekly_checkins bc on bc.user_id = bm.user_id and bc.note = bm.note
                where bm.source = 'MIGRATED' and bm.measured_on = date(bc.created_at)
                """, Integer.class);
        assertThat(matchesCheckinTimestamp).isZero();
    }

    @Test
    void declaresUniquenessAndRangeConstraints() {
        Integer uniqueConstraints = jdbc.queryForObject("""
                select count(*) from information_schema.table_constraints
                where table_schema = database()
                  and table_name = 'body_measurements'
                  and constraint_type = 'UNIQUE'
                  and constraint_name = 'uk_body_measurements_user_date'
                """, Integer.class);
        assertThat(uniqueConstraints).isEqualTo(1);

        List<String> checks = jdbc.queryForList("""
                select constraint_name from information_schema.check_constraints
                where constraint_schema = database()
                  and constraint_name like 'chk_body_measurements_%'
                """, String.class);
        assertThat(checks).contains(
                "chk_body_measurements_source",
                "chk_body_measurements_weight",
                "chk_body_measurements_waist",
                "chk_body_measurements_hip",
                "chk_body_measurements_body_fat");
    }

    @Test
    void enforcesUniquenessSourceAndRangeAtTheDatabase() {
        Long userId = jdbc.queryForObject(
                "select id from app_users where email = 'geovanni.vera23@gmail.com'", Long.class);

        // MySQL 8.4 reports CHECK violations as uncategorized SQL exceptions, so
        // assert on the database's own error text rather than a Spring exception type.
        assertThatThrownBy(() -> jdbc.update("""
                insert into body_measurements (user_id, measured_on, weight_kg, source, created_at)
                values (?, '2019-03-10', 70.00, 'MANUAL', UTC_TIMESTAMP(6))
                """, userId)).hasMessageContaining("Duplicate entry");

        assertThatThrownBy(() -> jdbc.update("""
                insert into body_measurements (user_id, measured_on, weight_kg, source, created_at)
                values (?, '2019-05-01', 500.00, 'MANUAL', UTC_TIMESTAMP(6))
                """, userId)).hasMessageContaining("chk_body_measurements_weight");

        assertThatThrownBy(() -> jdbc.update("""
                insert into body_measurements (user_id, measured_on, weight_kg, source, created_at)
                values (?, '2019-05-02', 70.00, 'UNKNOWN', UTC_TIMESTAMP(6))
                """, userId)).hasMessageContaining("chk_body_measurements_source");
    }

    @Test
    void neverBackfillsPlanIdsIntoHistoricalDailyLogs() {
        Integer linked = jdbc.queryForObject(
                "select count(*) from daily_logs where plan_id is not null", Integer.class);

        assertThat(linked).isZero();
    }
}
