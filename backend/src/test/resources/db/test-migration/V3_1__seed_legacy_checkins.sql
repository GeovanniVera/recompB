-- Test-only legacy data: inserted after V3 and before V8 so the body-measurement
-- backfill has real check-ins to migrate. Dates are deliberately different from
-- created_at dates to prove measured_on is not derived from the timestamp.

INSERT INTO biweekly_checkins
    (user_id, checkin_date, weight_kg, waist_cm, green_days_pct, clean_eating_pct, note, created_at)
SELECT u.id, '2019-03-10', 72.50, 82.00, 80, 90, 'legacy-first', '2001-01-01 00:00:00'
FROM app_users u
WHERE u.email = 'geovanni.vera23@gmail.com';

-- Same date, higher id: this is the row the V8 MAX(id) dedup must keep.
INSERT INTO biweekly_checkins
    (user_id, checkin_date, weight_kg, waist_cm, green_days_pct, clean_eating_pct, note, created_at)
SELECT u.id, '2019-03-10', 71.00, 81.00, 82, 91, 'legacy-latest', '2001-01-02 00:00:00'
FROM app_users u
WHERE u.email = 'geovanni.vera23@gmail.com';

INSERT INTO biweekly_checkins
    (user_id, checkin_date, weight_kg, waist_cm, green_days_pct, clean_eating_pct, note, created_at)
SELECT u.id, '2019-04-11', 70.50, 80.00, 85, 92, 'legacy-second-date', '2001-02-01 00:00:00'
FROM app_users u
WHERE u.email = 'geovanni.vera23@gmail.com';
