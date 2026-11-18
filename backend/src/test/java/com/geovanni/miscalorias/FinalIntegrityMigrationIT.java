package com.geovanni.miscalorias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.geovanni.miscalorias.nutritionplan.service.NutritionPlanService;
import com.geovanni.miscalorias.nutritionplan.web.dto.CreatePlanProposalRequest;
import com.geovanni.miscalorias.nutritionplan.web.dto.NutritionPlanResponse;
import com.geovanni.miscalorias.shared.web.ApiException;

/**
 * V1..V13 against a real MySQL 8.4 with Hibernate schema validation enabled, so
 * a successful context startup proves the NotificationLog entity matches the
 * migrated schema. Constraint existence and rejection are checked against the
 * live database; no test method is transactional because the concurrency case
 * needs two independent commits.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "app.notifications.enabled=false",
        "spring.flyway.locations=classpath:db/migration,classpath:db/test-migration"
})
class FinalIntegrityMigrationIT {

    private static final String BASE_USER_EMAIL = "geovanni.vera23@gmail.com";

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private NutritionPlanService nutritionPlanService;

    @Test
    void appliesAllMainMigrationsThroughV13() {
        assertThat(flyway.info().current()).isNotNull();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("13");

        List<String> mainVersions = Arrays.stream(flyway.info().applied())
                .map(info -> info.getVersion().getVersion())
                .filter(version -> !version.contains("."))
                .toList();
        assertThat(mainVersions).hasSize(13)
                .contains("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13");
    }

    @Test
    void declaresFinalUniqueKeysChecksAndDeleteRules() {
        assertThat(constraintNames("""
                select constraint_name from information_schema.table_constraints
                where constraint_schema = database() and constraint_type = 'UNIQUE'
                  and constraint_name in ('uk_notification_log_dedupe',
                                          'uk_app_users_telegram_chat_id',
                                          'uk_nutrition_plans_single_active')
                """)).contains("uk_notification_log_dedupe", "uk_app_users_telegram_chat_id",
                "uk_nutrition_plans_single_active");

        assertThat(constraintNames("""
                select constraint_name from information_schema.check_constraints
                where constraint_schema = database()
                  and constraint_name in ('chk_notification_log_status',
                      'chk_daily_logs_water_non_negative',
                      'chk_meal_entries_macros_non_negative',
                      'chk_meal_entries_quantity_positive',
                      'chk_meal_entries_source_consistency',
                      'chk_food_items_scope_owner',
                      'chk_user_profiles_height_positive')
                """)).contains("chk_notification_log_status", "chk_daily_logs_water_non_negative",
                "chk_meal_entries_macros_non_negative", "chk_meal_entries_quantity_positive",
                "chk_meal_entries_source_consistency", "chk_food_items_scope_owner",
                "chk_user_profiles_height_positive");

        assertThat(deleteRule("fk_notification_log_user")).isEqualTo("CASCADE");
        assertThat(deleteRule("fk_evaluations_plan")).isEqualTo("RESTRICT");
        assertThat(deleteRule("fk_recipe_items_food")).isEqualTo("RESTRICT");
    }

    @Test
    void rejectsNegativeWaterIntake() {
        Long userId = baseUserId();
        assertThatThrownBy(() -> jdbc.update("""
                insert into daily_logs (user_id, log_date, is_gym_day, water_ml, created_at, updated_at)
                values (?, '2099-01-01', 1, -1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, userId)).hasMessageContaining("chk_daily_logs_water_non_negative");
    }

    @Test
    void rejectsNegativeMealMacros() {
        Long dailyLogId = jdbc.queryForObject(
                "select id from daily_logs where log_date = '2020-01-02' limit 1", Long.class);
        assertThatThrownBy(() -> jdbc.update("""
                insert into meal_entries (daily_log_id, entry_name, kcal, protein, carbs, fat, created_at)
                values (?, 'Invalid negative kcal', -1, 0, 0, 0, UTC_TIMESTAMP(6))
                """, dailyLogId)).hasMessageContaining("chk_meal_entries_macros_non_negative");
    }

    @Test
    void rejectsInvalidNotificationStatus() {
        Long userId = baseUserId();
        assertThatThrownBy(() -> jdbc.update("""
                insert into notification_log (user_id, notification_type, dedupe_key, status, created_at)
                values (?, 'TEST', 'INVALID_STATUS_PROBE', 'BOGUS', UTC_TIMESTAMP(6))
                """, userId)).hasMessageContaining("chk_notification_log_status");
    }

    @Test
    void rejectsDuplicateTelegramChatId() {
        long chatId = 8_888_888_888L;
        Long firstUser = seedUser("final-integrity-chat-first@test.local", chatId);
        try {
            assertThatThrownBy(() -> seedUser("final-integrity-chat-second@test.local", chatId))
                    .hasMessageContaining("Duplicate entry");
        } finally {
            jdbc.update("delete from app_users where id = ?", firstUser);
        }
    }

    @Test
    void rejectsSystemFoodWithAnOwner() {
        Long userId = baseUserId();
        assertThatThrownBy(() -> jdbc.update("""
                insert into food_items
                    (user_id, name, state_tag, kcal_per_100g, protein_per_100g, carbs_per_100g,
                     fat_per_100g, scope, basis, created_at)
                values (?, 'Invalid system food', 'Pieza', 100, 1, 1, 1, 'SYSTEM', 'PER_100_G', UTC_TIMESTAMP(6))
                """, userId)).hasMessageContaining("chk_food_items_scope_owner");
    }

    @Test
    void rejectsImplausibleHeight() {
        Long userId = seedUser("final-integrity-height@test.local", null);
        try {
            assertThatThrownBy(() -> jdbc.update("""
                    insert into user_profiles
                        (user_id, sex, age, height_cm, current_weight_kg, gym_days_per_week,
                         activity_factor, deficit_pct, protein_per_kg, fat_per_kg, created_at, updated_at)
                    values (?, 'MALE', 30, 10, 70, 3, 1.48, 0.12, 2.00, 0.80, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                    """, userId)).hasMessageContaining("chk_user_profiles_height_positive");
        } finally {
            jdbc.update("delete from app_users where id = ?", userId);
        }
    }

    @Test
    void rejectsASecondActivePlanForTheSameUser() {
        Long userId = baseUserId();
        assertThat(jdbc.queryForObject(
                "select count(*) from nutrition_plans where user_id = ? and status = 'ACTIVE'",
                Integer.class, userId)).isEqualTo(1);

        assertThatThrownBy(() -> jdbc.update("""
                insert into nutrition_plans
                    (user_id, version, status, modality, equation, sex_used, age_at_calculation,
                     weight_reference_kg, height_cm, ger_kcal, activity_factor, get_kcal,
                     energy_adjustment_pct, target_kcal, protein_g, fat_g, carbs_g,
                     activity_snapshot, calculation_parameters, change_reason, valid_from, valid_to, created_at)
                select user_id, 999, 'ACTIVE', modality, equation, sex_used, age_at_calculation,
                       weight_reference_kg, height_cm, ger_kcal, activity_factor, get_kcal,
                       energy_adjustment_pct, target_kcal, protein_g, fat_g, carbs_g,
                       activity_snapshot, calculation_parameters, 'INTEGRITY_PROBE', UTC_TIMESTAMP(6), NULL,
                       UTC_TIMESTAMP(6)
                from nutrition_plans
                where user_id = ? and status = 'ACTIVE' limit 1
                """, userId)).hasMessageContaining("Duplicate entry");
    }

    @Test
    void concurrentConfirmationsOfTheSameProposalLeaveExactlyOneActivePlan() throws Exception {
        Long userId = seedUserWithProfile("final-integrity-concurrency@test.local");
        try {
            CreatePlanProposalRequest emptyRequest = new CreatePlanProposalRequest(
                    null, null, null, null, null, null, null,
                    null, null, null, null, null, null);
            NutritionPlanResponse first = nutritionPlanService.createProposal(userId, emptyRequest);
            NutritionPlanResponse second = nutritionPlanService.createProposal(userId, emptyRequest);
            assertThat(first.id()).isNotEqualTo(second.id());

            ExecutorService executor = Executors.newFixedThreadPool(2);
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            CountDownLatch done = new CountDownLatch(2);
            List<Throwable> failures = Collections.synchronizedList(new ArrayList<>());
            List<Long> confirmed = Collections.synchronizedList(new ArrayList<>());
            try {
                for (int attempt = 0; attempt < 2; attempt++) {
                    executor.submit(() -> {
                        ready.countDown();
                        try {
                            start.await();
                            nutritionPlanService.confirmProposal(userId, first.id(), "CONCURRENCY_TEST");
                            confirmed.add(first.id());
                        } catch (Throwable ex) {
                            failures.add(ex);
                        } finally {
                            done.countDown();
                        }
                    });
                }
                assertThat(ready.await(30, TimeUnit.SECONDS)).isTrue();
                start.countDown();
                assertThat(done.await(60, TimeUnit.SECONDS)).isTrue();
            } finally {
                executor.shutdownNow();
            }

            assertThat(confirmed).hasSize(1);
            assertThat(failures).hasSize(1);
            Throwable failure = failures.get(0);
            boolean controlledConflict = failure instanceof ApiException api
                    && api.getStatus() == HttpStatus.CONFLICT
                    && "plan_not_draft".equals(api.getCode());
            boolean dataIntegrityConflict = failure instanceof DataIntegrityViolationException;
            assertThat(controlledConflict || dataIntegrityConflict)
                    .as("expected a controlled plan conflict but got %s", failure)
                    .isTrue();

            List<Long> activePlanIds = jdbc.queryForList(
                    "select id from nutrition_plans where user_id = ? and status = 'ACTIVE'",
                    Long.class, userId);
            assertThat(activePlanIds).hasSize(1).contains(first.id());

            Integer activeVersion = jdbc.queryForObject(
                    "select version from nutrition_plans where user_id = ? and status = 'ACTIVE'",
                    Integer.class, userId);
            Integer draftVersion = jdbc.queryForObject(
                    "select version from nutrition_plans where user_id = ? and status = 'DRAFT'",
                    Integer.class, userId);
            assertThat(activeVersion).isEqualTo(1);
            assertThat(draftVersion).isNull();
            assertThat(activeVersion).isNotEqualTo(draftVersion);

            List<Integer> versions = jdbc.queryForList(
                    "select version from nutrition_plans where user_id = ? and version is not null",
                    Integer.class, userId);
            assertThat(versions).doesNotHaveDuplicates();
        } finally {
            jdbc.update("delete from app_users where id = ?", userId);
        }
    }

    private Long baseUserId() {
        return jdbc.queryForObject("select id from app_users where email = ?", Long.class, BASE_USER_EMAIL);
    }

    private Long seedUser(String email, Long chatId) {
        jdbc.update("""
                insert into app_users (email, display_name, telegram_chat_id, active, created_at, updated_at)
                values (?, 'Integrity test', ?, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, email, chatId);
        return jdbc.queryForObject("select id from app_users where email = ?", Long.class, email);
    }

    private Long seedUserWithProfile(String email) {
        Long userId = seedUser(email + UUID.randomUUID(), null);
        jdbc.update("""
                insert into user_profiles
                    (user_id, sex, age, height_cm, current_weight_kg, gym_days_per_week,
                     activity_factor, deficit_pct, protein_per_kg, fat_per_kg, created_at, updated_at)
                values (?, 'MALE', 30, 170.00, 70.00, 3, 1.48, 0.12, 2.00, 0.80,
                        UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, userId);
        return userId;
    }

    private List<String> constraintNames(String sql) {
        return jdbc.queryForList(sql, String.class);
    }

    private String deleteRule(String constraintName) {
        return jdbc.queryForObject("""
                select delete_rule from information_schema.referential_constraints
                where constraint_schema = database() and constraint_name = ?
                """, String.class, constraintName);
    }
}
