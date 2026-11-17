package com.geovanni.miscalorias.catalog.web.dto;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record FoodUnitResponse(
        Long id,
        Long foodItemId,
        String label,
        BigDecimal gramsEquivalent,
        boolean isDefault) {
}
