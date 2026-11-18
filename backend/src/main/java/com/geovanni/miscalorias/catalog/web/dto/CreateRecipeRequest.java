package com.geovanni.miscalorias.catalog.web.dto;

import java.math.BigDecimal;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

/** A recipe to create. A null finalWeightG defaults to the raw ingredient sum. */
public record CreateRecipeRequest(
        @NotBlank(message = "El título es obligatorio")
        @Size(max = 160, message = "El título no puede pasar de 160 caracteres")
        String title,

        String description,

        @Min(value = 1, message = "Las porciones deben ser al menos 1")
        Integer portions,

        @DecimalMin(value = "0.01", message = "El peso final debe ser mayor a cero")
        BigDecimal finalWeightG,

        @NotEmpty(message = "La receta debe tener al menos un ingrediente")
        @Valid
        List<CreateRecipeItemRequest> items) {
}
