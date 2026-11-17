package com.geovanni.miscalorias.nutritionplan.service;

import com.geovanni.miscalorias.nutritionplan.domain.NutritionPlan;
import com.geovanni.miscalorias.profile.web.dto.TargetResponse;

/**
 * Projects a persisted plan snapshot into the {@link TargetResponse} shape the
 * daily log and the frontend already consume. Pure function: it never reads the
 * live profile.
 */
public final class PlanTargetMapper {

    private static final double GREEN_BAND_PCT = 0.05;
    private static final double PROTEIN_FLOOR_PCT = 0.90;
    private static final double WATER_ML_PER_KG = 35.0;
    private static final double GYM_WATER_BONUS_ML = 500.0;

    private PlanTargetMapper() {
    }

    public static TargetResponse toTargets(NutritionPlan plan) {
        double weightKg = plan.getWeightReferenceKg().doubleValue();
        double target = plan.getTargetKcal();

        long minGreenKcal = Math.round(target * (1.0 - GREEN_BAND_PCT));
        long maxGreenKcal = Math.round(target * (1.0 + GREEN_BAND_PCT));
        long minGreenProtein = Math.round(plan.getProteinG() * PROTEIN_FLOOR_PCT);

        long waterRestMl = Math.round(weightKg * WATER_ML_PER_KG);
        long waterGymMl = Math.round((weightKg * WATER_ML_PER_KG) + GYM_WATER_BONUS_ML);

        return new TargetResponse(
                plan.getGerKcal(),
                plan.getGetKcal(),
                plan.getTargetKcal(),
                minGreenKcal,
                maxGreenKcal,
                plan.getProteinG(),
                minGreenProtein,
                plan.getCarbsG(),
                plan.getFatG(),
                waterRestMl,
                waterGymMl);
    }
}
