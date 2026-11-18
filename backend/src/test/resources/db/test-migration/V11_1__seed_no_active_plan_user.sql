-- Test-only seed (R3-001): a user with a plan but NO ACTIVE one. V12 must skip
-- this user's check-in instead of producing a NULL plan_id and aborting startup.

INSERT INTO app_users (email, display_name, active, created_at, updated_at)
SELECT 'evaluation-no-active@example.test', 'No Active Plan', 1, '2003-01-01 00:00:00', '2003-01-01 00:00:00'
WHERE NOT EXISTS (SELECT 1 FROM app_users WHERE email = 'evaluation-no-active@example.test');

INSERT INTO nutrition_plans (user_id, version, status, modality, equation, sex_used,
    age_at_calculation, weight_reference_kg, height_cm, ger_kcal, activity_factor, get_kcal,
    energy_adjustment_pct, target_kcal, protein_g, fat_g, carbs_g,
    activity_snapshot, calculation_parameters, change_reason, created_at)
SELECT u.id, 1, 'SUPERSEDED', 'MAINTENANCE', 'MIFFLIN_ST_JEOR', 'MALE', 30,
    75.00, 175.00, 1700, 1.3750, 2338, 0.0000, 2338, 120, 70, 250,
    JSON_OBJECT('source', 'TEST_SEED'), JSON_OBJECT('source', 'TEST_SEED'), 'TEST_SEED',
    '2003-01-01 00:00:00'
FROM app_users u
WHERE u.email = 'evaluation-no-active@example.test'
  AND NOT EXISTS (SELECT 1 FROM nutrition_plans np WHERE np.user_id = u.id);

INSERT INTO biweekly_checkins (user_id, checkin_date, weight_kg, green_days_pct, created_at)
SELECT u.id, '2019-05-20', 74.00, 70, '2003-01-01 00:00:00'
FROM app_users u
WHERE u.email = 'evaluation-no-active@example.test'
  AND NOT EXISTS (SELECT 1 FROM biweekly_checkins bc
                  WHERE bc.user_id = u.id AND bc.checkin_date = '2019-05-20');
