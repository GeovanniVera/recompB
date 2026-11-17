package com.geovanni.miscalorias.metabolic;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.geovanni.miscalorias.profile.domain.DailyActivityLevel;
import com.geovanni.miscalorias.profile.domain.Sex;

/**
 * Pure metabolic engine. It depends only on {@link MetabolicProperties}: no JPA,
 * no repositories, no clock. Given the same input it always returns the same
 * result, which makes it testable and safe to reuse for historical evaluation.
 */
@Service
public class MetabolicCalculationService {

    private static final BigDecimal FOUR = new BigDecimal("4");
    private static final BigDecimal NINE = new BigDecimal("9");
    private static final BigDecimal SIXTY = new BigDecimal("60");
    private static final BigDecimal ONE = BigDecimal.ONE;
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final int FACTOR_SCALE = 4;

    // Mifflin-St Jeor
    private static final BigDecimal MIFFLIN_WEIGHT = new BigDecimal("10");
    private static final BigDecimal MIFFLIN_HEIGHT = new BigDecimal("6.25");
    private static final BigDecimal MIFFLIN_AGE = new BigDecimal("5");
    private static final BigDecimal MIFFLIN_MALE_OFFSET = new BigDecimal("5");
    private static final BigDecimal MIFFLIN_FEMALE_OFFSET = new BigDecimal("-161");

    // Harris-Benedict (Roza & Shizgal revision)
    private static final BigDecimal HARRIS_MALE_CONSTANT = new BigDecimal("88.362");
    private static final BigDecimal HARRIS_MALE_WEIGHT = new BigDecimal("13.397");
    private static final BigDecimal HARRIS_MALE_HEIGHT = new BigDecimal("4.799");
    private static final BigDecimal HARRIS_MALE_AGE = new BigDecimal("5.677");
    private static final BigDecimal HARRIS_FEMALE_CONSTANT = new BigDecimal("447.593");
    private static final BigDecimal HARRIS_FEMALE_WEIGHT = new BigDecimal("9.247");
    private static final BigDecimal HARRIS_FEMALE_HEIGHT = new BigDecimal("3.098");
    private static final BigDecimal HARRIS_FEMALE_AGE = new BigDecimal("4.330");

    private final MetabolicProperties properties;

    public MetabolicCalculationService(MetabolicProperties properties) {
        this.properties = properties;
    }

    public MetabolicCalculationResult calculate(MetabolicCalculationInput input) {
        validate(input);

        BigDecimal weight = input.weightReferenceKg();
        BigDecimal height = input.heightCm();
        BigDecimal age = BigDecimal.valueOf(input.age());

        BigDecimal gerRaw = basalRate(input.equation(), input.sex(), weight, height, age);
        long gerKcal = round0(gerRaw);

        ActivityFactor activityFactor = activityFactor(input);
        BigDecimal getRaw = gerRaw.multiply(activityFactor.factor());
        long getKcal = round0(getRaw);

        BigDecimal adjustment = adjustmentFor(input.modality());
        long targetBeforeFloor = round0(getRaw.multiply(ONE.add(adjustment)));
        long floorKcal = floorFor(input.sex());

        List<String> warnings = new ArrayList<>();
        long targetKcal = targetBeforeFloor;
        boolean floorApplied = targetBeforeFloor < floorKcal;
        if (floorApplied) {
            targetKcal = floorKcal;
            warnings.add("El objetivo calculado (%d kcal) estaba por debajo del piso de seguridad (%d kcal); se aplicó el piso."
                    .formatted(targetBeforeFloor, floorKcal));
        }

        BigDecimal proteinPerKg = lookup(properties.getProteinGPerKg(), input.modality().name(), ZERO);
        BigDecimal fatPerKg = lookup(properties.getFatGPerKg(), input.modality().name(), ZERO);

        long proteinG = round0(weight.multiply(proteinPerKg));
        long fatG = round0(weight.multiply(fatPerKg));

        long remainingKcal = targetKcal - (proteinG * 4L) - (fatG * 9L);
        long carbsG = 0;
        if (remainingKcal < 0) {
            warnings.add("Las calorías de proteína y grasa superan el objetivo; los carbohidratos quedan en 0 g.");
        } else {
            carbsG = BigDecimal.valueOf(remainingKcal).divide(FOUR, 0, RoundingMode.HALF_UP).longValueExact();
        }

        Map<String, Object> parameters = new LinkedHashMap<>();
        parameters.put("equation", input.equation().name());
        parameters.put("sex", input.sex().name());
        parameters.put("age", input.age());
        parameters.put("weightReferenceKg", weight);
        parameters.put("heightCm", height);
        parameters.put("dailyActivityLevel", input.dailyActivityLevel().name());
        parameters.put("trainingDaysPerWeek", input.trainingDaysPerWeek());
        parameters.put("trainingMinutes", input.trainingMinutes());
        parameters.put("trainingIntensity", input.trainingIntensity().name());
        parameters.put("trainingType", input.trainingType().name());
        parameters.put("modality", input.modality().name());
        parameters.put("baseActivityFactor", activityFactor.base());
        parameters.put("trainingBonus", activityFactor.trainingBonus());
        parameters.put("weeklyTrainingHours", activityFactor.weeklyTrainingHours());
        parameters.put("energyAdjustmentPct", adjustment);
        parameters.put("targetKcalBeforeFloor", targetBeforeFloor);
        parameters.put("minimumTargetKcal", floorKcal);
        parameters.put("floorApplied", floorApplied);
        parameters.put("proteinGPerKg", proteinPerKg);
        parameters.put("fatGPerKg", fatPerKg);

        return new MetabolicCalculationResult(
                gerKcal,
                activityFactor.factor(),
                getKcal,
                adjustment.setScale(FACTOR_SCALE, RoundingMode.HALF_UP),
                targetKcal,
                proteinG,
                fatG,
                carbsG,
                parameters,
                warnings);
    }

