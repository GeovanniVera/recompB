package com.geovanni.miscalorias.metabolic;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Output of the metabolic engine: {@code gerKcal} is the resting expenditure,
 * {@code getKcal} the total expenditure and {@code targetKcal} the value after
 * the modality adjustment and the safety floor.
 */
public record MetabolicCalculationResult(
        long gerKcal,
        BigDecimal activityFactor,
        long getKcal,
        BigDecimal energyAdjustmentPct,
        long targetKcal,
        long proteinG,
        long fatG,
        long carbsG,
        Map<String, Object> calculationParameters,
        List<String> warnings) {

    public MetabolicCalculationResult {
        calculationParameters = Collections.unmodifiableMap(new LinkedHashMap<>(
                calculationParameters == null ? Map.of() : calculationParameters));
        warnings = List.copyOf(warnings == null ? List.of() : warnings);
    }
}
