package com.geovanni.miscalorias.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import com.geovanni.miscalorias.catalog.domain.FoodItem;
import com.geovanni.miscalorias.catalog.domain.FoodPortion;
import com.geovanni.miscalorias.catalog.domain.FoodScope;
import com.geovanni.miscalorias.catalog.domain.FoodUnit;
import com.geovanni.miscalorias.catalog.domain.IngredientSnapshot;
import com.geovanni.miscalorias.catalog.domain.NutritionalBasis;
import com.geovanni.miscalorias.catalog.domain.Recipe;
import com.geovanni.miscalorias.catalog.domain.RecipeItem;
import com.geovanni.miscalorias.catalog.domain.RecipeStatus;
import com.geovanni.miscalorias.catalog.repository.RecipeRepository;
import com.geovanni.miscalorias.catalog.web.dto.CreateRecipeItemRequest;
import com.geovanni.miscalorias.catalog.web.dto.CreateRecipeRequest;
import com.geovanni.miscalorias.catalog.web.dto.MacroBreakdown;
import com.geovanni.miscalorias.catalog.web.dto.RecipeDetailResponse;
import com.geovanni.miscalorias.catalog.web.dto.UpdateRecipeRequest;
import com.geovanni.miscalorias.shared.web.ApiException;

@ExtendWith(MockitoExtension.class)
class RecipeServiceTest {

    private static final Long USER_ID = 5L;
    private static final Long FOOD_ID = 10L;
    private static final Long UNIT_ID = 100L;
    private static final Long OTHER_FOOD_ID = 20L;
    private static final Long OTHER_UNIT_ID = 200L;
    private static final Long RECIPE_ID = 1L;

    @Mock
    private RecipeRepository recipeRepository;
    @Mock
    private FoodItemService foodItemService;
    @Mock
    private FoodUnitService foodUnitService;

    private RecipeService service;

    @BeforeEach
    void setUp() {
        service = new RecipeService(recipeRepository, foodItemService, foodUnitService);
    }

