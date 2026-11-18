package com.geovanni.miscalorias;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
 * Runs V1..V13 against a real MySQL 8.4 and asks Hibernate to validate every
 * entity against the resulting schema. Skipped when Docker is not available so
 * a plain {@code mvn verify} on a laptop without Docker still succeeds.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "app.notifications.enabled=false"
})
class FlywayMigrationIT {

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void appliesEveryMigrationIncludingV13() {
        assertThat(flyway.info().current()).isNotNull();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("13");
        assertThat(flyway.info().applied()).hasSize(13);
        assertThat(flyway.info().applied()).extracting(info -> info.getVersion().getVersion())
                .contains("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13");
    }

    @Test
    void addsNullableBirthDateWithoutInventingValues() {
        Integer nullBirthDates = jdbc.queryForObject(
                "select count(*) from user_profiles where birth_date is null", Integer.class);
        Integer rows = jdbc.queryForObject("select count(*) from user_profiles", Integer.class);

        assertThat(rows).isGreaterThan(0);
        assertThat(nullBirthDates).isEqualTo(rows);
    }

    @Test
    void backfillsOneLegacyActivityProfilePerUserProfile() {
        Integer activityRows = jdbc.queryForObject("select count(*) from activity_profiles", Integer.class);
        Integer profileRows = jdbc.queryForObject("select count(*) from user_profiles", Integer.class);

        assertThat(activityRows).isEqualTo(profileRows);

        Map<String, Object> row = jdbc.queryForMap("""
                select ap.daily_activity_level, ap.training_days_per_week, ap.training_minutes,
                       ap.training_intensity, ap.training_type, ap.valid_from, ap.valid_to,
                       up.gym_days_per_week, up.created_at
                from activity_profiles ap
                join user_profiles up on up.user_id = ap.user_id
                where ap.valid_to is null
                """);

        assertThat(row.get("daily_activity_level")).isEqualTo("LEGACY");
        assertThat(((Number) row.get("training_days_per_week")).intValue())
                .isEqualTo(((Number) row.get("gym_days_per_week")).intValue());
        int expectedMinutes = ((Number) row.get("gym_days_per_week")).intValue() == 0 ? 0 : 60;
        assertThat(((Number) row.get("training_minutes")).intValue()).isEqualTo(expectedMinutes);
        assertThat(row.get("training_intensity")).isEqualTo("LEGACY");
        assertThat(row.get("training_type")).isEqualTo("LEGACY");
        assertThat(row.get("valid_to")).isNull();
        assertThat(((Date) row.get("valid_from")).toLocalDate())
                .isEqualTo(toLocalDate(row.get("created_at")));
    }

    @Test
    void backfillsAnActiveVersionOnePlanForEveryValidLegacyProfile() {
        Integer validProfiles = jdbc.queryForObject("""
                select count(*) from user_profiles
                where sex in ('MALE', 'FEMALE')
                  and height_cm is not null and current_weight_kg is not null
                  and activity_factor is not null and deficit_pct is not null
                  and protein_per_kg is not null and fat_per_kg is not null
                  and (birth_date is not null or age > 0)
                """, Integer.class);
        Integer migratedPlans = jdbc.queryForObject(
                "select count(*) from nutrition_plans where change_reason = 'MIGRATED_LEGACY_PROFILE'",
                Integer.class);

        assertThat(migratedPlans).isEqualTo(validProfiles);

        Map<String, Object> row = jdbc.queryForMap("""
                select version, status, modality, equation, sex_used,
                       valid_from, valid_to, target_kcal, protein_g, fat_g, carbs_g
                from nutrition_plans
                where change_reason = 'MIGRATED_LEGACY_PROFILE'
                """);

        assertThat(((Number) row.get("version")).intValue()).isEqualTo(1);
        assertThat(row.get("status")).isEqualTo("ACTIVE");
        assertThat(row.get("modality")).isEqualTo("RECOMPOSITION");
        assertThat(row.get("equation")).isEqualTo("MIFFLIN_ST_JEOR");
        assertThat(row.get("sex_used")).isEqualTo("MALE");
        assertThat(row.get("valid_from")).isNotNull();
        assertThat(row.get("valid_to")).isNull();
        assertThat(((Number) row.get("target_kcal")).intValue()).isGreaterThan(0);
        assertThat(((Number) row.get("protein_g")).intValue()).isEqualTo(140);
        assertThat(((Number) row.get("fat_g")).intValue()).isEqualTo(56);
        assertThat(((Number) row.get("carbs_g")).intValue()).isEqualTo(269);
    }

    @Test
    void neverBackfillsPlanIdsIntoHistoricalDailyLogs() {
        Integer linked = jdbc.queryForObject(
                "select count(*) from daily_logs where plan_id is not null", Integer.class);

        assertThat(linked).isZero();
    }

    /** MySQL DATETIME may surface as Timestamp or LocalDateTime depending on the driver. */
    private static LocalDate toLocalDate(Object value) {
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toLocalDateTime().toLocalDate();
        }
        if (value instanceof LocalDateTime dateTime) {
            return dateTime.toLocalDate();
        }
        if (value instanceof Date date) {
            return date.toInstant().atZone(java.time.ZoneOffset.UTC).toLocalDate();
        }
        throw new IllegalArgumentException("Unexpected date value: " + value);
    }
}
