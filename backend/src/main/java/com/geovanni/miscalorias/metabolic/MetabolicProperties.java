package com.geovanni.miscalorias.metabolic;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Every tunable of the metabolic engine. Defaults mirror the provisional values
 * agreed for Recomp3B; {@code application.yml} can override any of them under
 * {@code app.metabolic}. Keys of the maps are enum names in upper case.
 */
@ConfigurationProperties(prefix = "app.metabolic")
public class MetabolicProperties {

    private Map<String, BigDecimal> activityFactors = new LinkedHashMap<>(Map.of(
            "SEDENTARY", new BigDecimal("1.20"),
            "LIGHT", new BigDecimal("1.375"),
            "MODERATE", new BigDecimal("1.55"),
            "ACTIVE", new BigDecimal("1.725"),
            "VERY_ACTIVE", new BigDecimal("1.90"),
            "LEGACY", new BigDecimal("1.48")));

    private BigDecimal legacyActivityFactor = new BigDecimal("1.48");

    private Map<String, BigDecimal> trainingIntensityFactors = new LinkedHashMap<>(Map.of(
            "LOW", new BigDecimal("0.005"),
            "MODERATE", new BigDecimal("0.010"),
            "HIGH", new BigDecimal("0.015"),
            "LEGACY", new BigDecimal("0.000")));

    private Map<String, BigDecimal> trainingTypeFactors = new LinkedHashMap<>(Map.of(
            "STRENGTH", new BigDecimal("1.00"),
            "CARDIO", new BigDecimal("1.00"),
            "MIXED", new BigDecimal("1.10"),
            "NONE", new BigDecimal("0.00"),
            "LEGACY", new BigDecimal("0.00")));

    private BigDecimal maxTrainingBonus = new BigDecimal("0.20");

    private Map<String, BigDecimal> energyAdjustmentPct = new LinkedHashMap<>(Map.of(
            "RECOMPOSITION", new BigDecimal("-0.10"),
            "FAT_LOSS", new BigDecimal("-0.20"),
            "BULKING", new BigDecimal("0.10"),
            "MAINTENANCE", new BigDecimal("0.00")));

    private Map<String, BigDecimal> proteinGPerKg = new LinkedHashMap<>(Map.of(
            "RECOMPOSITION", new BigDecimal("2.20"),
            "FAT_LOSS", new BigDecimal("2.00"),
            "BULKING", new BigDecimal("1.80"),
            "MAINTENANCE", new BigDecimal("1.80")));

    private Map<String, BigDecimal> fatGPerKg = new LinkedHashMap<>(Map.of(
            "RECOMPOSITION", new BigDecimal("0.80"),
            "FAT_LOSS", new BigDecimal("0.80"),
            "BULKING", new BigDecimal("1.00"),
            "MAINTENANCE", new BigDecimal("0.90")));

    /** Safety floor in kcal, keyed by {@code MALE}/{@code FEMALE}. */
    private Map<String, Long> minimumTargetKcal = new LinkedHashMap<>(Map.of(
            "MALE", 1500L,
            "FEMALE", 1200L));

    public Map<String, BigDecimal> getActivityFactors() {
        return activityFactors;
    }

    public void setActivityFactors(Map<String, BigDecimal> activityFactors) {
        this.activityFactors = activityFactors == null ? new LinkedHashMap<>() : new LinkedHashMap<>(activityFactors);
    }

    public BigDecimal getLegacyActivityFactor() {
        return legacyActivityFactor;
    }

    public void setLegacyActivityFactor(BigDecimal legacyActivityFactor) {
        this.legacyActivityFactor = legacyActivityFactor;
    }

    public Map<String, BigDecimal> getTrainingIntensityFactors() {
        return trainingIntensityFactors;
    }

    public void setTrainingIntensityFactors(Map<String, BigDecimal> trainingIntensityFactors) {
        this.trainingIntensityFactors = trainingIntensityFactors == null
                ? new LinkedHashMap<>()
                : new LinkedHashMap<>(trainingIntensityFactors);
    }

    public Map<String, BigDecimal> getTrainingTypeFactors() {
        return trainingTypeFactors;
    }

    public void setTrainingTypeFactors(Map<String, BigDecimal> trainingTypeFactors) {
        this.trainingTypeFactors = trainingTypeFactors == null
                ? new LinkedHashMap<>()
                : new LinkedHashMap<>(trainingTypeFactors);
    }

    public BigDecimal getMaxTrainingBonus() {
        return maxTrainingBonus;
    }

    public void setMaxTrainingBonus(BigDecimal maxTrainingBonus) {
        this.maxTrainingBonus = maxTrainingBonus;
    }

    public Map<String, BigDecimal> getEnergyAdjustmentPct() {
        return energyAdjustmentPct;
    }

    public void setEnergyAdjustmentPct(Map<String, BigDecimal> energyAdjustmentPct) {
        this.energyAdjustmentPct = energyAdjustmentPct == null
                ? new LinkedHashMap<>()
                : new LinkedHashMap<>(energyAdjustmentPct);
    }

    public Map<String, BigDecimal> getProteinGPerKg() {
        return proteinGPerKg;
    }

    public void setProteinGPerKg(Map<String, BigDecimal> proteinGPerKg) {
        this.proteinGPerKg = proteinGPerKg == null ? new LinkedHashMap<>() : new LinkedHashMap<>(proteinGPerKg);
    }

    public Map<String, BigDecimal> getFatGPerKg() {
        return fatGPerKg;
    }

    public void setFatGPerKg(Map<String, BigDecimal> fatGPerKg) {
        this.fatGPerKg = fatGPerKg == null ? new LinkedHashMap<>() : new LinkedHashMap<>(fatGPerKg);
    }

    public Map<String, Long> getMinimumTargetKcal() {
        return minimumTargetKcal;
    }

    public void setMinimumTargetKcal(Map<String, Long> minimumTargetKcal) {
        this.minimumTargetKcal = minimumTargetKcal == null ? new LinkedHashMap<>() : new LinkedHashMap<>(minimumTargetKcal);
    }
}
