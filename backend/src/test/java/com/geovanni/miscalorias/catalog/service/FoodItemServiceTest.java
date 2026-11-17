package com.geovanni.miscalorias.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.geovanni.miscalorias.catalog.domain.FoodItem;
import com.geovanni.miscalorias.catalog.domain.FoodScope;
import com.geovanni.miscalorias.catalog.domain.NutritionalBasis;
import com.geovanni.miscalorias.catalog.repository.FoodItemRepository;
import com.geovanni.miscalorias.catalog.web.dto.CreateFoodItemRequest;
import com.geovanni.miscalorias.catalog.web.dto.CreateFoodUnitRequest;
import com.geovanni.miscalorias.catalog.web.dto.FoodItemResponse;
import com.geovanni.miscalorias.catalog.web.dto.FoodUnitResponse;
import com.geovanni.miscalorias.shared.web.ApiException;
import com.geovanni.miscalorias.shared.web.ResourceNotFoundException;

@ExtendWith(MockitoExtension.class)
class FoodItemServiceTest {

    private static final Long USER_ID = 5L;
    private static final Long OTHER_USER_ID = 6L;
    private static final Long FOOD_ID = 10L;
    private static final Long UNIT_ID = 100L;

    @Mock
    private FoodItemRepository foodRepository;
    @Mock
    private FoodUnitService unitService;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private FoodItemService service;

    @BeforeEach
    void setUp() {
        service = new FoodItemService(foodRepository, unitService, objectMapper);
    }

    @Test
    void createsCustomFoodWithBaseUnitAndExtras() {
        List<CreateFoodUnitRequest> units = List.of(
                new CreateFoodUnitRequest("pieza", new BigDecimal("60.000"), false));
        CreateFoodItemRequest request = request(NutritionalBasis.PER_100_G, units, List.of(100, 150));
        when(foodRepository.saveAndFlush(any(FoodItem.class))).thenAnswer(invocation -> {
            FoodItem saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", FOOD_ID);
            return saved;
        });
        when(unitService.listUnits(FOOD_ID)).thenReturn(List.of(
                new FoodUnitResponse(UNIT_ID, FOOD_ID, "g", BigDecimal.ONE, true)));

        FoodItemResponse response = service.createCustomFood(USER_ID, request);

        ArgumentCaptor<FoodItem> captor = ArgumentCaptor.forClass(FoodItem.class);
        verify(foodRepository).saveAndFlush(captor.capture());
        FoodItem saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getScope()).isEqualTo(FoodScope.CUSTOM);
        assertThat(saved.getBasis()).isEqualTo(NutritionalBasis.PER_100_G);
        assertThat(saved.getName()).isEqualTo("Mi plato");
        assertThat(saved.getBrand()).isEqualTo("Marca");
        assertThat(saved.getQuickGramsJson()).isEqualTo("[100,150]");
        assertThat(saved.getDeletedAt()).isNull();
        verify(unitService).createBaseUnits(saved, units);

