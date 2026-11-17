package com.geovanni.miscalorias.catalog.domain;

/**
 * Unit in which the macro values of a food are expressed ("per 100 g" or
 * "per 100 ml"). Legacy rows always use {@link #PER_100_G}.
 */
public enum NutritionalBasis {
    PER_100_G,
    PER_100_ML
}
