-- V12: nutrition evaluations and their decision lifecycle (RN-011 / RN-012 / RN-014).
--
-- RN-014: biweekly_checkins stays intact. This migration only reads from it to
-- backfill historical evaluations; no legacy row is dropped, altered or rewritten
-- and no weight value is invented for the backfilled records.

CREATE TABLE evaluations (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    plan_id BIGINT NOT NULL,
    evaluated_on DATE NOT NULL,
    period_start DATE NOT NULL,
    period_end DATE NOT NULL,
    evaluation_status VARCHAR(30) NOT NULL,
    weight_start_avg DECIMAL(5, 2) NULL,
    weight_end_avg DECIMAL(5, 2) NULL,
    weight_change_pct DECIMAL(6, 3) NULL,
    adherence_pct DECIMAL(5, 2) NULL,
    recommendation TEXT NULL,
    decision VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    decided_at DATETIME(6) NULL,
    note TEXT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_evaluations_user_date (user_id, evaluated_on),
    KEY idx_evaluations_plan (plan_id),
    CONSTRAINT fk_evaluations_user
        FOREIGN KEY (user_id) REFERENCES app_users (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_evaluations_plan
        FOREIGN KEY (plan_id) REFERENCES nutrition_plans (id)
        ON DELETE RESTRICT,
    CONSTRAINT chk_evaluations_status
        CHECK (evaluation_status IN ('MAINTAIN', 'REVIEW', 'PROPOSE_ADJUSTMENT', 'INSUFFICIENT_DATA')),
    CONSTRAINT chk_evaluations_decision
        CHECK (decision IN ('PENDING', 'ACCEPTED', 'REJECTED')),
    CONSTRAINT chk_evaluations_period CHECK (period_start <= period_end)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

-- Backfill one evaluation per legacy check-in, keeping only the highest-id row
-- when several check-ins share the same (user_id, checkin_date). A row is migrated
-- only when the user has an ACTIVE plan, so plan_id can never be NULL; the
-- referenced plan is that current ACTIVE one.
INSERT INTO evaluations (
    user_id, plan_id, evaluated_on, period_start, period_end,
    evaluation_status, weight_start_avg, weight_end_avg, weight_change_pct,
    adherence_pct, recommendation, decision, decided_at, note, created_at)
SELECT bc.user_id,
       (SELECT np.id
          FROM nutrition_plans np
         WHERE np.user_id = bc.user_id
           AND np.status = 'ACTIVE'
         ORDER BY np.id
         LIMIT 1),
       bc.checkin_date,
       DATE_SUB(bc.checkin_date, INTERVAL 13 DAY),
       bc.checkin_date,
       CASE WHEN bc.green_days_pct IS NOT NULL OR bc.clean_eating_pct IS NOT NULL
            THEN 'REVIEW' ELSE 'INSUFFICIENT_DATA' END,
       NULL,
       NULL,
       NULL,
       NULL,
       NULL,
       'PENDING',
       NULL,
       bc.note,
       bc.created_at
FROM biweekly_checkins bc
WHERE EXISTS (SELECT 1 FROM nutrition_plans np WHERE np.user_id = bc.user_id AND np.status = 'ACTIVE')
  AND NOT EXISTS (
      SELECT 1
        FROM biweekly_checkins later
       WHERE later.user_id = bc.user_id
         AND later.checkin_date = bc.checkin_date
         AND later.id > bc.id
  );
