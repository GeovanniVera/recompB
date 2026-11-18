package com.geovanni.miscalorias.daily.web.dto;

import java.math.BigDecimal;
import java.time.LocalTime;

import com.geovanni.miscalorias.daily.domain.EntrySourceType;
import com.geovanni.miscalorias.daily.domain.MealType;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Generic meal-entry request. Only the fields relevant to {@code sourceType} are
 * required; cross-field validation is performed by the service so the legacy
 * adapters can reuse the same mapping.
 */
public record CreateMealEntryRequest(
        @NotNull(message = "El tipo de entrada es obligatorio")
        EntrySourceType sourceType,

        Long foodItemId,

        Long unitId,

        @DecimalMin(value = "0.001", message = "La cantidad debe ser mayor a cero")
        @Digits(integer = 7, fraction = 3, message = "La cantidad tiene un formato inválido")
        BigDecimal quantity,

        Long recipeId,

        @Min(value = 1, message = "Las porciones deben ser al menos 1")
        Integer portionCount,

        @DecimalMin(value = "0.001", message = "Los gramos consumidos deben ser mayores a cero")
        BigDecimal consumedGrams,

        @Size(max = 200, message = "El nombre no puede pasar de 200 caracteres")
        String entryName,

        @DecimalMin(value = "0", message = "Las kcal no pueden ser negativas")
        @Digits(integer = 6, fraction = 2, message = "Las kcal tienen un formato inválido")
        BigDecimal kcal,

        @DecimalMin(value = "0", message = "Las proteínas no pueden ser negativas")
        @Digits(integer = 6, fraction = 2, message = "Las proteínas tienen un formato inválido")
        BigDecimal protein,

        @DecimalMin(value = "0", message = "Los carbohidratos no pueden ser negativos")
        @Digits(integer = 6, fraction = 2, message = "Los carbohidratos tienen un formato inválido")
        BigDecimal carbs,

        @DecimalMin(value = "0", message = "Las grasas no pueden ser negativas")
        @Digits(integer = 6, fraction = 2, message = "Las grasas tienen un formato inválido")
        BigDecimal fat,

        MealType mealType,

        LocalTime loggedAt) {
}
