package com.geovanni.miscalorias.catalog.web.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

/** One ingredient selected from the catalog and one of its usable units. */
public record CreateRecipeItemRequest(
        @NotNull(message = "El alimento es obligatorio")
        Long foodItemId,

        @NotNull(message = "La unidad es obligatoria")
        Long foodUnitId,

        @NotNull(message = "La cantidad es obligatoria")
        @DecimalMin(value = "0.001", message = "La cantidad debe ser mayor a cero")
        @Digits(integer = 7, fraction = 3, message = "La cantidad no es válida")
        BigDecimal quantity) {
}
