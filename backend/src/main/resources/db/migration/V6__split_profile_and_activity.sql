-- V6: split the physical profile from the activity profile (phase 1).
--
-- user_profiles keeps every legacy column so the existing ProfileService,
-- DailyLogService, AnalyticsService and NotificationScheduler keep working
-- unchanged. Activity moves to its own versioned table: the row with
-- valid_to IS NULL is the current one, older rows are immutable history.

ALTER TABLE user_profiles
    ADD COLUMN birth_date DATE NULL AFTER sex;

CREATE TABLE activity_profiles (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    daily_activity_level VARCHAR(30) NOT NULL,
    training_days_per_week INT NOT NULL,
    training_minutes INT NOT NULL,
    training_intensity VARCHAR(30) NOT NULL,
    training_type VARCHAR(30) NOT NULL,
    valid_from DATE NOT NULL,
    valid_to DATE NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_activity_profiles_user_valid (user_id, valid_to, valid_from),
    CONSTRAINT fk_activity_profiles_user
        FOREIGN KEY (user_id) REFERENCES app_users (id)
        ON DELETE CASCADE,
    CONSTRAINT chk_activity_profiles_level
        CHECK (daily_activity_level IN ('SEDENTARY', 'LIGHT', 'MODERATE', 'ACTIVE', 'VERY_ACTIVE', 'LEGACY')),
    CONSTRAINT chk_activity_profiles_intensity
        CHECK (training_intensity IN ('LOW', 'MODERATE', 'HIGH', 'LEGACY')),
    CONSTRAINT chk_activity_profiles_type
        CHECK (training_type IN ('STRENGTH', 'CARDIO', 'MIXED', 'NONE', 'LEGACY'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

-- Safe backfill: one LEGACY row per existing profile. No dates are invented for
-- birth_date; the legacy activity values are copied from the columns that are
-- still the source of truth during the transition.
INSERT INTO activity_profiles (user_id, daily_activity_level, training_days_per_week,
                               training_minutes, training_intensity, training_type,
                               valid_from, valid_to, created_at)
SELECT up.user_id,
       'LEGACY',
       up.gym_days_per_week,
       CASE WHEN up.gym_days_per_week = 0 THEN 0 ELSE 60 END,
       'LEGACY',
       'LEGACY',
       DATE(up.created_at),
       NULL,
       UTC_TIMESTAMP(6)
FROM user_profiles up
WHERE NOT EXISTS (
    SELECT 1 FROM activity_profiles ap WHERE ap.user_id = up.user_id
);
