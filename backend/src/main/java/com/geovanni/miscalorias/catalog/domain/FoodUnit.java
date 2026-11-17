package com.geovanni.miscalorias.catalog.domain;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/**
 * A named portion of a food. Standard labels ({@code g}, {@code kg} for solid
 * foods and {@code ml}, {@code l} for liquid foods) have exact factors; custom
 * labels only work for calculation when {@code gramsEquivalent} is defined.
 */
@Entity
@Table(name = "food_units")
public class FoodUnit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "food_item_id", nullable = false)
    private FoodItem foodItem;

    @Column(nullable = false, length = 60)
    private String label;

    @Column(name = "grams_equivalent", precision = 10, scale = 3)
    private BigDecimal gramsEquivalent;

    @Column(name = "is_default", nullable = false)
    private boolean isDefault;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected FoodUnit() {
    }

    public FoodUnit(FoodItem foodItem, String label, BigDecimal gramsEquivalent, boolean isDefault) {
        this.foodItem = foodItem;
        this.label = label;
        this.gramsEquivalent = gramsEquivalent;
        this.isDefault = isDefault;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public FoodItem getFoodItem() {
        return foodItem;
    }

    public String getLabel() {
        return label;
    }

    public BigDecimal getGramsEquivalent() {
        return gramsEquivalent;
    }

    public boolean isDefault() {
        return isDefault;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setGramsEquivalent(BigDecimal gramsEquivalent) {
        this.gramsEquivalent = gramsEquivalent;
    }

    public void setDefault(boolean isDefault) {
        this.isDefault = isDefault;
    }
}
