package com.geovanni.miscalorias.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
import com.geovanni.miscalorias.catalog.domain.NutritionalBasis;
import com.geovanni.miscalorias.catalog.repository.FoodItemRepository;
import com.geovanni.miscalorias.catalog.repository.FoodUnitRepository;
import com.geovanni.miscalorias.catalog.web.dto.CreateFoodUnitRequest;
import com.geovanni.miscalorias.catalog.web.dto.FoodUnitResponse;
import com.geovanni.miscalorias.shared.web.ApiException;

@ExtendWith(MockitoExtension.class)
class FoodUnitServiceTest {

    private static final Long USER_ID = 5L;
    private static final Long FOOD_ID = 10L;
    private static final Long UNIT_ID = 100L;

    @Mock
    private FoodUnitRepository unitRepository;
    @Mock
    private FoodItemRepository foodRepository;

    private FoodUnitService service;

    @BeforeEach
    void setUp() {
        service = new FoodUnitService(unitRepository, foodRepository);
    }

    @Test
    void gramUnitUsesExactOneGramFactor() {
        FoodItem food = food(NutritionalBasis.PER_100_G);
        FoodUnit unit = unit(food, "g", new BigDecimal("1.000"), true);
        when(unitRepository.findByIdAndFoodItemId(UNIT_ID, FOOD_ID)).thenReturn(Optional.of(unit));

        assertThat(service.toBaseAmount(FOOD_ID, UNIT_ID, new BigDecimal("250")))
                .isEqualByComparingTo("250");
    }

    @Test
    void gramUnitIgnoresConflictingStoredEquivalence() {
        FoodItem food = food(NutritionalBasis.PER_100_G);
        FoodUnit unit = unit(food, "g", new BigDecimal("900.000"), true);
        when(unitRepository.findByIdAndFoodItemId(UNIT_ID, FOOD_ID)).thenReturn(Optional.of(unit));

        // Even a corrupted stored value must not change the exact 'g' factor.
        assertThat(service.toBaseAmount(FOOD_ID, UNIT_ID, new BigDecimal("250")))
                .isEqualByComparingTo("250");
    }

    @Test
    void kilogramUnitUsesExactThousandGramFactor() {
        FoodItem food = food(NutritionalBasis.PER_100_G);
        FoodUnit unit = unit(food, "kg", new BigDecimal("1000.000"), false);
        when(unitRepository.findByIdAndFoodItemId(UNIT_ID, FOOD_ID)).thenReturn(Optional.of(unit));

        assertThat(service.toBaseAmount(FOOD_ID, UNIT_ID, new BigDecimal("2")))
                .isEqualByComparingTo("2000");
    }

    @Test
    void customUnitUsesStoredEquivalence() {
        FoodItem food = food(NutritionalBasis.PER_100_G);
        FoodUnit unit = unit(food, "pieza", new BigDecimal("60.000"), false);
        when(unitRepository.findByIdAndFoodItemId(UNIT_ID, FOOD_ID)).thenReturn(Optional.of(unit));

        assertThat(service.toBaseAmount(FOOD_ID, UNIT_ID, new BigDecimal("2")))
                .isEqualByComparingTo("120");
    }

