-- V10: recipe domain. These are independent new tables; quick_plates is left
-- intentionally untouched for the legacy read-only flow. Phase 8 (V11) later
-- enriched meal_entries while keeping quick_plates and logged_time unchanged.

CREATE TABLE recipes (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    title VARCHAR(160) NOT NULL,
    description TEXT NULL,
    total_weight_g DECIMAL(10, 2) NOT NULL,
    portions INT NOT NULL,
    final_weight_g DECIMAL(10, 2) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_recipes_user_status (user_id, status),
    CONSTRAINT chk_recipes_portions CHECK (portions >= 1),
    CONSTRAINT chk_recipes_total_weight CHECK (total_weight_g > 0),
    CONSTRAINT chk_recipes_final_weight CHECK (final_weight_g > 0),
    CONSTRAINT chk_recipes_status CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    CONSTRAINT fk_recipes_user
        FOREIGN KEY (user_id) REFERENCES app_users (id)
        ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

CREATE TABLE recipe_items (
    id BIGINT NOT NULL AUTO_INCREMENT,
    recipe_id BIGINT NOT NULL,
    food_item_id BIGINT NOT NULL,
    food_unit_id BIGINT NOT NULL,
    quantity DECIMAL(10, 3) NOT NULL,
    grams_equivalent DECIMAL(10, 3) NOT NULL,
    nutritional_snapshot JSON NOT NULL,
    PRIMARY KEY (id),
    KEY idx_recipe_items_recipe (recipe_id),
    CONSTRAINT chk_recipe_items_quantity CHECK (quantity > 0),
    CONSTRAINT chk_recipe_items_grams CHECK (grams_equivalent > 0),
    CONSTRAINT fk_recipe_items_recipe
        FOREIGN KEY (recipe_id) REFERENCES recipes (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_recipe_items_food
        FOREIGN KEY (food_item_id) REFERENCES food_items (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_recipe_items_unit
        FOREIGN KEY (food_unit_id) REFERENCES food_units (id)
        ON DELETE RESTRICT
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;
