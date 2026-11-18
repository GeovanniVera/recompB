package com.geovanni.miscalorias.daily.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

/**
 * A logged food. Values are denormalized on purpose: editing a catalog item later
 * must not rewrite historical logs (RN-009). Catalog references are scalar Long
 * ids instead of associations, so each column is mapped once and the existing
 * getters remain clean.
 */
@Entity
@Table(name = "meal_entries")
public class MealEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "daily_log_id", nullable = false)
    private DailyLog dailyLog;

    @Column(name = "food_item_id")
    private Long foodItemId;

    @Column(name = "recipe_id")
    private Long recipeId;

    @Column(name = "entry_name", nullable = false, length = 200)
    private String entryName;

    @Column(precision = 7, scale = 2)
    private BigDecimal grams;

    @Column(nullable = false, precision = 8, scale = 2)
    private BigDecimal kcal;

    @Column(nullable = false, precision = 8, scale = 2)
    private BigDecimal protein;

    @Column(nullable = false, precision = 8, scale = 2)
    private BigDecimal carbs;

    @Column(nullable = false, precision = 8, scale = 2)
    private BigDecimal fat;

    @Column(name = "is_off_plan", nullable = false)
    private boolean offPlan = false;

    @Column(name = "logged_time", length = 10)
    private String loggedTime;

    @Enumerated(EnumType.STRING)
    @Column(name = "meal_type", nullable = false, length = 25)
    private MealType mealType = MealType.UNCLASSIFIED;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 20)
    private EntrySourceType sourceType = EntrySourceType.LEGACY;

    @Column(name = "quantity", precision = 10, scale = 3)
    private BigDecimal quantity;

    @Column(name = "unit_id")
    private Long unitId;

    @Column(name = "unit_label", length = 60)
    private String unitLabel;

    @Column(name = "grams_equivalent", precision = 10, scale = 3)
    private BigDecimal gramsEquivalent;

    @Column(name = "logged_at", nullable = false)
    private LocalTime loggedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected MealEntry() {
    }

    /** Original constructor, kept unchanged for every legacy caller. */
    public MealEntry(DailyLog dailyLog, Long foodItemId, String entryName, BigDecimal grams,
            BigDecimal kcal, BigDecimal protein, BigDecimal carbs, BigDecimal fat,
            boolean offPlan, String loggedTime) {
        this.dailyLog = dailyLog;
        this.foodItemId = foodItemId;
        this.entryName = entryName;
        this.grams = grams;
        this.kcal = kcal;
        this.protein = protein;
        this.carbs = carbs;
        this.fat = fat;
        this.offPlan = offPlan;
        this.loggedTime = loggedTime;
    }

    /** Rich constructor used by the structured add path; null enums get their legacy defaults. */
    public MealEntry(DailyLog dailyLog, Long foodItemId, Long recipeId, String entryName,
            BigDecimal grams, BigDecimal kcal, BigDecimal protein, BigDecimal carbs, BigDecimal fat,
            boolean offPlan, String loggedTime, MealType mealType, EntrySourceType sourceType,
            BigDecimal quantity, Long unitId, String unitLabel, BigDecimal gramsEquivalent,
            LocalTime loggedAt, Instant updatedAt) {
        this(dailyLog, foodItemId, entryName, grams, kcal, protein, carbs, fat, offPlan, loggedTime);
        this.recipeId = recipeId;
        this.mealType = mealType == null ? MealType.UNCLASSIFIED : mealType;
        this.sourceType = sourceType == null ? EntrySourceType.LEGACY : sourceType;
        this.quantity = quantity;
        this.unitId = unitId;
        this.unitLabel = unitLabel;
        this.gramsEquivalent = gramsEquivalent;
        this.loggedAt = loggedAt;
        this.updatedAt = updatedAt;
    }

    /** Replaces the frozen portion on the explicit edit path only (RN-009). */
    public void applyRecalculatedPortion(BigDecimal quantity, BigDecimal gramsEquivalent,
            BigDecimal grams, BigDecimal kcal, BigDecimal protein, BigDecimal carbs, BigDecimal fat) {
        this.quantity = quantity;
        this.gramsEquivalent = gramsEquivalent;
        this.grams = grams;
        this.kcal = kcal;
        this.protein = protein;
        this.carbs = carbs;
        this.fat = fat;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
        if (this.updatedAt == null) {
            this.updatedAt = this.createdAt;
        }
        if (this.loggedAt == null) {
            this.loggedAt = LocalTime.NOON;
        }
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public DailyLog getDailyLog() {
        return dailyLog;
    }

    public Long getFoodItemId() {
        return foodItemId;
    }

    public Long getRecipeId() {
        return recipeId;
    }

    public String getEntryName() {
        return entryName;
    }

    public BigDecimal getGrams() {
        return grams;
    }

    public BigDecimal getKcal() {
        return kcal;
    }

    public BigDecimal getProtein() {
        return protein;
    }

    public BigDecimal getCarbs() {
        return carbs;
    }

    public BigDecimal getFat() {
        return fat;
    }

    public boolean isOffPlan() {
        return offPlan;
    }

    public String getLoggedTime() {
        return loggedTime;
    }

    public MealType getMealType() {
        return mealType;
    }

    public EntrySourceType getSourceType() {
        return sourceType;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public Long getUnitId() {
        return unitId;
    }

    public String getUnitLabel() {
        return unitLabel;
    }

    public BigDecimal getGramsEquivalent() {
        return gramsEquivalent;
    }

    public LocalTime getLoggedAt() {
        return loggedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setMealType(MealType mealType) {
        this.mealType = mealType;
    }

    public void setLoggedAt(LocalTime loggedAt) {
        this.loggedAt = loggedAt;
    }

    public void setLoggedTime(String loggedTime) {
        this.loggedTime = loggedTime;
    }

    public void setQuantity(BigDecimal quantity) {
        this.quantity = quantity;
    }

    public void setGramsEquivalent(BigDecimal gramsEquivalent) {
        this.gramsEquivalent = gramsEquivalent;
    }

    public void setEntryName(String entryName) {
        this.entryName = entryName;
    }
}
