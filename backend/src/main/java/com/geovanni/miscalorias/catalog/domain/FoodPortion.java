package com.geovanni.miscalorias.catalog.domain;

import java.math.BigDecimal;

/**
 * Result of scaling a food's per-100 values to a concrete portion.
 *
 * @param baseAmount base-unit amount (grams for PER_100_G, ml for PER_100_ML)
 * @param kcal       rounded to whole kcal
 * @param proteinG   protein in grams
 * @param carbsG     carbohydrates in grams
 * @param fatG       fat in grams
 */
public record FoodPortion(
        BigDecimal baseAmount,
        BigDecimal kcal,
        BigDecimal proteinG,
        BigDecimal carbsG,
        BigDecimal fatG) {
}
