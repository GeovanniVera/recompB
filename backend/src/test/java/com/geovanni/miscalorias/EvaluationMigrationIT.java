package com.geovanni.miscalorias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Date;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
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
 * V1..V13 against a real MySQL 8.4 with Hibernate schema validation enabled.
 * Test-only migrations seed legacy check-ins so the V12 backfill is verified
 * with actual rows and its deduplication keeps the newest row per date.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "app.notifications.enabled=false",
        "spring.flyway.locations=classpath:db/migration,classpath:db/test-migration"
})
class EvaluationMigrationIT {

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void appliesAllMigrationsThroughV13() {
        assertThat(flyway.info().current()).isNotNull();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("13");
        assertThat(flyway.info().applied()).extracting(info -> info.getVersion().getVersion())
                .contains("1", "2", "3", "3.1", "4", "5", "6", "7", "8", "9", "9.1", "10", "11", "12", "13");

        List<String> mainVersions = Arrays.stream(flyway.info().applied())
                .map(info -> info.getVersion().getVersion())
                .filter(version -> !version.contains("."))
                .toList();
        assertThat(mainVersions).hasSize(13);
    }

    @Test
    void declaresTheExactColumnsConstraintsAndForeignKeyRules() {
        assertThat(jdbc.queryForList("""
                select column_name from information_schema.columns
                where table_schema = database() and table_name = 'evaluations'
                order by ordinal_position
                """, String.class)).containsExactly(
                "id", "user_id", "plan_id", "evaluated_on", "period_start", "period_end",
                "evaluation_status", "weight_start_avg", "weight_end_avg", "weight_change_pct",
                "adherence_pct", "recommendation", "decision", "decided_at", "note", "created_at");

        assertThat(jdbc.queryForList("""
                select constraint_name from information_schema.check_constraints
                where constraint_schema = database()
                  and constraint_name like 'chk_evaluations_%'
                """, String.class)).contains(
                "chk_evaluations_status", "chk_evaluations_decision", "chk_evaluations_period");

        Map<String, String> deleteRules = jdbc.query("""
                select rc.constraint_name, rc.delete_rule
                from information_schema.referential_constraints rc
                where rc.constraint_schema = database()
                  and rc.constraint_name in ('fk_evaluations_user', 'fk_evaluations_plan')
                """, resultSet -> {
            Map<String, String> rules = new LinkedHashMap<>();
            while (resultSet.next()) {
                rules.put(resultSet.getString(1), resultSet.getString(2));
            }
            return rules;
        });
        assertThat(deleteRules)
                .containsEntry("fk_evaluations_user", "CASCADE")
                .containsEntry("fk_evaluations_plan", "RESTRICT");
    }

    @Test
    void enforcesStatusDecisionAndPeriodAtTheDatabase() {
        Long userId = jdbc.queryForObject(
                "select id from app_users where email = 'geovanni.vera23@gmail.com'", Long.class);
        Long planId = jdbc.queryForObject(
                "select id from nutrition_plans where user_id = ? and status = 'ACTIVE'", Long.class, userId);

        assertThatThrownBy(() -> jdbc.update("""
                insert into evaluations
                    (user_id, plan_id, evaluated_on, period_start, period_end, evaluation_status, decision, created_at)
                values (?, ?, '2020-01-01', '2019-12-19', '2020-01-01', 'UNKNOWN', 'PENDING', UTC_TIMESTAMP(6))
                """, userId, planId)).hasMessageContaining("chk_evaluations_status");

        assertThatThrownBy(() -> jdbc.update("""
                insert into evaluations
                    (user_id, plan_id, evaluated_on, period_start, period_end, evaluation_status, decision, created_at)
                values (?, ?, '2020-01-01', '2019-12-19', '2020-01-01', 'MAINTAIN', 'UNKNOWN', UTC_TIMESTAMP(6))
                """, userId, planId)).hasMessageContaining("chk_evaluations_decision");

        assertThatThrownBy(() -> jdbc.update("""
                insert into evaluations
                    (user_id, plan_id, evaluated_on, period_start, period_end, evaluation_status, decision, created_at)
                values (?, ?, '2020-01-01', '2020-01-02', '2020-01-01', 'MAINTAIN', 'PENDING', UTC_TIMESTAMP(6))
                """, userId, planId)).hasMessageContaining("chk_evaluations_period");
    }

