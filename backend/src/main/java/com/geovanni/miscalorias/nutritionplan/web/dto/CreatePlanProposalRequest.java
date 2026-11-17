package com.geovanni.miscalorias.nutritionplan.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.geovanni.miscalorias.metabolic.MetabolicEquation;
import com.geovanni.miscalorias.metabolic.NutritionModality;
import com.geovanni.miscalorias.profile.domain.DailyActivityLevel;
import com.geovanni.miscalorias.profile.domain.Sex;
import com.geovanni.miscalorias.profile.domain.TrainingIntensity;
import com.geovanni.miscalorias.profile.domain.TrainingType;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * Every field is optional: whatever is omitted falls back to the stored profile
 * and the current activity row, so the client can ask for a proposal with an
 * empty body and still get a coherent snapshot.
 */
public record CreatePlanProposalRequest(
        NutritionModality modality,
        MetabolicEquation equation,
        Sex sex,

        @Min(value = 18, message = "La edad debe ser al menos 18")
        @Max(value = 100, message = "La edad no puede pasar de 100")
        Integer age,

        LocalDate birthDate,

        @DecimalMin(value = "35.0", message = "El peso debe ser al menos 35 kg")
        @DecimalMax(value = "300.0", message = "El peso no puede pasar de 300 kg")
        BigDecimal weightReferenceKg,

        @DecimalMin(value = "120.0", message = "La estatura debe ser al menos 120 cm")
        @DecimalMax(value = "250.0", message = "La estatura no puede pasar de 250 cm")
        BigDecimal heightCm,

        DailyActivityLevel dailyActivityLevel,

        @Min(value = 0, message = "Los días de entrenamiento deben ser al menos 0")
        @Max(value = 7, message = "Los días de entrenamiento no pueden pasar de 7")
        Integer trainingDaysPerWeek,

        @Min(value = 0, message = "Los minutos de entrenamiento deben ser al menos 0")
        @Max(value = 600, message = "Los minutos de entrenamiento no pueden pasar de 600")
        Integer trainingMinutes,

        TrainingIntensity trainingIntensity,
        TrainingType trainingType,
        String changeReason) {
}
