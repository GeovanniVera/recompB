package com.geovanni.miscalorias.catalog.web.dto;

import java.math.BigDecimal;

import com.geovanni.miscalorias.catalog.domain.IngredientSnapshot;
import com.geovanni.miscalorias.catalog.domain.NutritionalBasis;

/**
 * Saved ingredient. Names, labels, basis and the last four macros are read from
 * the persisted snapshot, never from the live catalog food.
 */
public record RecipeItemResponse(
        Long id,
        Long foodItemId,
        String foodName,
        Long foodUnitId,
        String unitLabel,
        NutritionalBasis basis,
        BigDecimal quantity,
        BigDecimal gramsEquivalent,
        IngredientSnapshot nutritionalSnapshot,
        BigDecimal kcal,
        BigDecimal proteinG,
        BigDecimal carbsG,
        BigDecimal fatG) {
}
