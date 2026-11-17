package com.geovanni.miscalorias.metabolic;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.geovanni.miscalorias.profile.domain.DailyActivityLevel;
import com.geovanni.miscalorias.profile.domain.Sex;
import com.geovanni.miscalorias.profile.domain.TrainingIntensity;
import com.geovanni.miscalorias.profile.domain.TrainingType;

class MetabolicCalculationServiceTest {

    private MetabolicProperties properties;
    private MetabolicCalculationService service;

    @BeforeEach
    void setUp() {
        properties = new MetabolicProperties();
        service = new MetabolicCalculationService(properties);
    }

    private MetabolicCalculationInput input(Sex sex, int age, String weight, String height,
            MetabolicEquation equation, DailyActivityLevel level, TrainingIntensity intensity,
            TrainingType type, NutritionModality modality) {
        return new MetabolicCalculationInput(sex, age, new BigDecimal(weight), new BigDecimal(height),
                equation, level, 4, 60, intensity, type, modality);
    }

    private MetabolicCalculationInput legacyMale(NutritionModality modality) {
        return input(Sex.MALE, 25, "70", "170", MetabolicEquation.MIFFLIN_ST_JEOR,
                DailyActivityLevel.LEGACY, TrainingIntensity.LEGACY, TrainingType.LEGACY, modality);
    }

    @Test
    void mifflinStJeorMatchesTheLegacyReferenceProfile() {
        MetabolicCalculationResult result = service.calculate(legacyMale(NutritionModality.MAINTENANCE));

        assertThat(result.gerKcal()).isEqualTo(1643L);
        assertThat(result.activityFactor()).isEqualByComparingTo("1.4800");
        assertThat(result.getKcal()).isEqualTo(2431L);
        assertThat(result.targetKcal()).isEqualTo(2431L);
    }

    @Test
    void mifflinStJeorUsesMinus161ForWomen() {
        MetabolicCalculationResult result = service.calculate(input(Sex.FEMALE, 30, "60", "160",
                MetabolicEquation.MIFFLIN_ST_JEOR, DailyActivityLevel.LEGACY, TrainingIntensity.LEGACY,
                TrainingType.LEGACY, NutritionModality.MAINTENANCE));

        assertThat(result.gerKcal()).isEqualTo(1289L);
    }

    @Test
    void harrisBenedictMatchesItsRevision() {
        MetabolicCalculationResult male = service.calculate(input(Sex.MALE, 25, "70", "170",
                MetabolicEquation.HARRIS_BENEDICT, DailyActivityLevel.LEGACY, TrainingIntensity.LEGACY,
                TrainingType.LEGACY, NutritionModality.MAINTENANCE));
        MetabolicCalculationResult female = service.calculate(input(Sex.FEMALE, 30, "60", "160",
                MetabolicEquation.HARRIS_BENEDICT, DailyActivityLevel.LEGACY, TrainingIntensity.LEGACY,
                TrainingType.LEGACY, NutritionModality.MAINTENANCE));

        assertThat(male.gerKcal()).isEqualTo(1700L);
        assertThat(female.gerKcal()).isEqualTo(1368L);
    }

    @Test
    void eachModalityAppliesItsOwnAdjustmentAndMacros() {
        MetabolicCalculationResult maintenance = service.calculate(legacyMale(NutritionModality.MAINTENANCE));
        MetabolicCalculationResult fatLoss = service.calculate(legacyMale(NutritionModality.FAT_LOSS));
        MetabolicCalculationResult recomp = service.calculate(legacyMale(NutritionModality.RECOMPOSITION));
        MetabolicCalculationResult bulking = service.calculate(legacyMale(NutritionModality.BULKING));

        assertThat(maintenance.energyAdjustmentPct()).isEqualByComparingTo("0.0000");
        assertThat(fatLoss.energyAdjustmentPct()).isEqualByComparingTo("-0.2000");
        assertThat(recomp.energyAdjustmentPct()).isEqualByComparingTo("-0.1000");
        assertThat(bulking.energyAdjustmentPct()).isEqualByComparingTo("0.1000");

        assertThat(fatLoss.targetKcal()).isEqualTo(1945L);
        assertThat(fatLoss.proteinG()).isEqualTo(140L);
        assertThat(fatLoss.fatG()).isEqualTo(56L);
        assertThat(fatLoss.carbsG()).isEqualTo(220L);

        assertThat(recomp.targetKcal()).isEqualTo(2188L);
        assertThat(recomp.proteinG()).isEqualTo(154L);
        assertThat(recomp.carbsG()).isEqualTo(267L);

        assertThat(bulking.targetKcal()).isEqualTo(2674L);
        assertThat(bulking.proteinG()).isEqualTo(126L);
        assertThat(bulking.fatG()).isEqualTo(70L);
        assertThat(bulking.carbsG()).isEqualTo(385L);

        assertThat(maintenance.targetKcal()).isLessThan(bulking.targetKcal());
        assertThat(fatLoss.targetKcal()).isLessThan(recomp.targetKcal());
    }

