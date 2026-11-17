package com.geovanni.miscalorias.metabolic;

import java.math.BigDecimal;

import com.geovanni.miscalorias.profile.domain.DailyActivityLevel;
import com.geovanni.miscalorias.profile.domain.Sex;
import com.geovanni.miscalorias.profile.domain.TrainingIntensity;
import com.geovanni.miscalorias.profile.domain.TrainingType;

/**
 * Plain input of the metabolic engine. It carries no entity, no repository and
 * no identifier: the caller maps the persisted profile into this record.
 */
public record MetabolicCalculationInput(
        Sex sex,
        int age,
        BigDecimal weightReferenceKg,
        BigDecimal heightCm,
        MetabolicEquation equation,
        DailyActivityLevel dailyActivityLevel,
        int trainingDaysPerWeek,
        int trainingMinutes,
        TrainingIntensity trainingIntensity,
        TrainingType trainingType,
        NutritionModality modality) {
}
