package com.geovanni.miscalorias.daily.domain;

/** How a meal entry was produced. LEGACY preserves rows created before V11. */
public enum EntrySourceType {
    FOOD,
    RECIPE,
    OFF_PLAN,
    QUICK_PLATE,
    LEGACY
}
