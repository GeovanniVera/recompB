package com.geovanni.miscalorias.catalog.web.dto;

import java.math.BigDecimal;
import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.geovanni.miscalorias.catalog.domain.RecipeStatus;

/** Summary of a recipe for list responses; items are omitted. */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record RecipeResponse(
        Long id,
        String title,
        String description,
        Integer portions,
        BigDecimal totalWeightG,
        BigDecimal finalWeightG,
        RecipeStatus status,
        Instant createdAt,
        Instant updatedAt,
        MacroBreakdown totals,
        MacroBreakdown perPortion,
        MacroBreakdown per100gFinal) {
}
