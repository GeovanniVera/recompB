package com.geovanni.miscalorias.catalog.domain;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

/**
 * Food item. {@code userId == null} means the shared 3B catalog; a value means the
 * item was created by that user.
 */
@Entity
@Table(name = "food_items")
public class FoodItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(name = "state_tag", nullable = false, length = 30)
    private String stateTag;

    @Column(name = "kcal_per_100g", nullable = false, precision = 6, scale = 2)
    private BigDecimal kcalPer100g;

    @Column(name = "protein_per_100g", nullable = false, precision = 6, scale = 2)
    private BigDecimal proteinPer100g;

    @Column(name = "carbs_per_100g", nullable = false, precision = 6, scale = 2)
    private BigDecimal carbsPer100g;

    @Column(name = "fat_per_100g", nullable = false, precision = 6, scale = 2)
    private BigDecimal fatPer100g;

    @Column(name = "quick_grams_json", length = 100)
    private String quickGramsJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope", nullable = false, length = 20)
    private FoodScope scope = FoodScope.SYSTEM;

    @Enumerated(EnumType.STRING)
    @Column(name = "basis", nullable = false, length = 20)
    private NutritionalBasis basis = NutritionalBasis.PER_100_G;

    @Column(name = "brand", length = 120)
    private String brand;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected FoodItem() {
    }

    /**
     * Legacy constructor. Legacy foods start as PER_100_G; their ambiguous quick
     * amounts are left untouched (RN-010/RN-014).
     */
    public FoodItem(Long userId, String name, String stateTag, BigDecimal kcalPer100g,
            BigDecimal proteinPer100g, BigDecimal carbsPer100g, BigDecimal fatPer100g,
            String quickGramsJson) {
        this(userId, name, stateTag, kcalPer100g, proteinPer100g, carbsPer100g, fatPer100g,
                quickGramsJson, userId == null ? FoodScope.SYSTEM : FoodScope.CUSTOM,
                NutritionalBasis.PER_100_G, null, null);
    }

    public FoodItem(Long userId, String name, String stateTag, BigDecimal kcalPer100g,
            BigDecimal proteinPer100g, BigDecimal carbsPer100g, BigDecimal fatPer100g,
            String quickGramsJson, FoodScope scope, NutritionalBasis basis, String brand,
            Instant deletedAt) {
        this.userId = userId;
        this.name = name;
        this.stateTag = stateTag;
        this.kcalPer100g = kcalPer100g;
        this.proteinPer100g = proteinPer100g;
        this.carbsPer100g = carbsPer100g;
        this.fatPer100g = fatPer100g;
        this.quickGramsJson = quickGramsJson;
        this.scope = scope;
        this.basis = basis;
        this.brand = brand;
        this.deletedAt = deletedAt;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
        if (this.updatedAt == null) {
            this.updatedAt = this.createdAt;
        }
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public boolean isVisibleTo(Long otherUserId) {
        return deletedAt == null && (userId == null || userId.equals(otherUserId));
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public String getStateTag() {
        return stateTag;
    }

    public BigDecimal getKcalPer100g() {
        return kcalPer100g;
    }

    public BigDecimal getProteinPer100g() {
        return proteinPer100g;
    }

    public BigDecimal getCarbsPer100g() {
        return carbsPer100g;
    }

    public BigDecimal getFatPer100g() {
        return fatPer100g;
    }

    public String getQuickGramsJson() {
        return quickGramsJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public FoodScope getScope() {
        return scope;
    }

    public NutritionalBasis getBasis() {
        return basis;
    }

    public String getBrand() {
        return brand;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    // Only CUSTOM-editable fields expose setters. Identity, ownership, scope and
    // creation time are immutable once the row exists.

    public void setName(String name) {
        this.name = name;
    }

    public void setStateTag(String stateTag) {
        this.stateTag = stateTag;
    }

    public void setKcalPer100g(BigDecimal kcalPer100g) {
        this.kcalPer100g = kcalPer100g;
    }

    public void setProteinPer100g(BigDecimal proteinPer100g) {
        this.proteinPer100g = proteinPer100g;
    }

    public void setCarbsPer100g(BigDecimal carbsPer100g) {
        this.carbsPer100g = carbsPer100g;
    }

    public void setFatPer100g(BigDecimal fatPer100g) {
        this.fatPer100g = fatPer100g;
    }

    public void setBasis(NutritionalBasis basis) {
        this.basis = basis;
    }

    public void setBrand(String brand) {
        this.brand = brand;
    }

    public void setQuickGramsJson(String quickGramsJson) {
        this.quickGramsJson = quickGramsJson;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
