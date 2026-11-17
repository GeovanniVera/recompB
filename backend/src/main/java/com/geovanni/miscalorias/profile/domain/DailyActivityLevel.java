package com.geovanni.miscalorias.profile.domain;

/**
 * How active the day-to-day life is, excluding deliberate training.
 * {@link #LEGACY} keeps the split-profile migration backwards compatible.
 */
public enum DailyActivityLevel {
    SEDENTARY,
    LIGHT,
    MODERATE,
    ACTIVE,
    VERY_ACTIVE,
    LEGACY
}
