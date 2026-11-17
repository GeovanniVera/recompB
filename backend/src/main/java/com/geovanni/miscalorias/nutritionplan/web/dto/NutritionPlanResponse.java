package com.geovanni.miscalorias.nutritionplan.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import com.geovanni.miscalorias.metabolic.MetabolicEquation;
import com.geovanni.miscalorias.metabolic.NutritionModality;
import com.geovanni.miscalorias.nutritionplan.domain.NutritionPlan;
import com.geovanni.miscalorias.nutritionplan.domain.PlanStatus;
import com.geovanni.miscalorias.profile.domain.Sex;

public record NutritionPlanResponse(
        Long id,
        Long userId,
        Integer version,
        PlanStatus status,
        NutritionModality modality,
        MetabolicEquation equation,
        Sex sexUsed,
        int ageAtCalculation,
        BigDecimal weightReferenceKg,
        BigDecimal heightCm,
        int gerKcal,
        BigDecimal activityFactor,
        int getKcal,
        BigDecimal energyAdjustmentPct,
        int targetKcal,
        int proteinG,
        int fatG,
        int carbsG,
        Map<String, Object> activitySnapshot,
        Map<String, Object> calculationParameters,
        List<String> warnings,
        String changeReason,
        Instant validFrom,
        Instant validTo,
        Instant createdAt) {

    public static NutritionPlanResponse of(NutritionPlan plan) {
        return new NutritionPlanResponse(
                plan.getId(),
                plan.getUserId(),
                plan.getVersion(),
                plan.getStatus(),
                plan.getModality(),
                plan.getEquation(),
                plan.getSexUsed(),
                plan.getAgeAtCalculation(),
                plan.getWeightReferenceKg(),
                plan.getHeightCm(),
                plan.getGerKcal(),
                plan.getActivityFactor(),
                plan.getGetKcal(),
                plan.getEnergyAdjustmentPct(),
                plan.getTargetKcal(),
                plan.getProteinG(),
                plan.getFatG(),
                plan.getCarbsG(),
                plan.getActivitySnapshot(),
                plan.getCalculationParameters(),
                warningsOf(plan.getCalculationParameters()),
                plan.getChangeReason(),
                plan.getValidFrom(),
                plan.getValidTo(),
                plan.getCreatedAt());
    }

    private static List<String> warningsOf(Map<String, Object> parameters) {
        Object raw = parameters == null ? null : parameters.get("warnings");
        if (raw instanceof Collection<?> values) {
            return values.stream().map(String::valueOf).toList();
        }
        return List.of();
    }
}
