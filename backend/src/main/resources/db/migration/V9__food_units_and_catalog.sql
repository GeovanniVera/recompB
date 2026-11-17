-- V9: food units and catalog metadata (RN-010 / RN-014).
--
-- Legacy quick_grams_json values (for example '[100,150,200]', '[1,2,3]' or
-- '[15,30]') are AMBIGUOUS: the application cannot tell whether they mean grams
-- or "piezas". RN-010/RN-014 forbid interpreting them, and "pieza" is NEVER
-- assumed to weigh 1 g. This migration therefore does NOT convert any quick
-- amount into a unit and does NOT change the nutritional basis of legacy rows.
-- It only adds metadata columns, backfills the unambiguous scope/updated_at
-- values, and creates one exact 'g' unit per PER_100_G food.

ALTER TABLE food_items
    ADD COLUMN scope VARCHAR(20) NOT NULL DEFAULT 'SYSTEM',
    ADD COLUMN basis VARCHAR(20) NOT NULL DEFAULT 'PER_100_G',
    ADD COLUMN brand VARCHAR(120) NULL,
    ADD COLUMN updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    ADD COLUMN deleted_at DATETIME(6) NULL,
    ADD KEY idx_food_items_deleted_at (deleted_at),
    ADD KEY idx_food_items_scope_user (scope, user_id),
    ADD CONSTRAINT chk_food_items_scope CHECK (scope IN ('SYSTEM', 'CUSTOM')),
    ADD CONSTRAINT chk_food_items_basis CHECK (basis IN ('PER_100_G', 'PER_100_ML'));

UPDATE food_items
SET scope = CASE WHEN user_id IS NULL THEN 'SYSTEM' ELSE 'CUSTOM' END;

UPDATE food_items
SET updated_at = created_at;

CREATE TABLE food_units (
    id BIGINT NOT NULL AUTO_INCREMENT,
    food_item_id BIGINT NOT NULL,
    label VARCHAR(60) NOT NULL,
    grams_equivalent DECIMAL(10, 3) NULL,
    is_default TINYINT(1) NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_food_units_item_label (food_item_id, label),
    KEY idx_food_units_item (food_item_id),
    CONSTRAINT chk_food_units_grams CHECK (grams_equivalent IS NULL OR grams_equivalent > 0),
    CONSTRAINT chk_food_units_default CHECK (is_default IN (0, 1)),
    CONSTRAINT fk_food_units_item
        FOREIGN KEY (food_item_id) REFERENCES food_items (id)
        ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

-- No other unit is inferred from quick_grams_json. Only the exact 'g' unit for
-- PER_100_G foods is created (every legacy row keeps the PER_100_G default).
-- The NOT EXISTS guard keeps the insert idempotent.
INSERT INTO food_units (food_item_id, label, grams_equivalent, is_default, created_at)
SELECT f.id, 'g', 1.000, 1, UTC_TIMESTAMP(6)
FROM food_items f
WHERE f.basis = 'PER_100_G'
  AND f.deleted_at IS NULL
  AND NOT EXISTS (
      SELECT 1 FROM food_units u
      WHERE u.food_item_id = f.id AND u.label = 'g'
  );
