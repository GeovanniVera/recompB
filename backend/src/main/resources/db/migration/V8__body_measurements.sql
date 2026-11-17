-- Body measurements: one consolidated, dated measurement per user per day.
-- Legacy data is migrated from fortnightly check-ins and from the profile weight.
-- All timestamps are UTC (DATETIME(6)), matching the rest of the schema.

CREATE TABLE body_measurements (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    measured_on DATE NOT NULL,
    weight_kg DECIMAL(5, 2) NOT NULL,
    waist_cm DECIMAL(5, 2) NULL,
    hip_cm DECIMAL(5, 2) NULL,
    body_fat_pct DECIMAL(4, 2) NULL,
    note VARCHAR(500) NULL,
    source VARCHAR(20) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_body_measurements_user_date (user_id, measured_on),
    CONSTRAINT chk_body_measurements_source
        CHECK (source IN ('MANUAL', 'MIGRATED', 'DEVICE')),
    CONSTRAINT chk_body_measurements_weight
        CHECK (weight_kg > 20 AND weight_kg < 400),
    CONSTRAINT chk_body_measurements_waist
        CHECK (waist_cm IS NULL OR (waist_cm > 30 AND waist_cm < 300)),
    CONSTRAINT chk_body_measurements_hip
        CHECK (hip_cm IS NULL OR (hip_cm > 30 AND hip_cm < 300)),
    CONSTRAINT chk_body_measurements_body_fat
        CHECK (body_fat_pct IS NULL OR (body_fat_pct >= 2 AND body_fat_pct <= 70)),
    CONSTRAINT fk_body_measurements_user
        FOREIGN KEY (user_id) REFERENCES app_users (id)
        ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

-- Backfill 1: legacy check-ins. When several rows share a date, the most recent
-- row (largest id) wins. measured_on comes from checkin_date, never from created_at.
-- Range guards keep legacy outliers from violating the new CHECK constraints.
INSERT INTO body_measurements
    (user_id, measured_on, weight_kg, waist_cm, hip_cm, body_fat_pct, note, source, created_at)
SELECT bc.user_id,
       bc.checkin_date,
       bc.weight_kg,
       bc.waist_cm,
       NULL,
       NULL,
       bc.note,
       'MIGRATED',
       bc.created_at
FROM biweekly_checkins bc
JOIN (
    SELECT user_id, checkin_date, MAX(id) AS max_id
    FROM biweekly_checkins
    GROUP BY user_id, checkin_date
) newest ON newest.max_id = bc.id
WHERE bc.weight_kg > 20 AND bc.weight_kg < 400
  AND (bc.waist_cm IS NULL OR (bc.waist_cm > 30 AND bc.waist_cm < 300));

-- Backfill 2: current profile weight. measured_on is always the migration day
-- (CURRENT_DATE()), never user_profiles.created_at. The NOT EXISTS guard covers
-- rows already inserted by backfill 1 for the same user and date.
INSERT INTO body_measurements
    (user_id, measured_on, weight_kg, waist_cm, hip_cm, body_fat_pct, note, source, created_at)
SELECT up.user_id,
       CURRENT_DATE(),
       up.current_weight_kg,
       NULL,
       NULL,
       NULL,
       'MIGRATED_PROFILE_WEIGHT',
       'MIGRATED',
       UTC_TIMESTAMP(6)
FROM user_profiles up
WHERE up.current_weight_kg IS NOT NULL
  AND up.current_weight_kg > 20 AND up.current_weight_kg < 400
  AND NOT EXISTS (
      SELECT 1
      FROM body_measurements bm
      WHERE bm.user_id = up.user_id
        AND bm.measured_on = CURRENT_DATE()
  );
