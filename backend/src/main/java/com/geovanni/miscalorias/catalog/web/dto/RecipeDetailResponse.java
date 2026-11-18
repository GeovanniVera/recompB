package com.geovanni.miscalorias.catalog.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.geovanni.miscalorias.catalog.domain.RecipeStatus;

/** Full recipe detail, including the frozen items and per-gram values. */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record RecipeDetailResponse(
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
        MacroBreakdown per100gFinal,
        List<RecipeItemResponse> items,
        MacroBreakdown perGramFinal) {
}
