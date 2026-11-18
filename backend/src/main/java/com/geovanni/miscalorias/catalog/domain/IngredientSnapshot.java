package com.geovanni.miscalorias.catalog.domain;

import java.math.BigDecimal;

/**
 * Immutable nutritional values frozen when an ingredient is added to a recipe.
 * Persisted as JSON: later changes to the catalog food never alter a saved recipe.
 *
 * @param foodName   display name captured at recipe creation time
 * @param unitLabel  display label of the selected unit
 * @param basis      nutritional basis of the food at creation time
 * @param kcal       calculated kilocalories for the ingredient
 * @param proteinG   calculated protein in grams
 * @param carbsG     calculated carbohydrates in grams
 * @param fatG       calculated fat in grams
 */
public record IngredientSnapshot(
        String foodName,
        String unitLabel,
        NutritionalBasis basis,
        BigDecimal kcal,
        BigDecimal proteinG,
        BigDecimal carbsG,
        BigDecimal fatG) {
}
