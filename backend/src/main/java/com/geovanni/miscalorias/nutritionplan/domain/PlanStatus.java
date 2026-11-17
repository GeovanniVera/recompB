package com.geovanni.miscalorias.nutritionplan.domain;

/**
 * Lifecycle of a nutrition plan. Only one {@link #ACTIVE} plan can exist per
 * user; the database enforces it with a unique index over a generated column.
 */
public enum PlanStatus {
    DRAFT,
    ACTIVE,
    SUPERSEDED,
    CANCELLED
}
