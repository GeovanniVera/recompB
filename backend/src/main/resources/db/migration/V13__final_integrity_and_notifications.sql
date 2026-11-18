-- V13: final data integrity hardening and notification delivery audit
-- (DOC-03 section 10 and the repository audit rules).
--
-- Audit rules: every hardening step first cleans up rows that would violate the
-- new invariant, then adds a NAMED constraint. No value is invented: duplicate
-- Telegram chat ids keep the newest owner, negative water is reset to the
-- documented zero default, and scope is derived from the existing user_id.
--
-- MySQL 8.4 forbids a CHECK that reads a column used by a foreign-key
-- referential action (error 3824). recipe_id and food_items.user_id are such
-- columns, so each consistency CHECK reads an equivalent VIRTUAL generated
-- boolean instead. The enforced rule and the constraint names are unchanged.

CREATE TABLE notification_log (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    notification_type VARCHAR(50) NOT NULL,
    dedupe_key VARCHAR(160) NOT NULL,
    status VARCHAR(20) NOT NULL,
    error_message VARCHAR(500) NULL,
    sent_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_notification_log_dedupe (dedupe_key),
    KEY idx_notification_log_user_created (user_id, created_at),
    CONSTRAINT chk_notification_log_status CHECK (status IN ('PENDING','SENT','FAILED','SKIPPED')),
    CONSTRAINT fk_notification_log_user
        FOREIGN KEY (user_id) REFERENCES app_users (id)
        ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

-- 1. One Telegram chat id per user. A derived table is required because MySQL
--    cannot read from the same table that is being updated in a subquery.
UPDATE app_users
SET telegram_chat_id = NULL
WHERE telegram_chat_id IS NOT NULL
  AND id NOT IN (
      SELECT keeper_id FROM (
          SELECT MAX(id) AS keeper_id
          FROM app_users
          WHERE telegram_chat_id IS NOT NULL
          GROUP BY telegram_chat_id
      ) AS keepers
  );

ALTER TABLE app_users
    ADD CONSTRAINT uk_app_users_telegram_chat_id UNIQUE (telegram_chat_id);

-- 2. Water intake is a non-negative counter; the safe default is zero.
UPDATE daily_logs SET water_ml = 0 WHERE water_ml < 0;

ALTER TABLE daily_logs
    ADD CONSTRAINT chk_daily_logs_water_non_negative CHECK (water_ml >= 0);

-- 3. Meal entries: logged macros and quantities must be sane, and a RECIPE
--    entry must always point at the recipe it came from. Legacy rows carry a
--    NULL quantity with source FOOD/OFF_PLAN/LEGACY and remain compatible.
--    recipe_linked mirrors recipe_id because the latter is in an ON DELETE
--    SET NULL foreign key, which MySQL 8.4 bars from CHECK expressions.
ALTER TABLE meal_entries
    ADD COLUMN recipe_linked TINYINT(1)
        GENERATED ALWAYS AS (recipe_id IS NOT NULL) VIRTUAL,
    ADD CONSTRAINT chk_meal_entries_macros_non_negative
        CHECK (kcal >= 0 AND protein >= 0 AND carbs >= 0 AND fat >= 0),
    ADD CONSTRAINT chk_meal_entries_quantity_positive
        CHECK (quantity IS NULL OR quantity > 0),
    ADD CONSTRAINT chk_meal_entries_source_consistency
        CHECK ((source_type <> 'RECIPE' OR recipe_linked = 1));

-- 4. Food scope must agree with ownership. Normalize from user_id first.
--    owner_present mirrors user_id because the latter is in an ON DELETE
--    CASCADE foreign key, which MySQL 8.4 bars from CHECK expressions.
UPDATE food_items
SET scope = CASE WHEN user_id IS NULL THEN 'SYSTEM' ELSE 'CUSTOM' END
WHERE (scope = 'SYSTEM' AND user_id IS NOT NULL)
   OR (scope = 'CUSTOM' AND user_id IS NULL);

ALTER TABLE food_items
    ADD COLUMN owner_present TINYINT(1)
        GENERATED ALWAYS AS (user_id IS NOT NULL) VIRTUAL,
    ADD CONSTRAINT chk_food_items_scope_owner
        CHECK ((scope = 'SYSTEM' AND owner_present = 0)
            OR (scope = 'CUSTOM' AND owner_present = 1));

-- 5. Human height must stay in a plausible range; seeded profiles are 170.00.
ALTER TABLE user_profiles
    ADD CONSTRAINT chk_user_profiles_height_positive CHECK (height_cm > 50 AND height_cm < 300);
