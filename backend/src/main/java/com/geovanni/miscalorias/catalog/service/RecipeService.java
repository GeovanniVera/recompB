package com.geovanni.miscalorias.catalog.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.geovanni.miscalorias.catalog.domain.FoodItem;
import com.geovanni.miscalorias.catalog.domain.FoodPortion;
import com.geovanni.miscalorias.catalog.domain.FoodUnit;
import com.geovanni.miscalorias.catalog.domain.IngredientSnapshot;
import com.geovanni.miscalorias.catalog.domain.Recipe;
import com.geovanni.miscalorias.catalog.domain.RecipeItem;
import com.geovanni.miscalorias.catalog.domain.RecipeStatus;
import com.geovanni.miscalorias.catalog.repository.RecipeRepository;
import com.geovanni.miscalorias.catalog.web.dto.CreateRecipeItemRequest;
import com.geovanni.miscalorias.catalog.web.dto.CreateRecipeRequest;
import com.geovanni.miscalorias.catalog.web.dto.MacroBreakdown;
import com.geovanni.miscalorias.catalog.web.dto.RecipeDetailResponse;
import com.geovanni.miscalorias.catalog.web.dto.RecipeItemResponse;
import com.geovanni.miscalorias.catalog.web.dto.RecipeResponse;
import com.geovanni.miscalorias.catalog.web.dto.UpdateRecipeRequest;
import com.geovanni.miscalorias.shared.web.ApiException;
import com.geovanni.miscalorias.shared.web.ResourceNotFoundException;

/**
 * Recipe composition and macro derivation. Every breakdown is computed from the
 * persisted ingredient snapshots, so a response always reflects what was saved
 * even if the catalog food changes later.
 */