    @Test
    void singleIngredientCreateDefaultsFinalWeightToRawSum() {
        stubIngredient(FOOD_ID, UNIT_ID, food(FOOD_ID, "Pollo cocido"), "g",
                portion("200.000", "400", "60.00", "0.00", "8.00"));
        stubSave();

        CreateRecipeRequest request = new CreateRecipeRequest(
                " Pollo ", null, 2, null,
                List.of(new CreateRecipeItemRequest(FOOD_ID, UNIT_ID, new BigDecimal("200"))));

        RecipeDetailResponse response = service.createRecipe(USER_ID, request);

        assertThat(response.status()).isEqualTo(RecipeStatus.ACTIVE);
        assertThat(response.title()).isEqualTo("Pollo");
        assertThat(response.totalWeightG()).isEqualByComparingTo("200.00");
        assertThat(response.finalWeightG()).isEqualByComparingTo("200.00");
        assertThat(response.totals().kcal()).isEqualByComparingTo("400");
        assertThat(response.perPortion().kcal()).isEqualByComparingTo("200");
        assertThat(response.per100gFinal().kcal()).isEqualByComparingTo("200");
        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).foodName()).isEqualTo("Pollo cocido");
    }

    @Test
    void multiIngredientCreateDividesMacrosByPortions() {
        stubIngredient(FOOD_ID, UNIT_ID, food(FOOD_ID, "Pollo cocido"), "g",
                portion("150.000", "300", "45.00", "0.00", "6.00"));
        stubIngredient(OTHER_FOOD_ID, OTHER_UNIT_ID, food(OTHER_FOOD_ID, "Arroz cocido"), "g",
                portion("200.000", "260", "5.40", "56.00", "0.60"));
        stubSave();

        CreateRecipeRequest request = new CreateRecipeRequest(
                "Pollo con arroz", null, 4, null,
                List.of(
                        new CreateRecipeItemRequest(FOOD_ID, UNIT_ID, new BigDecimal("150")),
                        new CreateRecipeItemRequest(OTHER_FOOD_ID, OTHER_UNIT_ID, new BigDecimal("200"))));

        RecipeDetailResponse response = service.createRecipe(USER_ID, request);

        assertThat(response.items()).hasSize(2);
        assertThat(response.totalWeightG()).isEqualByComparingTo("350.00");
        assertThat(response.totals().kcal()).isEqualByComparingTo("560");
        assertThat(response.totals().proteinG()).isEqualByComparingTo("50.40");
        assertThat(response.totals().carbsG()).isEqualByComparingTo("56.00");
        assertThat(response.totals().fatG()).isEqualByComparingTo("6.60");
        assertThat(response.perPortion().kcal()).isEqualByComparingTo("140");
        assertThat(response.perPortion().proteinG()).isEqualByComparingTo("12.60");
        assertThat(response.perPortion().carbsG()).isEqualByComparingTo("14.00");
        assertThat(response.perPortion().fatG()).isEqualByComparingTo("1.65");
    }

    @Test
    void explicitFinalWeightChangesPer100gAndConsumedGrams() {
        stubIngredient(FOOD_ID, UNIT_ID, food(FOOD_ID, "Pollo cocido"), "g",
                portion("500.000", "1000", "150.00", "0.00", "20.00"));
        stubSave();

        CreateRecipeRequest request = new CreateRecipeRequest(
                "Pollo cocido", null, 1, new BigDecimal("380"),
                List.of(new CreateRecipeItemRequest(FOOD_ID, UNIT_ID, new BigDecimal("500"))));

        RecipeDetailResponse response = service.createRecipe(USER_ID, request);

        assertThat(response.totalWeightG()).isEqualByComparingTo("500.00");
        assertThat(response.finalWeightG()).isEqualByComparingTo("380.00");
        assertThat(response.totals().kcal()).isEqualByComparingTo("1000");
        assertThat(response.per100gFinal().kcal()).isEqualByComparingTo("263");
        assertThat(response.per100gFinal().kcal()).isNotEqualByComparingTo("200");

        MacroBreakdown consumed = service.forConsumedGrams(
                response.totals(), new BigDecimal("120"), response.finalWeightG());
        assertThat(consumed.kcal()).isEqualByComparingTo("316");
        assertThat(consumed.proteinG()).isEqualByComparingTo("47.37");
    }

    @Test
    void unitFromAnotherFoodIsRejected() {
        when(foodItemService.requireVisibleFood(FOOD_ID, USER_ID)).thenReturn(food(FOOD_ID, "Pollo cocido"));
        when(foodUnitService.requireUsableUnit(FOOD_ID, UNIT_ID)).thenReturn(unit("g"));
        when(foodUnitService.calculatePortion(eq(FOOD_ID), eq(UNIT_ID), any(BigDecimal.class)))
                .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "invalid_unit",
                        "La unidad no pertenece a este alimento"));

        CreateRecipeRequest request = new CreateRecipeRequest(
                "Pollo", null, 1, null,
                List.of(new CreateRecipeItemRequest(FOOD_ID, UNIT_ID, BigDecimal.ONE)));

        assertThatThrownBy(() -> service.createRecipe(USER_ID, request))
                .isInstanceOf(ApiException.class)
                .satisfies(error -> {
                    ApiException ex = (ApiException) error;
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getCode()).isEqualTo("invalid_unit");
                });
    }

    @Test
    void unitWithoutEquivalenceIsRejected() {
        when(foodItemService.requireVisibleFood(FOOD_ID, USER_ID)).thenReturn(food(FOOD_ID, "Pollo cocido"));
        when(foodUnitService.requireUsableUnit(FOOD_ID, UNIT_ID))
                .thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "invalid_unit",
                        "La unidad no tiene una equivalencia definida y no puede usarse para el cálculo"));

        CreateRecipeRequest request = new CreateRecipeRequest(
                "Pollo", null, 1, null,
                List.of(new CreateRecipeItemRequest(FOOD_ID, UNIT_ID, BigDecimal.ONE)));

        assertThatThrownBy(() -> service.createRecipe(USER_ID, request))
                .isInstanceOf(ApiException.class)
                .satisfies(error -> {
                    ApiException ex = (ApiException) error;
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getCode()).isEqualTo("invalid_unit");
                    assertThat(ex.getMessage()).contains("equivalencia");
                });
    }

    @Test
    void snapshotPreservesExactlyTheValuesAppliedAtCreation() {
        stubIngredient(FOOD_ID, UNIT_ID, food(FOOD_ID, "Pollo cocido"), "pieza",
                portion("60.000", "333", "12.34", "5.67", "8.90"));
        stubSave();

        CreateRecipeRequest request = new CreateRecipeRequest(
                "Pollo", "desc", 1, null,
                List.of(new CreateRecipeItemRequest(FOOD_ID, UNIT_ID, new BigDecimal("1"))));

        service.createRecipe(USER_ID, request);

        ArgumentCaptor<Recipe> captor = ArgumentCaptor.forClass(Recipe.class);
        verify(recipeRepository).saveAndFlush(captor.capture());
        RecipeItem savedItem = captor.getValue().getItems().get(0);
        IngredientSnapshot snapshot = savedItem.getNutritionalSnapshot();
        assertThat(snapshot.foodName()).isEqualTo("Pollo cocido");
        assertThat(snapshot.unitLabel()).isEqualTo("pieza");
        assertThat(snapshot.basis()).isEqualTo(NutritionalBasis.PER_100_G);
        assertThat(snapshot.kcal()).isEqualByComparingTo("333");
        assertThat(snapshot.proteinG()).isEqualByComparingTo("12.34");
        assertThat(snapshot.carbsG()).isEqualByComparingTo("5.67");
        assertThat(snapshot.fatG()).isEqualByComparingTo("8.90");
        assertThat(snapshot.kcal().scale()).isZero();
        assertThat(snapshot.proteinG().scale()).isEqualTo(2);
        assertThat(savedItem.getQuantity()).isEqualByComparingTo("1");
        assertThat(savedItem.getGramsEquivalent()).isEqualByComparingTo("60.000");
        assertThat(savedItem.getRecipe()).isSameAs(captor.getValue());
    }

    @Test
    void emptyItemsAreRejected() {
        CreateRecipeRequest request = new CreateRecipeRequest("Pollo", null, 1, null, List.of());

        assertThatThrownBy(() -> service.createRecipe(USER_ID, request))
                .isInstanceOf(ApiException.class)
                .satisfies(error -> {
                    ApiException ex = (ApiException) error;
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getCode()).isEqualTo("invalid_request");
                });
    }

    @Test
    void updateReplacesCompositionAndRecomputesMacros() {
        Recipe existing = existingRecipe();
        when(recipeRepository.findByIdAndUserId(RECIPE_ID, USER_ID)).thenReturn(Optional.of(existing));
        stubIngredient(OTHER_FOOD_ID, OTHER_UNIT_ID, food(OTHER_FOOD_ID, "Arroz cocido"), "g",
                portion("100.000", "500", "25.00", "70.00", "1.00"));
        stubSave();

        UpdateRecipeRequest request = new UpdateRecipeRequest(
                "Nuevo plato", "nueva desc", 2, null,
                List.of(new CreateRecipeItemRequest(OTHER_FOOD_ID, OTHER_UNIT_ID, new BigDecimal("100"))));

        RecipeDetailResponse response = service.updateRecipe(USER_ID, RECIPE_ID, request);

        assertThat(response.title()).isEqualTo("Nuevo plato");
        assertThat(response.description()).isEqualTo("nueva desc");
        assertThat(response.portions()).isEqualTo(2);
        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).foodName()).isEqualTo("Arroz cocido");
        assertThat(response.totals().kcal()).isEqualByComparingTo("500");
        assertThat(response.perPortion().kcal()).isEqualByComparingTo("250");
        assertThat(response.totalWeightG()).isEqualByComparingTo("100.00");
    }

    @Test
    void archiveSetsArchivedStatus() {
        Recipe existing = existingRecipe();
        when(recipeRepository.findByIdAndUserId(RECIPE_ID, USER_ID)).thenReturn(Optional.of(existing));
        stubSave();

        service.archiveRecipe(USER_ID, RECIPE_ID);

        assertThat(existing.getStatus()).isEqualTo(RecipeStatus.ARCHIVED);
        verify(recipeRepository).saveAndFlush(existing);
    }

    // ---------- fixtures ----------

    private void stubIngredient(Long foodId, Long unitId, FoodItem food, String label,
            FoodPortion portion) {
        when(foodItemService.requireVisibleFood(foodId, USER_ID)).thenReturn(food);
        when(foodUnitService.requireUsableUnit(foodId, unitId)).thenReturn(unit(label));
        when(foodUnitService.calculatePortion(eq(foodId), eq(unitId), any(BigDecimal.class)))
                .thenReturn(portion);
    }

    private void stubSave() {
        when(recipeRepository.saveAndFlush(any(Recipe.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private FoodItem food(Long id, String name) {
        FoodItem food = new FoodItem(null, name, "Cocido",
                new BigDecimal("200.00"), new BigDecimal("30.00"), new BigDecimal("20.00"),
                new BigDecimal("10.00"), null, FoodScope.SYSTEM, NutritionalBasis.PER_100_G, null, null);
        ReflectionTestUtils.setField(food, "id", id);
        return food;
    }

    private FoodUnit unit(String label) {
        FoodUnit unit = new FoodUnit(food(FOOD_ID, "Pollo cocido"), label,
                new BigDecimal("1.000"), true);
        ReflectionTestUtils.setField(unit, "id", UNIT_ID);
        return unit;
    }

    private FoodPortion portion(String base, String kcal, String protein, String carbs, String fat) {
        return new FoodPortion(new BigDecimal(base), new BigDecimal(kcal), new BigDecimal(protein),
                new BigDecimal(carbs), new BigDecimal(fat));
    }

    private Recipe existingRecipe() {
        Recipe recipe = new Recipe(USER_ID, "Old", "old desc", 1,
                new BigDecimal("100.00"), new BigDecimal("100.00"), RecipeStatus.ACTIVE);
        recipe.addItem(new RecipeItem(null, null, FOOD_ID, UNIT_ID, BigDecimal.ONE,
                BigDecimal.ONE, new IngredientSnapshot("Old food", "g", NutritionalBasis.PER_100_G,
                        BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE)));
        ReflectionTestUtils.setField(recipe, "id", RECIPE_ID);
        return recipe;
    }
}