    @Test
    void keepsBiweeklyCheckinsIntact() {
        assertThat(jdbc.queryForList("""
                select column_name from information_schema.columns
                where table_schema = database() and table_name = 'biweekly_checkins'
                order by ordinal_position
                """, String.class)).containsExactly(
                "id", "user_id", "checkin_date", "weight_kg", "waist_cm",
                "green_days_pct", "clean_eating_pct", "note", "created_at");

        Integer seeded = jdbc.queryForObject("select count(*) from biweekly_checkins", Integer.class);
        assertThat(seeded).isEqualTo(4);
    }

    @Test
    void backfillsOneEvaluationPerLegacyDateWithoutInventingMeasurements() {
        Integer total = jdbc.queryForObject("select count(*) from evaluations", Integer.class);
        assertThat(total).isEqualTo(2);

        assertThat(jdbc.queryForObject(
                "select count(*) from evaluations where plan_id is null", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("""
                select count(*) from evaluations
                where evaluation_status not in ('REVIEW', 'INSUFFICIENT_DATA')
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "select count(*) from evaluations where decision <> 'PENDING'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("""
                select count(*) from evaluations
                where weight_start_avg is not null or weight_end_avg is not null
                   or weight_change_pct is not null or adherence_pct is not null
                   or recommendation is not null or decided_at is not null
                """, Integer.class)).isZero();

        Map<String, Object> deduplicated = jdbc.queryForMap("""
                select evaluated_on, period_start, period_end, plan_id, evaluation_status, decision, note
                from evaluations where evaluated_on = '2019-03-10'
                """);
        assertThat(((Date) deduplicated.get("evaluated_on")).toLocalDate())
                .isEqualTo(LocalDate.of(2019, 3, 10));
        assertThat(((Date) deduplicated.get("period_start")).toLocalDate())
                .isEqualTo(LocalDate.of(2019, 2, 25));
        assertThat(((Date) deduplicated.get("period_end")).toLocalDate())
                .isEqualTo(LocalDate.of(2019, 3, 10));
        assertThat(deduplicated.get("plan_id")).isNotNull();
        assertThat(deduplicated.get("evaluation_status")).isEqualTo("REVIEW");
        assertThat(deduplicated.get("decision")).isEqualTo("PENDING");
        assertThat(deduplicated.get("note")).isEqualTo("legacy-latest");

        Map<String, Object> secondDate = jdbc.queryForMap("""
                select evaluated_on, evaluation_status, decision, note
                from evaluations where evaluated_on = '2019-04-11'
                """);
        assertThat(secondDate.get("evaluation_status")).isEqualTo("REVIEW");
        assertThat(secondDate.get("decision")).isEqualTo("PENDING");
        assertThat(secondDate.get("note")).isEqualTo("legacy-second-date");
    }

    @Test
    void backfillSkipsUsersWithNoActivePlan() {
        assertThat(flyway.info().applied()).extracting(info -> info.getVersion().getVersion())
                .contains("11.1");

        Long userId = jdbc.queryForObject(
                "select u.id from app_users u where u.email = 'evaluation-no-active@example.test'",
                Long.class);
        assertThat(userId).isNotNull();
        assertThat(jdbc.queryForObject("""
                select count(*) from evaluations e
                join app_users u on u.id = e.user_id
                where u.email = 'evaluation-no-active@example.test'
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "select count(*) from evaluations where plan_id is null", Integer.class)).isZero();
    }
}
