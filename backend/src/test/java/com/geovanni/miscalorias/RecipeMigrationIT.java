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
 * V1..V13 against a real MySQL 8.4. Hibernate schema validation is enabled, so a
 * successful context startup also proves the entities match the schema through V13.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "app.notifications.enabled=false"
})
class RecipeMigrationIT {

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void appliesEveryMigrationThroughV13() {
        assertThat(flyway.info().current()).isNotNull();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("13");
        assertThat(flyway.info().applied()).hasSize(13);
        assertThat(flyway.info().applied()).extracting(info -> info.getVersion().getVersion())
                .contains("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13");
    }

    @Test
    void createsRecipeTablesWithExactColumns() {
        assertThat(tableColumns("recipes")).containsExactlyInAnyOrder(
                "id|bigint|NO",
                "user_id|bigint|NO",
                "title|varchar(160)|NO",
                "description|text|YES",
                "total_weight_g|decimal(10,2)|NO",
                "portions|int|NO",
                "final_weight_g|decimal(10,2)|NO",
                "status|varchar(20)|NO",
                "created_at|datetime(6)|NO",
                "updated_at|datetime(6)|NO");

        assertThat(tableColumns("recipe_items")).containsExactlyInAnyOrder(
                "id|bigint|NO",
                "recipe_id|bigint|NO",
                "food_item_id|bigint|NO",
                "food_unit_id|bigint|NO",
                "quantity|decimal(10,3)|NO",
                "grams_equivalent|decimal(10,3)|NO",
                "nutritional_snapshot|json|NO");
    }

    @Test
    void declaresRangeAndStatusChecksForBothTables() {
        List<String> checks = jdbc.queryForList("""
                select constraint_name from information_schema.check_constraints
                where constraint_schema = database() and constraint_name like 'chk_recipe%'
                """, String.class);

        assertThat(checks).contains(
                "chk_recipes_portions",
                "chk_recipes_total_weight",
                "chk_recipes_final_weight",
                "chk_recipes_status",
                "chk_recipe_items_quantity",
                "chk_recipe_items_grams");
    }

    @Test
    void declaresForeignKeysWithTheExpectedDeleteRules() {
        assertThat(deleteRule("fk_recipes_user")).isEqualTo("CASCADE");
        assertThat(deleteRule("fk_recipe_items_recipe")).isEqualTo("CASCADE");
        assertThat(deleteRule("fk_recipe_items_food")).isEqualTo("RESTRICT");
        assertThat(deleteRule("fk_recipe_items_unit")).isEqualTo("RESTRICT");
    }

    @Test
    void leavesLegacyQuickPlatesUntouched() {
        assertThat(tableColumns("quick_plates")).containsExactlyInAnyOrder(
                "id|bigint|NO",
                "user_id|bigint|YES",
                "title|varchar(120)|NO",
                "subtitle|varchar(255)|YES",
                "kcal|decimal(6,2)|NO",
                "protein|decimal(6,2)|NO",
                "carbs|decimal(6,2)|NO",
                "fat|decimal(6,2)|NO",
                "created_at|datetime(6)|NO");

        Integer seedRows = jdbc.queryForObject("select count(*) from quick_plates", Integer.class);
        assertThat(seedRows).isGreaterThan(0);
    }

    private List<String> tableColumns(String tableName) {
        return jdbc.queryForList("""
                select concat(column_name, '|', column_type, '|', is_nullable)
                from information_schema.columns
                where table_schema = database() and table_name = ?
                """, String.class, tableName);
    }

    private String deleteRule(String constraintName) {
        return jdbc.queryForObject("""
                select delete_rule from information_schema.referential_constraints
                where constraint_schema = database() and constraint_name = ?
                """, String.class, constraintName);
    }
}
