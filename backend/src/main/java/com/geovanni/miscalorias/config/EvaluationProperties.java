package com.geovanni.miscalorias.config;

import java.math.BigDecimal;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.geovanni.miscalorias.metabolic.NutritionModality;

/**
 * Externalized thresholds of the fortnightly evaluation rule. Every value is
 * provisional and can be overridden under {@code app.evaluation}; the keys of
 * {@code weightBands} are modality names in upper case.
 */
@ConfigurationProperties(prefix = "app.evaluation")
public record EvaluationProperties(
        int periodDays,
        int minWeightMeasurements,
        int minLoggedDays,
        BigDecimal minAdherencePct,
        Map<NutritionModality, WeightBand> weightBands) {

    /** Neutral band used when a modality has no configured threshold. */
    public static final WeightBand NO_CHANGE = new WeightBand(BigDecimal.ZERO, BigDecimal.ZERO);

    public record WeightBand(BigDecimal minPct, BigDecimal maxPct) {
    }

    /** Days in each half of the observation window when counts are even. */
    public int halfWindowDays() {
        return periodDays / 2;
    }

    /** Convenience alias for {@link #minLoggedDays()}. */
    public int getMinLoggedDays() {
        return minLoggedDays;
    }

    /** Returns the configured band, or a no-change band when none is available. */
    public WeightBand bandFor(NutritionModality modality) {
        if (weightBands == null || modality == null) {
            return NO_CHANGE;
        }
        WeightBand band = weightBands.get(modality);
        return band != null ? band : NO_CHANGE;
    }
}