        assertThat(response.scope()).isEqualTo(FoodScope.CUSTOM);
        assertThat(response.basis()).isEqualTo(NutritionalBasis.PER_100_G);
        assertThat(response.brand()).isEqualTo("Marca");
        assertThat(response.quickGrams()).containsExactly(100, 150);
        assertThat(response.units()).hasSize(1);
    }

    @Test
    void createRequiresExplicitBasis() {
        CreateFoodItemRequest request = request(null, null, null);

        assertThatThrownBy(() -> service.createCustomFood(USER_ID, request))
                .isInstanceOf(ApiException.class)
                .satisfies(error -> {
                    ApiException ex = (ApiException) error;
                    assertThat(ex.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(ex.getCode()).isEqualTo("invalid_request");
                    assertThat(ex.getMessage()).contains("base nutricional");
                });
        verifyNoInteractions(foodRepository, unitService);
    }

    @Test
    void rejectsUpdateOfSystemFood() {
        FoodItem system = food(null, FoodScope.SYSTEM, NutritionalBasis.PER_100_G);
        when(foodRepository.findById(FOOD_ID)).thenReturn(Optional.of(system));
        CreateFoodItemRequest request = request(NutritionalBasis.PER_100_G, null, null);

        assertThatThrownBy(() -> service.updateCustomFood(USER_ID, FOOD_ID, request))
                .isInstanceOf(ApiException.class)
                .satisfies(error -> assertThat(((ApiException) error).getStatus())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
        verify(foodRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsUpdateOfAnotherUsersCustomFood() {
        FoodItem other = food(OTHER_USER_ID, FoodScope.CUSTOM, NutritionalBasis.PER_100_G);
        when(foodRepository.findById(FOOD_ID)).thenReturn(Optional.of(other));
        CreateFoodItemRequest request = request(NutritionalBasis.PER_100_G, null, null);

        assertThatThrownBy(() -> service.updateCustomFood(USER_ID, FOOD_ID, request))
                .isInstanceOf(ApiException.class)
                .satisfies(error -> assertThat(((ApiException) error).getStatus())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
        verify(foodRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsDeleteOfSystemFood() {
        FoodItem system = food(null, FoodScope.SYSTEM, NutritionalBasis.PER_100_G);
        when(foodRepository.findById(FOOD_ID)).thenReturn(Optional.of(system));

        assertThatThrownBy(() -> service.deleteCustomFood(USER_ID, FOOD_ID))
                .isInstanceOf(ApiException.class)
                .satisfies(error -> assertThat(((ApiException) error).getStatus())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
        assertThat(system.getDeletedAt()).isNull();
        verify(foodRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsDeleteOfAnotherUsersCustomFood() {
        FoodItem other = food(OTHER_USER_ID, FoodScope.CUSTOM, NutritionalBasis.PER_100_G);
        when(foodRepository.findById(FOOD_ID)).thenReturn(Optional.of(other));

        assertThatThrownBy(() -> service.deleteCustomFood(USER_ID, FOOD_ID))
                .isInstanceOf(ApiException.class)
                .satisfies(error -> assertThat(((ApiException) error).getStatus())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
        assertThat(other.getDeletedAt()).isNull();
        verify(foodRepository, never()).saveAndFlush(any());
    }

    @Test
    void softDeleteKeepsEntityButHidesItFromActiveCatalog() {
        FoodItem own = food(USER_ID, FoodScope.CUSTOM, NutritionalBasis.PER_100_G);
        when(foodRepository.findById(FOOD_ID)).thenReturn(Optional.of(own));
        when(foodRepository.saveAndFlush(any(FoodItem.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.deleteCustomFood(USER_ID, FOOD_ID);

        assertThat(own.getDeletedAt()).isNotNull();
        assertThat(own.isVisibleTo(USER_ID)).isFalse();
        assertThatThrownBy(() -> service.requireVisibleFood(FOOD_ID, USER_ID))
                .isInstanceOf(ResourceNotFoundException.class);

        // The repository query (findVisibleTo) excludes soft-deleted rows; the
        // service simply maps what the query returns.
        FoodItem active = food(null, FoodScope.SYSTEM, NutritionalBasis.PER_100_G);
        ReflectionTestUtils.setField(active, "id", 11L);
        when(foodRepository.findVisibleTo(USER_ID)).thenReturn(List.of(active));
        when(unitService.listUnits(anyLong())).thenReturn(List.of());

        List<FoodItemResponse> visible = service.listVisible(USER_ID, null);

        assertThat(visible).extracting(FoodItemResponse::id).containsExactly(11L);
        assertThat(visible).extracting(FoodItemResponse::name).containsExactly("Sistema");
    }

    private CreateFoodItemRequest request(NutritionalBasis basis,
            List<CreateFoodUnitRequest> units, List<Integer> quickGrams) {
        return new CreateFoodItemRequest(
                "  Mi plato  ", CreateFoodItemRequest.StateTag.COCIDO,
                new BigDecimal("180.00"), new BigDecimal("15.00"),
                new BigDecimal("20.00"), new BigDecimal("5.00"),
                quickGrams, basis, "  Marca  ", units);
    }

    private FoodItem food(Long userId, FoodScope scope, NutritionalBasis basis) {
        FoodItem food = new FoodItem(userId, userId == null ? "Sistema" : "Mi plato", "Cocido",
                new BigDecimal("200.00"), new BigDecimal("20.00"),
                new BigDecimal("30.00"), new BigDecimal("10.00"),
                null, scope, basis, null, null);
        ReflectionTestUtils.setField(food, "id", FOOD_ID);
        return food;
    }
}