    private BigDecimal basalRate(MetabolicEquation equation, Sex sex, BigDecimal weight, BigDecimal height,
            BigDecimal age) {
        boolean male = sex == Sex.MALE;
        return switch (equation) {
            case MIFFLIN_ST_JEOR -> MIFFLIN_WEIGHT.multiply(weight)
                    .add(MIFFLIN_HEIGHT.multiply(height))
                    .subtract(MIFFLIN_AGE.multiply(age))
                    .add(male ? MIFFLIN_MALE_OFFSET : MIFFLIN_FEMALE_OFFSET);
            case HARRIS_BENEDICT -> male
                    ? HARRIS_MALE_CONSTANT
                            .add(HARRIS_MALE_WEIGHT.multiply(weight))
                            .add(HARRIS_MALE_HEIGHT.multiply(height))
                            .subtract(HARRIS_MALE_AGE.multiply(age))
                    : HARRIS_FEMALE_CONSTANT
                            .add(HARRIS_FEMALE_WEIGHT.multiply(weight))
                            .add(HARRIS_FEMALE_HEIGHT.multiply(height))
                            .subtract(HARRIS_FEMALE_AGE.multiply(age));
        };
    }

    /**
     * Base factor for daily life plus a capped bonus for training volume. A
     * {@code LEGACY} level short-circuits to the configurable legacy factor, since
     * that value already embedded training when the profile was created.
     */
    private ActivityFactor activityFactor(MetabolicCalculationInput input) {
        if (input.dailyActivityLevel() == DailyActivityLevel.LEGACY) {
            BigDecimal legacy = lookup(properties.getActivityFactors(), DailyActivityLevel.LEGACY.name(),
                    properties.getLegacyActivityFactor());
            return new ActivityFactor(legacy.setScale(FACTOR_SCALE, RoundingMode.HALF_UP),
                    ZERO.setScale(FACTOR_SCALE, RoundingMode.HALF_UP), ZERO, legacy);
        }

        BigDecimal base = lookup(properties.getActivityFactors(), input.dailyActivityLevel().name(),
                properties.getLegacyActivityFactor());

        BigDecimal weeklyMinutes = BigDecimal.valueOf((long) input.trainingDaysPerWeek() * input.trainingMinutes());
        BigDecimal weeklyHours = weeklyMinutes.divide(SIXTY, FACTOR_SCALE, RoundingMode.HALF_UP);

        BigDecimal intensity = lookup(properties.getTrainingIntensityFactors(), input.trainingIntensity().name(), ZERO);
        BigDecimal type = lookup(properties.getTrainingTypeFactors(), input.trainingType().name(), ZERO);

        BigDecimal bonus = weeklyHours.multiply(intensity).multiply(type)
                .min(properties.getMaxTrainingBonus())
                .setScale(FACTOR_SCALE, RoundingMode.HALF_UP);
        BigDecimal factor = base.add(bonus).setScale(FACTOR_SCALE, RoundingMode.HALF_UP);

        return new ActivityFactor(factor, bonus, weeklyHours, base.setScale(FACTOR_SCALE, RoundingMode.HALF_UP));
    }

    private BigDecimal adjustmentFor(NutritionModality modality) {
        return lookup(properties.getEnergyAdjustmentPct(), modality.name(), ZERO);
    }

    private long floorFor(Sex sex) {
        return properties.getMinimumTargetKcal().getOrDefault(sex.name(), 0L);
    }

    private static BigDecimal lookup(Map<String, BigDecimal> values, String key, BigDecimal fallback) {
        BigDecimal value = values == null ? null : values.get(key);
        return value == null ? fallback : value;
    }

    private static long round0(BigDecimal value) {
        return value.setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    private static void validate(MetabolicCalculationInput input) {
        if (input == null) {
            throw new IllegalArgumentException("La entrada del cálculo es obligatoria");
        }
        if (input.sex() == null || input.equation() == null || input.dailyActivityLevel() == null
                || input.trainingIntensity() == null || input.trainingType() == null || input.modality() == null) {
            throw new IllegalArgumentException("Sexo, ecuación, actividad, intensidad, tipo y modalidad son obligatorios");
        }
        if (input.age() <= 0) {
            throw new IllegalArgumentException("La edad debe ser mayor que cero");
        }
        if (input.weightReferenceKg() == null || input.weightReferenceKg().signum() <= 0) {
            throw new IllegalArgumentException("El peso de referencia debe ser mayor que cero");
        }
        if (input.heightCm() == null || input.heightCm().signum() <= 0) {
            throw new IllegalArgumentException("La estatura debe ser mayor que cero");
        }
        if (input.trainingDaysPerWeek() < 0 || input.trainingDaysPerWeek() > 7) {
            throw new IllegalArgumentException("Los días de entrenamiento deben estar entre 0 y 7");
        }
        if (input.trainingMinutes() < 0) {
            throw new IllegalArgumentException("Los minutos de entrenamiento no pueden ser negativos");
        }
    }

    private record ActivityFactor(BigDecimal factor, BigDecimal trainingBonus, BigDecimal weeklyTrainingHours,
            BigDecimal base) {
    }
}
