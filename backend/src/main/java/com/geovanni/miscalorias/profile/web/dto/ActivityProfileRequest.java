package com.geovanni.miscalorias.profile.web.dto;

import com.geovanni.miscalorias.profile.domain.DailyActivityLevel;
import com.geovanni.miscalorias.profile.domain.TrainingIntensity;
import com.geovanni.miscalorias.profile.domain.TrainingType;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ActivityProfileRequest(
        @NotNull(message = "El nivel de actividad es obligatorio")
        DailyActivityLevel dailyActivityLevel,

        @Min(value = 0, message = "Los días de entrenamiento deben ser al menos 0")
        @Max(value = 7, message = "Los días de entrenamiento no pueden pasar de 7")
        int trainingDaysPerWeek,

        @Min(value = 0, message = "Los minutos de entrenamiento deben ser al menos 0")
        @Max(value = 600, message = "Los minutos de entrenamiento no pueden pasar de 600")
        int trainingMinutes,

        @NotNull(message = "La intensidad es obligatoria")
        TrainingIntensity trainingIntensity,

        @NotNull(message = "El tipo de entrenamiento es obligatorio")
        TrainingType trainingType) {
}