    @Test
    void nullEquivalenceIsRejected() {
        FoodItem food = food(NutritionalBasis.PER_100_G);
        FoodUnit unit = unit(food, "pieza", null, false);
        when(foodRepository.findById(FOOD_ID)).thenReturn(Optional.of(food));
        when(unitRepository.findByIdAndFoodItemId(UNIT_ID, FOOD_ID)).thenReturn(Optional.of(unit));

        assertThatThrownBy(() -> service.calculatePortion(FOOD_ID, UNIT_ID, BigDecimal.ONE))
                .isInstanceOf(ApiException.class)
                .satisfies(error -> {
                    ApiException ex = (ApiException) error;
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getCode()).isEqualTo("invalid_unit");
                    assertThat(ex.getMessage()).contains("equivalencia");
                });
    }

    @Test
    void unitFromAnotherFoodIsRejected() {
        when(unitRepository.findByIdAndFoodItemId(UNIT_ID, FOOD_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.toBaseAmount(FOOD_ID, UNIT_ID, BigDecimal.ONE))
                .isInstanceOf(ApiException.class)
                .satisfies(error -> {
                    ApiException ex = (ApiException) error;
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getCode()).isEqualTo("invalid_unit");
                });
    }

    @Test
    void nonPositiveQuantityIsRejected() {
        assertThatThrownBy(() -> service.toBaseAmount(FOOD_ID, UNIT_ID, BigDecimal.ZERO))
                .isInstanceOf(ApiException.class)
                .satisfies(error -> assertThat(((ApiException) error).getStatus())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
        verify(unitRepository, never()).findByIdAndFoodItemId(any(), any());
    }

    @Test
    void calculatesProportionalMacrosForPer100g() {
        FoodItem food = food(NutritionalBasis.PER_100_G);
        FoodUnit unit = unit(food, "g", new BigDecimal("1.000"), true);
        when(foodRepository.findById(FOOD_ID)).thenReturn(Optional.of(food));
        when(unitRepository.findByIdAndFoodItemId(UNIT_ID, FOOD_ID)).thenReturn(Optional.of(unit));

        FoodPortion portion = service.calculatePortion(FOOD_ID, UNIT_ID, new BigDecimal("150"));

        assertThat(portion.baseAmount()).isEqualByComparingTo("150");
        assertThat(portion.kcal()).isEqualByComparingTo("300");
        assertThat(portion.kcal().scale()).isZero();
        assertThat(portion.proteinG()).isEqualByComparingTo("30.00");
        assertThat(portion.carbsG()).isEqualByComparingTo("45.00");
        assertThat(portion.fatG()).isEqualByComparingTo("15.00");
        assertThat(portion.proteinG().scale()).isEqualTo(2);
    }

    @Test
    void calculatesProportionalMacrosForPer100ml() {
        FoodItem food = food(NutritionalBasis.PER_100_ML);
        FoodUnit unit = unit(food, "ml", new BigDecimal("1.000"), true);
        when(foodRepository.findById(FOOD_ID)).thenReturn(Optional.of(food));
        when(unitRepository.findByIdAndFoodItemId(UNIT_ID, FOOD_ID)).thenReturn(Optional.of(unit));

        FoodPortion portion = service.calculatePortion(FOOD_ID, UNIT_ID, new BigDecimal("250"));

        assertThat(portion.baseAmount()).isEqualByComparingTo("250");
        assertThat(portion.kcal()).isEqualByComparingTo("500");
        assertThat(portion.proteinG()).isEqualByComparingTo("50.00");
        assertThat(portion.carbsG()).isEqualByComparingTo("75.00");
        assertThat(portion.fatG()).isEqualByComparingTo("25.00");
    }

    @Test
    void addsUnitToOwnedCustomFood() {
        FoodItem food = customFood(USER_ID, NutritionalBasis.PER_100_G);
        CreateFoodUnitRequest request = new CreateFoodUnitRequest(
                "pieza", new BigDecimal("60.000"), false);
        when(foodRepository.findById(FOOD_ID)).thenReturn(Optional.of(food));
        when(unitRepository.findByFoodItemIdAndLabel(FOOD_ID, "pieza")).thenReturn(Optional.empty());
        when(unitRepository.saveAndFlush(any(FoodUnit.class))).thenAnswer(invocation -> {
            FoodUnit saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", UNIT_ID);
            return saved;
        });

        FoodUnitResponse response = service.addOrUpdateUnit(USER_ID, FOOD_ID, request);

        assertThat(response.id()).isEqualTo(UNIT_ID);
        assertThat(response.foodItemId()).isEqualTo(FOOD_ID);
        assertThat(response.label()).isEqualTo("pieza");
        assertThat(response.gramsEquivalent()).isEqualByComparingTo("60.000");
        assertThat(response.isDefault()).isFalse();
    }

    @Test
    void rejectsUnitChangesOnSystemFood() {
        FoodItem food = food(NutritionalBasis.PER_100_G);
        when(foodRepository.findById(FOOD_ID)).thenReturn(Optional.of(food));
        CreateFoodUnitRequest request = new CreateFoodUnitRequest(
                "pieza", new BigDecimal("60.000"), false);

        assertThatThrownBy(() -> service.addOrUpdateUnit(USER_ID, FOOD_ID, request))
                .isInstanceOf(ApiException.class)
                .satisfies(error -> {
                    ApiException ex = (ApiException) error;
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getCode()).isEqualTo("invalid_food");
                });
        verify(unitRepository, never()).saveAndFlush(any());
    }

    @Test
    void createBaseUnitsAddsExactGramUnitAndTrimsExtras() {
        FoodItem food = customFood(USER_ID, NutritionalBasis.PER_100_G);
        List<CreateFoodUnitRequest> extras = List.of(
                new CreateFoodUnitRequest(" pieza ", new BigDecimal("60.000"), false));

        service.createBaseUnits(food, extras);

        ArgumentCaptor<FoodUnit> captor = ArgumentCaptor.forClass(FoodUnit.class);
        verify(unitRepository, times(2)).saveAndFlush(captor.capture());
        List<FoodUnit> saved = captor.getAllValues();
        assertThat(saved).extracting(FoodUnit::getLabel).containsExactly("g", "pieza");
        assertThat(saved.get(0).isDefault()).isTrue();
        assertThat(saved.get(0).getGramsEquivalent()).isEqualByComparingTo("1");
        assertThat(saved.get(1).isDefault()).isFalse();
        assertThat(saved.get(1).getGramsEquivalent()).isEqualByComparingTo("60");
    }

    @Test
    void createBaseUnitsKeepsExactlyOneDefaultWhenAnExtraRequestsIt() {
        FoodItem food = customFood(USER_ID, NutritionalBasis.PER_100_G);
        List<CreateFoodUnitRequest> extras = List.of(
                new CreateFoodUnitRequest("pieza", new BigDecimal("60.000"), true),
                new CreateFoodUnitRequest("taza", new BigDecimal("240.000"), true));

        service.createBaseUnits(food, extras);

        ArgumentCaptor<FoodUnit> captor = ArgumentCaptor.forClass(FoodUnit.class);
        verify(unitRepository, times(3)).saveAndFlush(captor.capture());
        List<FoodUnit> saved = captor.getAllValues();
        assertThat(saved).extracting(FoodUnit::isDefault).containsExactly(false, true, false);
        assertThat(saved).extracting(FoodUnit::getLabel).containsExactly("g", "pieza", "taza");
    }

    @Test
    void createBaseUnitsUsesMlForLiquidFood() {
        FoodItem food = customFood(USER_ID, NutritionalBasis.PER_100_ML);

        service.createBaseUnits(food, null);

        ArgumentCaptor<FoodUnit> captor = ArgumentCaptor.forClass(FoodUnit.class);
        verify(unitRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getLabel()).isEqualTo("ml");
        assertThat(captor.getValue().isDefault()).isTrue();
    }

    private FoodItem food(NutritionalBasis basis) {
        FoodItem food = new FoodItem(null, "Arroz", "Cocido",
                new BigDecimal("200.00"), new BigDecimal("20.00"),
                new BigDecimal("30.00"), new BigDecimal("10.00"),
                null, FoodScope.SYSTEM, basis, null, null);
        ReflectionTestUtils.setField(food, "id", FOOD_ID);
        return food;
    }

    private FoodItem customFood(Long userId, NutritionalBasis basis) {
        FoodItem food = new FoodItem(userId, "Mi plato", "Cocido",
                new BigDecimal("200.00"), new BigDecimal("20.00"),
                new BigDecimal("30.00"), new BigDecimal("10.00"),
                null, FoodScope.CUSTOM, basis, null, null);
        ReflectionTestUtils.setField(food, "id", FOOD_ID);
        return food;
    }

    private FoodUnit unit(FoodItem food, String label, BigDecimal grams, boolean isDefault) {
        FoodUnit unit = new FoodUnit(food, label, grams, isDefault);
        ReflectionTestUtils.setField(unit, "id", UNIT_ID);
        return unit;
    }
}
