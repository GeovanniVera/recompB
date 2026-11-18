package com.geovanni.miscalorias.daily.web.dto;

import java.math.BigDecimal;
import java.time.LocalTime;

import com.geovanni.miscalorias.daily.domain.MealType;

import jakarta.validation.constraints.DecimalMin;

/** Partial edit of a meal entry. Every field is optional. */
public record UpdateMealEntryRequest(
        MealType mealType,

        LocalTime loggedAt,

        @DecimalMin(value = "0.001", message = "La cantidad debe ser mayor a cero")
        BigDecimal quantity) {
}