    @Test
    void isDeterministicForTheSameInput() {
        MetabolicCalculationInput input = input(Sex.MALE, 32, "82.4", "178", MetabolicEquation.MIFFLIN_ST_JEOR,
                DailyActivityLevel.MODERATE, TrainingIntensity.HIGH, TrainingType.MIXED, NutritionModality.RECOMPOSITION);

        assertThat(service.calculate(input)).isEqualTo(service.calculate(input));
    }

    @Test
    void trainingVolumeRaisesTheActivityFactorAndIsCapped() {
        MetabolicCalculationResult result = service.calculate(input(Sex.MALE, 25, "70", "170",
                MetabolicEquation.MIFFLIN_ST_JEOR, DailyActivityLevel.MODERATE, TrainingIntensity.MODERATE,
                TrainingType.MIXED, NutritionModality.MAINTENANCE));

        // 1.55 base + (4 h * 0.010 * 1.10) = 1.5940
        assertThat(result.activityFactor()).isEqualByComparingTo("1.5940");
        assertThat(result.calculationParameters()).containsKey("trainingBonus");

        MetabolicCalculationResult capped = service.calculate(new MetabolicCalculationInput(Sex.MALE, 25,
                new BigDecimal("70"), new BigDecimal("170"), MetabolicEquation.MIFFLIN_ST_JEOR,
                DailyActivityLevel.MODERATE, 7, 600, TrainingIntensity.HIGH, TrainingType.MIXED,
                NutritionModality.MAINTENANCE));
        BigDecimal base = properties.getActivityFactors().get("MODERATE");
        assertThat(capped.activityFactor())
                .isEqualByComparingTo(base.add(properties.getMaxTrainingBonus()).setScale(4));
    }

    @Test
    void legacyLevelIgnoresTrainingBonus() {
        MetabolicCalculationResult legacy = service.calculate(input(Sex.MALE, 25, "70", "170",
                MetabolicEquation.MIFFLIN_ST_JEOR, DailyActivityLevel.LEGACY, TrainingIntensity.HIGH,
                TrainingType.STRENGTH, NutritionModality.MAINTENANCE));

        assertThat(legacy.activityFactor()).isEqualByComparingTo("1.4800");
    }

    @Test
    void appliesTheSafetyFloorForWomenAndWarns() {
        MetabolicCalculationResult result = service.calculate(input(Sex.FEMALE, 60, "40", "150",
                MetabolicEquation.MIFFLIN_ST_JEOR, DailyActivityLevel.LEGACY, TrainingIntensity.LEGACY,
                TrainingType.LEGACY, NutritionModality.FAT_LOSS));

        assertThat(result.targetKcal()).isEqualTo(1200L);
        assertThat(result.warnings()).anyMatch(warning -> warning.contains("piso de seguridad"));
        assertThat(result.calculationParameters()).containsEntry("floorApplied", true);
    }

    @Test
    void clampsCarbohydratesToZeroAndWarnsWhenProteinAndFatExceedTarget() {
        properties.getProteinGPerKg().put("FAT_LOSS", new BigDecimal("4.0"));
        properties.getFatGPerKg().put("FAT_LOSS", new BigDecimal("2.0"));

        MetabolicCalculationResult result = service.calculate(legacyMale(NutritionModality.FAT_LOSS));

        assertThat(result.carbsG()).isZero();
        assertThat(result.warnings()).anyMatch(warning -> warning.contains("carbohidratos quedan en 0"));
    }

    @Test
    void exposesTheParametersUsedForTheCalculation() {
        MetabolicCalculationResult result = service.calculate(legacyMale(NutritionModality.RECOMPOSITION));

        Map<String, Object> parameters = result.calculationParameters();
        assertThat(parameters).containsEntry("equation", "MIFFLIN_ST_JEOR")
                .containsEntry("modality", "RECOMPOSITION")
                .containsEntry("sex", "MALE")
                .containsKey("weightReferenceKg");
        assertThat(parameters.get("weightReferenceKg")).isEqualTo(new BigDecimal("70"));
    }
}
