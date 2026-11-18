package com.geovanni.miscalorias;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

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
 * Verifies that V9 adds the catalog metadata and creates only the exact 'g'
 * unit, without ever interpreting ambiguous legacy quick amounts.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "app.notifications.enabled=false"
})
class FoodUnitMigrationIT {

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
        assertThat(flyway.info().applied()).hasSize(13);
        assertThat(flyway.info().applied()).extracting(info -> info.getVersion().getVersion())
                .contains("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13");
    }

    @Test
    void addsCatalogMetadataColumnsToFoodItems() {
        List<String> columns = jdbc.queryForList("""
                select column_name from information_schema.columns
                where table_schema = database() and table_name = 'food_items'
                """, String.class);

        assertThat(columns).contains("scope", "basis", "brand", "updated_at", "deleted_at");
    }

    @Test
    void backfillsScopeFromOwnershipAndKeepsLegacyBasis() {
        Integer globalRows = jdbc.queryForObject(
                "select count(*) from food_items where user_id is null", Integer.class);
        Integer customRows = jdbc.queryForObject(
                "select count(*) from food_items where user_id is not null", Integer.class);
        Integer globalWithScope = jdbc.queryForObject(
                "select count(*) from food_items where user_id is null and scope = 'SYSTEM'", Integer.class);
        Integer customWithScope = jdbc.queryForObject(
                "select count(*) from food_items where user_id is not null and scope = 'CUSTOM'", Integer.class);
        Integer legacyBasis = jdbc.queryForObject(
                "select count(*) from food_items where basis = 'PER_100_G'", Integer.class);
        Integer allRows = jdbc.queryForObject("select count(*) from food_items", Integer.class);
        Integer notDeleted = jdbc.queryForObject(
                "select count(*) from food_items where deleted_at is null", Integer.class);

        assertThat(globalRows).isGreaterThan(0);
        assertThat(globalWithScope).isEqualTo(globalRows);
        assertThat(customWithScope).isEqualTo(customRows);
        assertThat(legacyBasis).isEqualTo(allRows);
        assertThat(notDeleted).isEqualTo(allRows);
    }

    @Test
    void createsExactlyOneDefaultGramUnitPerLegacyFood() {
        Integer legacyFoods = jdbc.queryForObject("""
                select count(*) from food_items
                where basis = 'PER_100_G' and deleted_at is null
                """, Integer.class);
        Integer gramUnits = jdbc.queryForObject("""
                select count(*) from food_units
                where label = 'g' and is_default = 1 and grams_equivalent = 1.000
                """, Integer.class);
        Integer totalUnits = jdbc.queryForObject("select count(*) from food_units", Integer.class);
        Integer multipleDefaults = jdbc.queryForObject("""
                select count(*) from (
                    select food_item_id from food_units
                    where is_default = 1
                    group by food_item_id having count(*) > 1
                ) duplicates
                """, Integer.class);

        assertThat(legacyFoods).isGreaterThan(0);
        assertThat(gramUnits).isEqualTo(legacyFoods);
        assertThat(totalUnits).isEqualTo(legacyFoods);
        assertThat(multipleDefaults).isZero();
    }

    @Test
    void neverInterpretsAmbiguousQuickAmounts() {
        String eggsQuickGrams = jdbc.queryForObject("""
                select quick_grams_json from food_items
                where name = 'Huevo Entero' and state_tag = 'Pieza'
                """, String.class);
        Integer piezaUnits = jdbc.queryForObject("""
                select count(*) from food_units u
                join food_items f on f.id = u.food_item_id
                where f.name = 'Huevo Entero' and u.label = 'pieza'
                """, Integer.class);

        assertThat(eggsQuickGrams).isEqualTo("[1,2,3]");
        assertThat(piezaUnits).isZero();
    }

    @Test
    void declaresCheckConstraintsAndUnitKeys() {
        List<String> checks = jdbc.queryForList("""
                select constraint_name from information_schema.check_constraints
                where constraint_schema = database() and constraint_name like 'chk_food%'
                """, String.class);
        assertThat(checks).contains(
                "chk_food_items_scope",
                "chk_food_items_basis",
                "chk_food_units_grams",
                "chk_food_units_default");

        Integer uniqueKeys = jdbc.queryForObject("""
                select count(*) from information_schema.table_constraints
                where table_schema = database()
                  and table_name = 'food_units'
                  and constraint_type = 'UNIQUE'
                  and constraint_name = 'uk_food_units_item_label'
                """, Integer.class);
        Integer foreignKeys = jdbc.queryForObject("""
                select count(*) from information_schema.table_constraints
                where table_schema = database()
                  and table_name = 'food_units'
                  and constraint_type = 'FOREIGN KEY'
                  and constraint_name = 'fk_food_units_item'
                """, Integer.class);

        assertThat(uniqueKeys).isEqualTo(1);
        assertThat(foreignKeys).isEqualTo(1);
    }
}