@Service
public class RecipeService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final int KCAL_SCALE = 0;
    private static final int GRAM_SCALE = 2;

    private final RecipeRepository recipeRepository;
    private final FoodItemService foodItemService;
    private final FoodUnitService foodUnitService;

    public RecipeService(RecipeRepository recipeRepository, FoodItemService foodItemService,
            FoodUnitService foodUnitService) {
        this.recipeRepository = recipeRepository;
        this.foodItemService = foodItemService;
        this.foodUnitService = foodUnitService;
    }

    @Transactional
    public RecipeDetailResponse createRecipe(Long userId, CreateRecipeRequest request) {
        validate(request.title(), request.portions(), request.items());
        List<RecipeItem> items = buildItems(userId, request.items());
        BigDecimal totalWeightG = sumWeights(items).setScale(GRAM_SCALE, RoundingMode.HALF_UP);
        BigDecimal finalWeightG = resolveFinalWeight(request.finalWeightG(), totalWeightG);

        Recipe recipe = new Recipe(userId, request.title().trim(), request.description(),
                request.portions(), totalWeightG, finalWeightG, RecipeStatus.ACTIVE);
        for (RecipeItem item : items) {
            recipe.addItem(item);
        }
        return toDetail(recipeRepository.saveAndFlush(recipe));
    }

    @Transactional
    public RecipeDetailResponse updateRecipe(Long userId, Long recipeId, UpdateRecipeRequest request) {
        Recipe recipe = requireOwned(userId, recipeId);
        if (recipe.getStatus() != RecipeStatus.ACTIVE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_request",
                    "No puedes editar una receta archivada");
        }
        validate(request.title(), request.portions(), request.items());
        List<RecipeItem> items = buildItems(userId, request.items());
        BigDecimal totalWeightG = sumWeights(items).setScale(GRAM_SCALE, RoundingMode.HALF_UP);
        BigDecimal finalWeightG = resolveFinalWeight(request.finalWeightG(), totalWeightG);

        recipe.setTitle(request.title().trim());
        recipe.setDescription(request.description());
        recipe.setPortions(request.portions());
        recipe.setTotalWeightG(totalWeightG);
        recipe.setFinalWeightG(finalWeightG);
        recipe.replaceItems(items);
        return toDetail(recipeRepository.saveAndFlush(recipe));
    }

    @Transactional
    public void archiveRecipe(Long userId, Long recipeId) {
        Recipe recipe = requireOwned(userId, recipeId);
        recipe.setStatus(RecipeStatus.ARCHIVED);
        recipeRepository.saveAndFlush(recipe);
    }

    @Transactional(readOnly = true)
    public List<RecipeResponse> getUserRecipes(Long userId) {
        return recipeRepository.findByUserIdAndStatusOrderByUpdatedAtDesc(userId, RecipeStatus.ACTIVE)
                .stream()
                .map(this::toSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public RecipeDetailResponse getRecipeDetail(Long userId, Long recipeId) {
        return toDetail(requireOwned(userId, recipeId));
    }

    // ---------- macro breakdown helpers (public for unit tests) ----------

    public MacroBreakdown totalsOf(List<RecipeItem> items) {
        BigDecimal kcal = BigDecimal.ZERO;
        BigDecimal proteinG = BigDecimal.ZERO;
        BigDecimal carbsG = BigDecimal.ZERO;
        BigDecimal fatG = BigDecimal.ZERO;
        if (items != null) {
            for (RecipeItem item : items) {
                IngredientSnapshot snapshot = item.getNutritionalSnapshot();
                kcal = kcal.add(snapshot.kcal());
                proteinG = proteinG.add(snapshot.proteinG());
                carbsG = carbsG.add(snapshot.carbsG());
                fatG = fatG.add(snapshot.fatG());
            }
        }
        return new MacroBreakdown(
                kcal.setScale(KCAL_SCALE, RoundingMode.HALF_UP),
                proteinG.setScale(GRAM_SCALE, RoundingMode.HALF_UP),
                carbsG.setScale(GRAM_SCALE, RoundingMode.HALF_UP),
                fatG.setScale(GRAM_SCALE, RoundingMode.HALF_UP));
    }

    public MacroBreakdown perPortion(MacroBreakdown totals, int portions) {
        if (portions < 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_request",
                    "Las porciones deben ser al menos 1");
        }
        return divideEach(totals, BigDecimal.ONE, BigDecimal.valueOf(portions),
                KCAL_SCALE, GRAM_SCALE);
    }

    /** Macros per 100 g of the FINAL (cooked) weight: totals * 100 / finalWeightG. */
    public MacroBreakdown perFinalWeight(MacroBreakdown totals, BigDecimal finalWeightG) {
        return divideEach(totals, HUNDRED, finalWeightG, KCAL_SCALE, GRAM_SCALE);
    }

    /** Macros per 1 g of the FINAL weight: totals / finalWeightG. */
    public MacroBreakdown perGramFinal(MacroBreakdown totals, BigDecimal finalWeightG) {
        return divideEach(totals, BigDecimal.ONE, finalWeightG, KCAL_SCALE, GRAM_SCALE);
    }

    /** Macros for an arbitrary consumed amount of the FINAL weight. */
    public MacroBreakdown forConsumedGrams(MacroBreakdown totals, BigDecimal consumedGrams,
            BigDecimal finalWeightG) {
        if (consumedGrams == null || consumedGrams.signum() <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_request",
                    "La cantidad consumida debe ser mayor a cero");
        }
        return divideEach(totals, consumedGrams, finalWeightG, KCAL_SCALE, GRAM_SCALE);
    }

    // ---------- internals ----------

    private void validate(String title, Integer portions, List<CreateRecipeItemRequest> items) {
        if (title == null || title.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_request",
                    "El título de la receta es obligatorio");
        }
        if (portions == null || portions < 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_request",
                    "Las porciones deben ser al menos 1");
        }
        if (items == null || items.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_request",
                    "La receta debe tener al menos un ingrediente");
        }
    }

    /**
     * Recomposes every item from the catalog: visibility, unit usability and the
     * portion calculation are delegated to the existing services (RN-010/RN-014),
     * and their results are frozen in the snapshot.
     */
    private List<RecipeItem> buildItems(Long userId, List<CreateRecipeItemRequest> requests) {
        List<RecipeItem> items = new ArrayList<>();
        for (CreateRecipeItemRequest request : requests) {
            Long foodId = request.foodItemId();
            Long unitId = request.foodUnitId();
            FoodItem food = foodItemService.requireVisibleFood(foodId, userId);
            FoodUnit unit = foodUnitService.requireUsableUnit(foodId, unitId);
            FoodPortion portion = foodUnitService.calculatePortion(foodId, unitId, request.quantity());
            IngredientSnapshot snapshot = new IngredientSnapshot(
                    food.getName(), unit.getLabel(), food.getBasis(),
                    portion.kcal(), portion.proteinG(), portion.carbsG(), portion.fatG());
            items.add(new RecipeItem(null, null, foodId, unitId, request.quantity(),
                    portion.baseAmount(), snapshot));
        }
        return items;
    }

    private BigDecimal sumWeights(List<RecipeItem> items) {
        return items.stream()
                .map(RecipeItem::getGramsEquivalent)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal resolveFinalWeight(BigDecimal requested, BigDecimal totalWeightG) {
        BigDecimal resolved = requested == null ? totalWeightG : requested;
        if (resolved.signum() <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_request",
                    "El peso final debe ser mayor a cero");
        }
        return resolved.setScale(GRAM_SCALE, RoundingMode.HALF_UP);
    }

    private Recipe requireOwned(Long userId, Long recipeId) {
        return recipeRepository.findByIdAndUserId(recipeId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("No encontramos esa receta"));
    }

    private MacroBreakdown divideEach(MacroBreakdown totals, BigDecimal numeratorFactor,
            BigDecimal denominator, int kcalScale, int gramScale) {
        if (denominator == null || denominator.signum() <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_request",
                    "El peso final debe ser mayor a cero");
        }
        return new MacroBreakdown(
                totals.kcal().multiply(numeratorFactor).divide(denominator, kcalScale, RoundingMode.HALF_UP),
                totals.proteinG().multiply(numeratorFactor).divide(denominator, gramScale, RoundingMode.HALF_UP),
                totals.carbsG().multiply(numeratorFactor).divide(denominator, gramScale, RoundingMode.HALF_UP),
                totals.fatG().multiply(numeratorFactor).divide(denominator, gramScale, RoundingMode.HALF_UP));
    }

    private RecipeResponse toSummary(Recipe recipe) {
        MacroBreakdown totals = totalsOf(recipe.getItems());
        return new RecipeResponse(
                recipe.getId(), recipe.getTitle(), recipe.getDescription(), recipe.getPortions(),
                recipe.getTotalWeightG(), recipe.getFinalWeightG(), recipe.getStatus(),
                recipe.getCreatedAt(), recipe.getUpdatedAt(),
                totals, perPortion(totals, recipe.getPortions()),
                perFinalWeight(totals, recipe.getFinalWeightG()));
    }

    private RecipeDetailResponse toDetail(Recipe recipe) {
        MacroBreakdown totals = totalsOf(recipe.getItems());
        return new RecipeDetailResponse(
                recipe.getId(), recipe.getTitle(), recipe.getDescription(), recipe.getPortions(),
                recipe.getTotalWeightG(), recipe.getFinalWeightG(), recipe.getStatus(),
                recipe.getCreatedAt(), recipe.getUpdatedAt(),
                totals, perPortion(totals, recipe.getPortions()),
                perFinalWeight(totals, recipe.getFinalWeightG()),
                recipe.getItems().stream().map(this::toItemResponse).toList(),
                perGramFinal(totals, recipe.getFinalWeightG()));
    }

    private RecipeItemResponse toItemResponse(RecipeItem item) {
        IngredientSnapshot snapshot = item.getNutritionalSnapshot();
        return new RecipeItemResponse(
                item.getId(), item.getFoodItemId(), snapshot.foodName(), item.getFoodUnitId(),
                snapshot.unitLabel(), snapshot.basis(), item.getQuantity(), item.getGramsEquivalent(),
                snapshot, snapshot.kcal(), snapshot.proteinG(), snapshot.carbsG(), snapshot.fatG());
    }
}
