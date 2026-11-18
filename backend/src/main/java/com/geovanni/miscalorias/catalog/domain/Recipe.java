package com.geovanni.miscalorias.catalog.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

/** A user's recipe with its frozen ingredient snapshots. */
@Entity
@Table(name = "recipes")
public class Recipe {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false, length = 160)
    private String title;

    @Column(columnDefinition = "text")
    private String description;

    @Column(name = "total_weight_g", nullable = false, precision = 10, scale = 2)
    private BigDecimal totalWeightG;

    @Column(nullable = false)
    private int portions;

    @Column(name = "final_weight_g", nullable = false, precision = 10, scale = 2)
    private BigDecimal finalWeightG;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RecipeStatus status = RecipeStatus.ACTIVE;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "recipe", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<RecipeItem> items = new ArrayList<>();

    protected Recipe() {
    }

    public Recipe(Long userId, String title, String description, int portions,
            BigDecimal totalWeightG, BigDecimal finalWeightG, RecipeStatus status) {
        this.userId = userId;
        this.title = title;
        this.description = description;
        this.portions = portions;
        this.totalWeightG = totalWeightG;
        this.finalWeightG = finalWeightG;
        this.status = status;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        if (this.updatedAt == null) {
            this.updatedAt = now;
        }
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    /** Adds an item and keeps its back-reference in sync. */
    public void addItem(RecipeItem item) {
        item.setRecipe(this);
        this.items.add(item);
    }

    /** Replaces the whole composition; orphan removal deletes the old rows. */
    public void replaceItems(List<RecipeItem> newItems) {
        this.items.clear();
        for (RecipeItem item : newItems) {
            addItem(item);
        }
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public BigDecimal getTotalWeightG() {
        return totalWeightG;
    }

    public int getPortions() {
        return portions;
    }

    public BigDecimal getFinalWeightG() {
        return finalWeightG;
    }

    public RecipeStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public List<RecipeItem> getItems() {
        return items;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public void setPortions(int portions) {
        this.portions = portions;
    }

    public void setFinalWeightG(BigDecimal finalWeightG) {
        this.finalWeightG = finalWeightG;
    }

    public void setTotalWeightG(BigDecimal totalWeightG) {
        this.totalWeightG = totalWeightG;
    }

    public void setStatus(RecipeStatus status) {
        this.status = status;
    }
}
