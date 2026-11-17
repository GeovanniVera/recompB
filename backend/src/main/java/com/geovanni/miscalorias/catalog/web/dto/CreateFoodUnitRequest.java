package com.geovanni.miscalorias.catalog.web.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * A unit definition. {@code gramsEquivalent} may be null for an ambiguous label,
 * but such a unit cannot be used for calculation (RN-010).
 */
public record CreateFoodUnitRequest(
        @NotBlank(message = "La etiqueta de la unidad es obligatoria")
        @Size(max = 60, message = "La etiqueta no puede pasar de 60 caracteres")
        String label,

        @DecimalMin(value = "0.001", message = "La equivalencia debe ser mayor a cero")
        @Digits(integer = 7, fraction = 3)
        BigDecimal gramsEquivalent,

        Boolean isDefault) {
}
