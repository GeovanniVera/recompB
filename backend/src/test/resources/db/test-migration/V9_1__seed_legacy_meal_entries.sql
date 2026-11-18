-- Test-only legacy data: inserted after V9 and before V11 so the enrichment
-- backfill has real rows to convert. One valid gram weight with a parseable time,
-- one off-plan row with malformed text and one zero-gram row with an impossible
-- time. The last two must NOT receive an invented quantity, unit or equivalence.

INSERT INTO daily_logs (user_id, log_date, is_gym_day, water_ml, created_at, updated_at)
SELECT u.id, '2020-01-02', TRUE, 0, '2002-01-01 00:00:00', '2002-01-01 00:00:00'
FROM app_users u
WHERE u.email = 'geovanni.vera23@gmail.com';

-- (a) Known positive grams and a parseable legacy time. V9 created an exact 'g'
-- unit for this global food, so the backfill must resolve unit_id as well.
INSERT INTO meal_entries
    (daily_log_id, food_item_id, entry_name, grams, kcal, protein, carbs, fat,
     is_off_plan, logged_time, created_at)
SELECT l.id,
       (SELECT f.id FROM food_items f
        WHERE f.user_id IS NULL AND f.basis = 'PER_100_G'
        ORDER BY f.id LIMIT 1),
       'Legacy food with grams', 150.00, 247.50, 46.50, 0.00, 5.40,
       0, '08:30', '2002-01-01 00:00:01'
FROM daily_logs l
JOIN app_users u ON u.id = l.user_id
WHERE u.email = 'geovanni.vera23@gmail.com' AND l.log_date = '2020-01-02';

-- (b) Off-plan row with deliberately malformed time text and no gram weight.
INSERT INTO meal_entries
    (daily_log_id, food_item_id, entry_name, grams, kcal, protein, carbs, fat,
     is_off_plan, logged_time, created_at)
SELECT l.id, NULL, 'Legacy off plan malformed time', NULL, 100.00, 0.00, 0.00, 0.00,
       1, 'not-a-time', '2002-01-01 00:00:02'
FROM daily_logs l
JOIN app_users u ON u.id = l.user_id
WHERE u.email = 'geovanni.vera23@gmail.com' AND l.log_date = '2020-01-02';

-- (c) Zero grams and an impossible time: no food link, so nothing to convert.
INSERT INTO meal_entries
    (daily_log_id, food_item_id, entry_name, grams, kcal, protein, carbs, fat,
     is_off_plan, logged_time, created_at)
SELECT l.id, NULL, 'Legacy zero grams invalid time', 0.00, 80.00, 2.00, 10.00, 1.00,
       0, '25:99', '2002-01-01 00:00:03'
FROM daily_logs l
JOIN app_users u ON u.id = l.user_id
WHERE u.email = 'geovanni.vera23@gmail.com' AND l.log_date = '2020-01-02';
