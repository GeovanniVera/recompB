package com.geovanni.miscalorias;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Arrays;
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
 * V1..V13 against a real MySQL 8.4, with test-only legacy meal entries seeded
 * before V11, and the schema is now at V13. Hibernate schema validation is enabled, so a successful context
 * startup also proves the enriched MealEntry entity matches the migrated schema.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "app.notifications.enabled=false",
        "spring.flyway.locations=classpath:db/migration,classpath:db/test-migration"
})
class MealEntryMigrationIT {

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void appliesEveryMainMigrationThroughV13() {
        assertThat(flyway.info().current()).isNotNull();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("13");

        List<String> versions = Arrays.stream(flyway.info().applied())
                .map(info -> info.getVersion().getVersion())
                .toList();
        assertThat(versions).contains("3.1", "9.1");
        assertThat(versions.stream().filter(version -> !version.contains(".")).toList())
                .hasSize(13)
                .contains("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13");
    }

    @Test
    void addsAllEnrichmentColumnsWithTheExpectedTypes() {
        assertThat(mealEntryColumns()).contains(
                "recipe_id|bigint|YES",
                "meal_type|varchar(25)|NO",
                "quantity|decimal(10,3)|YES",
                "unit_id|bigint|YES",
                "unit_label|varchar(60)|YES",
                "grams_equivalent|decimal(10,3)|YES",
                "source_type|varchar(20)|NO",
                "logged_at|time|NO",
                "updated_at|datetime(6)|NO",
                "kcal|decimal(8,2)|NO",
                "protein|decimal(8,2)|NO",
                "carbs|decimal(8,2)|NO",
                "fat|decimal(8,2)|NO",
                "logged_time|varchar(10)|YES");
    }

    @Test
    void declaresSourceChecksAndSetNullForeignKeys() {
        List<String> checks = jdbc.queryForList("""
                select constraint_name from information_schema.check_constraints
                where constraint_schema = database()
                  and constraint_name in ('chk_meal_entries_meal_type', 'chk_meal_entries_source_type')
                """, String.class);
        assertThat(checks).contains("chk_meal_entries_meal_type", "chk_meal_entries_source_type");
        assertThat(deleteRule("fk_meal_entries_recipe")).isEqualTo("SET NULL");
        assertThat(deleteRule("fk_meal_entries_unit")).isEqualTo("SET NULL");
    }

    @Test
    void backfillsKnownGramsWithoutInventingAnythingElse() {
        Map<String, Object> row = jdbc.queryForMap("""
                select source_type, time_format(logged_at, '%H:%i:%s') as logged_at,
                       quantity, grams_equivalent, unit_label, unit_id, recipe_id,
                       logged_time, (updated_at = created_at) as timestamps_match
                from meal_entries where entry_name = 'Legacy food with grams'
                """);

        assertThat(row.get("source_type")).isEqualTo("FOOD");
        assertThat(row.get("logged_at")).isEqualTo("08:30:00");
        assertThat((BigDecimal) row.get("quantity")).isEqualByComparingTo("150.000");
        assertThat((BigDecimal) row.get("grams_equivalent")).isEqualByComparingTo("150.000");
        assertThat(row.get("unit_label")).isEqualTo("g");
        assertThat(row.get("unit_id")).isNotNull();
        assertThat(row.get("recipe_id")).isNull();
        assertThat(row.get("logged_time")).isEqualTo("08:30");
        assertThat(((Number) row.get("timestamps_match")).intValue()).isEqualTo(1);
    }

    @Test
    void malformedAndZeroGramRowsFallBackWithoutQuantities() {
        Map<String, Object> offPlan = jdbc.queryForMap("""
                select source_type, time_format(logged_at, '%H:%i:%s') as logged_at,
                       quantity, grams_equivalent, unit_label, unit_id, recipe_id, logged_time
                from meal_entries where entry_name = 'Legacy off plan malformed time'
                """);
        assertThat(offPlan.get("source_type")).isEqualTo("OFF_PLAN");
        assertThat(offPlan.get("logged_at")).isEqualTo("12:00:00");
        assertThat(offPlan.get("quantity")).isNull();
        assertThat(offPlan.get("grams_equivalent")).isNull();
        assertThat(offPlan.get("unit_label")).isNull();
        assertThat(offPlan.get("unit_id")).isNull();
        assertThat(offPlan.get("recipe_id")).isNull();
        assertThat(offPlan.get("logged_time")).isEqualTo("not-a-time");

        Map<String, Object> legacy = jdbc.queryForMap("""
                select source_type, time_format(logged_at, '%H:%i:%s') as logged_at,
                       quantity, grams_equivalent, unit_label, unit_id, recipe_id, logged_time
                from meal_entries where entry_name = 'Legacy zero grams invalid time'
                """);
        assertThat(legacy.get("source_type")).isEqualTo("LEGACY");
        assertThat(legacy.get("logged_at")).isEqualTo("12:00:00");
        assertThat(legacy.get("quantity")).isNull();
        assertThat(legacy.get("grams_equivalent")).isNull();
        assertThat(legacy.get("unit_label")).isNull();
        assertThat(legacy.get("unit_id")).isNull();
        assertThat(legacy.get("recipe_id")).isNull();
        assertThat(legacy.get("logged_time")).isEqualTo("25:99");
    }

    private List<String> mealEntryColumns() {
        return jdbc.queryForList("""
                select concat(column_name, '|', column_type, '|', is_nullable)
                from information_schema.columns
                where table_schema = database() and table_name = 'meal_entries'
                """, String.class);
    }

    private String deleteRule(String constraintName) {
        return jdbc.queryForObject("""
                select delete_rule from information_schema.referential_constraints
                where constraint_schema = database() and constraint_name = ?
                """, String.class, constraintName);
    }
}
