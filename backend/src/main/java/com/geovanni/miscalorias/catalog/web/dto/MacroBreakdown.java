package com.geovanni.miscalorias.catalog.web.dto;

import java.math.BigDecimal;

/** Macros rounded with HALF_UP: kcal to 0 decimals, grams to 2. */
public record MacroBreakdown(
        BigDecimal kcal,
        BigDecimal proteinG,
        BigDecimal carbsG,
        BigDecimal fatG) {
}
