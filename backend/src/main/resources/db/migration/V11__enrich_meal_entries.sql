-- V11: enrich meal_entries with structured sources, units and an exact logging time.
--
-- RN-009: the logged nutritional values are a historical snapshot. This migration
-- never recalculates them from the live food or recipe catalog.
-- RN-010 / RN-014: no quantity, unit or equivalence is invented. Only rows with a
-- known positive grams value receive a gram quantity; everything else stays NULL.
-- The legacy logged_time VARCHAR(10) column is kept unchanged during the transition
-- and stays in sync with the new logged_at TIME column on the Java side.

ALTER TABLE meal_entries
    ADD COLUMN recipe_id BIGINT NULL AFTER food_item_id,
    ADD COLUMN meal_type VARCHAR(25) NOT NULL DEFAULT 'UNCLASSIFIED',
    ADD COLUMN quantity DECIMAL(10, 3) NULL,
    ADD COLUMN unit_id BIGINT NULL,
    ADD COLUMN unit_label VARCHAR(60) NULL,
    ADD COLUMN grams_equivalent DECIMAL(10, 3) NULL,
    ADD COLUMN source_type VARCHAR(20) NOT NULL DEFAULT 'LEGACY',
    ADD COLUMN logged_at TIME NOT NULL DEFAULT '12:00:00',
    ADD COLUMN updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    MODIFY COLUMN kcal DECIMAL(8, 2) NOT NULL,
    MODIFY COLUMN protein DECIMAL(8, 2) NOT NULL,
    MODIFY COLUMN carbs DECIMAL(8, 2) NOT NULL,
    MODIFY COLUMN fat DECIMAL(8, 2) NOT NULL,
    ADD CONSTRAINT chk_meal_entries_meal_type
        CHECK (meal_type IN ('BREAKFAST', 'LUNCH', 'DINNER', 'SNACK',
                             'PRE_WORKOUT', 'POST_WORKOUT', 'UNCLASSIFIED')),
    ADD CONSTRAINT chk_meal_entries_source_type
        CHECK (source_type IN ('FOOD', 'RECIPE', 'OFF_PLAN', 'QUICK_PLATE', 'LEGACY')),
    ADD CONSTRAINT fk_meal_entries_recipe
        FOREIGN KEY (recipe_id) REFERENCES recipes (id) ON DELETE SET NULL,
    ADD CONSTRAINT fk_meal_entries_unit
        FOREIGN KEY (unit_id) REFERENCES food_units (id) ON DELETE SET NULL;

-- Malformed legacy text must never break the migration: fall back to noon.
UPDATE meal_entries
SET logged_at = CASE
        WHEN logged_time IS NOT NULL
             AND TRIM(logged_time) REGEXP '^([01]?[0-9]|2[0-3]):[0-5][0-9](:[0-5][0-9])?$'
        THEN CAST(IF(CHAR_LENGTH(TRIM(logged_time)) = 5,
                     CONCAT(TRIM(logged_time), ':00'),
                     TRIM(logged_time)) AS TIME)
        ELSE TIME '12:00:00'
    END,
    source_type = CASE
        WHEN is_off_plan = 1 THEN 'OFF_PLAN'
        WHEN food_item_id IS NOT NULL AND is_off_plan = 0 THEN 'FOOD'
        ELSE 'LEGACY'
    END,
    updated_at = created_at;

-- Only a known positive gram weight becomes a structured gram quantity. The
-- LEFT JOIN supplies unit_id when V9 created the exact 'g' unit for that food.
UPDATE meal_entries me
    LEFT JOIN food_units u
        ON u.food_item_id = me.food_item_id AND u.label = 'g'
SET me.quantity = me.grams,
    me.grams_equivalent = me.grams,
    me.unit_label = 'g',
    me.unit_id = u.id
WHERE me.grams IS NOT NULL AND me.grams > 0;
