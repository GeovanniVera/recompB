package com.geovanni.miscalorias.catalog.domain;

import java.math.BigDecimal;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** One ingredient of a recipe, with the nutritional values frozen as JSON. */
@Entity
@Table(name = "recipe_items")
public class RecipeItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipe_id", nullable = false)
    private Recipe recipe;

    @Column(name = "food_item_id", nullable = false)
    private Long foodItemId;

    @Column(name = "food_unit_id", nullable = false)
    private Long foodUnitId;

    @Column(nullable = false, precision = 10, scale = 3)
    private BigDecimal quantity;

    @Column(name = "grams_equivalent", nullable = false, precision = 10, scale = 3)
    private BigDecimal gramsEquivalent;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "nutritional_snapshot", nullable = false, columnDefinition = "json")
    private IngredientSnapshot nutritionalSnapshot;

    protected RecipeItem() {
    }

    public RecipeItem(Long id, Recipe recipe, Long foodItemId, Long foodUnitId,
            BigDecimal quantity, BigDecimal gramsEquivalent, IngredientSnapshot nutritionalSnapshot) {
        this.id = id;
        this.recipe = recipe;
        this.foodItemId = foodItemId;
        this.foodUnitId = foodUnitId;
        this.quantity = quantity;
        this.gramsEquivalent = gramsEquivalent;
        this.nutritionalSnapshot = nutritionalSnapshot;
    }

    void setRecipe(Recipe recipe) {
        this.recipe = recipe;
    }

    public Long getId() {
        return id;
    }

    public Recipe getRecipe() {
        return recipe;
    }

    public Long getFoodItemId() {
        return foodItemId;
    }

    public Long getFoodUnitId() {
        return foodUnitId;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public BigDecimal getGramsEquivalent() {
        return gramsEquivalent;
    }

    public IngredientSnapshot getNutritionalSnapshot() {
        return nutritionalSnapshot;
    }
}
