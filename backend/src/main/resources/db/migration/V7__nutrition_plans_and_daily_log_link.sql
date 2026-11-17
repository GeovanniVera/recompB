-- V7: versioned nutrition plans + explicit link from the daily log.
--
-- A plan is a frozen snapshot of every input and every output of the metabolic
-- engine. `daily_logs.plan_id` points at the plan that was ACTIVE when the day
-- was created, so editing the profile later never rewrites history.
--
-- Note on `active_user_id`: the original design asked for a STORED generated
-- column, but MySQL 8.4 forbids a foreign key with ON DELETE CASCADE on the
-- base column of a STORED generated column (error 1215). A VIRTUAL generated
-- column keeps the exact same uniqueness guarantee while allowing the cascade,
-- and InnoDB supports a UNIQUE secondary index on it (verified on 8.4).

CREATE TABLE nutrition_plans (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    version INT NULL,
    status VARCHAR(20) NOT NULL,
    -- Exactly one ACTIVE row per user: the unique index below turns the status
    -- invariant into a database constraint instead of a service-only promise.
    active_user_id BIGINT GENERATED ALWAYS AS (
        CASE WHEN status = 'ACTIVE' THEN user_id ELSE NULL END
    ) VIRTUAL,
    modality VARCHAR(30) NOT NULL,
    equation VARCHAR(30) NOT NULL,
    sex_used VARCHAR(10) NOT NULL,
    age_at_calculation INT NOT NULL,
    weight_reference_kg DECIMAL(6, 2) NOT NULL,
    height_cm DECIMAL(5, 2) NOT NULL,
    ger_kcal INT NOT NULL,
    activity_factor DECIMAL(5, 4) NOT NULL,
    get_kcal INT NOT NULL,
    energy_adjustment_pct DECIMAL(5, 4) NOT NULL,
    target_kcal INT NOT NULL,
    protein_g INT NOT NULL,
    fat_g INT NOT NULL,
    carbs_g INT NOT NULL,
    activity_snapshot JSON NOT NULL,
    calculation_parameters JSON NOT NULL,
    change_reason VARCHAR(255) NULL,
    valid_from DATETIME(6) NULL,
    valid_to DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_nutrition_plans_single_active (active_user_id),
    -- Multiple NULL versions (DRAFT/CANCELLED) coexist in MySQL; two confirmed
    -- versions for the same user can never collide.
    UNIQUE KEY uk_nutrition_plans_user_version (user_id, version),
    CONSTRAINT fk_nutrition_plans_user
        FOREIGN KEY (user_id) REFERENCES app_users (id)
        ON DELETE CASCADE,
    CONSTRAINT chk_nutrition_plans_status
        CHECK (status IN ('DRAFT', 'ACTIVE', 'SUPERSEDED', 'CANCELLED')),
    CONSTRAINT chk_nutrition_plans_modality
        CHECK (modality IN ('RECOMPOSITION', 'FAT_LOSS', 'BULKING', 'MAINTENANCE')),
    CONSTRAINT chk_nutrition_plans_equation
        CHECK (equation IN ('MIFFLIN_ST_JEOR', 'HARRIS_BENEDICT')),
    CONSTRAINT chk_nutrition_plans_sex
        CHECK (sex_used IN ('MALE', 'FEMALE'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

ALTER TABLE daily_logs
    ADD COLUMN plan_id BIGINT NULL AFTER log_date,
    ADD KEY idx_daily_logs_plan (plan_id),
    ADD CONSTRAINT fk_daily_logs_plan
        FOREIGN KEY (plan_id) REFERENCES nutrition_plans (id)
        ON DELETE RESTRICT;

-- Safe backfill: a version 1 ACTIVE plan is created only when the legacy
-- profile has every input the engine needs. The math mirrors the legacy
-- ProfileService (Mifflin-St Jeor with the stored activity factor and deficit),
-- so the migrated plan reproduces exactly what the app showed before V7.
-- No daily_log row is rewritten: historical days keep plan_id NULL instead of
-- being retroactively assigned a plan that did not exist back then.
INSERT INTO nutrition_plans (
    user_id, version, status, modality, equation, sex_used, age_at_calculation,
    weight_reference_kg, height_cm, ger_kcal, activity_factor, get_kcal,
    energy_adjustment_pct, target_kcal, protein_g, fat_g, carbs_g,
    activity_snapshot, calculation_parameters, change_reason, valid_from, valid_to, created_at)
SELECT computed.user_id,
       1,
       'ACTIVE',
       'RECOMPOSITION',
       'MIFFLIN_ST_JEOR',
       computed.sex,
       computed.age_years,
       computed.weight_kg,
       computed.height_cm,
       computed.ger_kcal,
       computed.activity_factor,
       computed.get_kcal,
       computed.energy_adjustment_pct,
       computed.target_kcal,
       computed.protein_g,
       computed.fat_g,
       GREATEST(0, CAST(ROUND((computed.target_kcal - computed.protein_g * 4 - computed.fat_g * 9) / 4, 0) AS SIGNED)),
       JSON_OBJECT(
           'source', 'MIGRATED_LEGACY_PROFILE',
           'dailyActivityLevel', 'LEGACY',
           'trainingDaysPerWeek', computed.gym_days,
           'trainingMinutes', CASE WHEN computed.gym_days = 0 THEN 0 ELSE 60 END,
           'trainingIntensity', 'LEGACY',
           'trainingType', 'LEGACY'),
       JSON_OBJECT(
           'source', 'MIGRATED_LEGACY_PROFILE',
           'equation', 'MIFFLIN_ST_JEOR',
           'sex', computed.sex,
           'age', computed.age_years,
           'weightReferenceKg', computed.weight_kg,
           'heightCm', computed.height_cm,
           'activityFactor', computed.activity_factor,
           'deficitPct', computed.deficit_pct,
           'proteinPerKg', computed.protein_per_kg,
           'fatPerKg', computed.fat_per_kg),
       'MIGRATED_LEGACY_PROFILE',
       UTC_TIMESTAMP(6),
       NULL,
       UTC_TIMESTAMP(6)
FROM (
    SELECT up.user_id,
           up.sex,
           source.age_years,
           up.current_weight_kg AS weight_kg,
           up.height_cm,
           up.gym_days_per_week AS gym_days,
           up.activity_factor,
           up.deficit_pct,
           up.protein_per_kg,
           up.fat_per_kg,
           CAST(ROUND(source.ger_raw, 0) AS SIGNED) AS ger_kcal,
           CAST(ROUND(source.ger_raw * up.activity_factor, 0) AS SIGNED) AS get_kcal,
           CAST(ROUND(source.ger_raw * up.activity_factor * (1 - up.deficit_pct), 0) AS SIGNED) AS target_kcal,
           CAST(-up.deficit_pct AS DECIMAL(5, 4)) AS energy_adjustment_pct,
           CAST(ROUND(up.protein_per_kg * up.current_weight_kg, 0) AS SIGNED) AS protein_g,
           CAST(ROUND(up.fat_per_kg * up.current_weight_kg, 0) AS SIGNED) AS fat_g
    FROM user_profiles up
    JOIN (
        SELECT id,
               CASE WHEN birth_date IS NOT NULL
                        THEN TIMESTAMPDIFF(YEAR, birth_date, CURDATE())
                    ELSE age END AS age_years,
               10 * current_weight_kg + 6.25 * height_cm
                   - 5 * (CASE WHEN birth_date IS NOT NULL
                                   THEN TIMESTAMPDIFF(YEAR, birth_date, CURDATE())
                               ELSE age END)
                   + (CASE WHEN sex = 'MALE' THEN 5 ELSE -161 END) AS ger_raw
        FROM user_profiles
    ) source ON source.id = up.id
    WHERE up.sex IN ('MALE', 'FEMALE')
      AND up.height_cm IS NOT NULL
      AND up.current_weight_kg IS NOT NULL
      AND up.activity_factor IS NOT NULL
      AND up.deficit_pct IS NOT NULL
      AND up.protein_per_kg IS NOT NULL
      AND up.fat_per_kg IS NOT NULL
      AND (up.birth_date IS NOT NULL OR up.age > 0)
      AND (CASE WHEN up.birth_date IS NOT NULL
                    THEN TIMESTAMPDIFF(YEAR, up.birth_date, CURDATE())
                ELSE up.age END) > 0
      AND NOT EXISTS (SELECT 1 FROM nutrition_plans np WHERE np.user_id = up.user_id)
) computed;
