package com.geovanni.miscalorias.catalog.service;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.geovanni.miscalorias.catalog.domain.FoodItem;
import com.geovanni.miscalorias.catalog.domain.FoodScope;
import com.geovanni.miscalorias.catalog.domain.NutritionalBasis;
import com.geovanni.miscalorias.catalog.repository.FoodItemRepository;
import com.geovanni.miscalorias.catalog.web.dto.CreateFoodItemRequest;
import com.geovanni.miscalorias.catalog.web.dto.FoodItemResponse;
import com.geovanni.miscalorias.shared.web.ApiException;
import com.geovanni.miscalorias.shared.web.ResourceNotFoundException;

/**
 * CRUD and visibility for catalog food items. Only CUSTOM items owned by the
 * caller can be edited or soft-deleted; SYSTEM items remain read-only.
 */
@Service
public class FoodItemService {

    private static final Logger log = LoggerFactory.getLogger(FoodItemService.class);
    private static final TypeReference<List<Integer>> GRAMS_TYPE = new TypeReference<>() {
    };

    private final FoodItemRepository foodRepository;
    private final FoodUnitService unitService;
    private final ObjectMapper objectMapper;

    public FoodItemService(FoodItemRepository foodRepository, FoodUnitService unitService,
            ObjectMapper objectMapper) {
        this.foodRepository = foodRepository;
        this.unitService = unitService;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<FoodItemResponse> listVisible(Long userId, String query) {
        String needle = StringUtils.hasText(query) ? query.trim().toLowerCase(Locale.ROOT) : null;
        return foodRepository.findVisibleTo(userId).stream()
                .filter(item -> matches(item, needle))
                .map(this::toResponse)
                .toList();
    }

    /** Creates a CUSTOM food. The nutritional basis must be explicit. */
    @Transactional
    public FoodItemResponse createCustomFood(Long userId, CreateFoodItemRequest request) {
        NutritionalBasis basis = request.basis();
        if (basis == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_request",
                    "La base nutricional es obligatoria");
        }
        FoodItem food = new FoodItem(
                userId,
                request.name().trim(),
                request.stateTag().label(),
                request.kcalPer100g(),
                request.proteinPer100g(),
                request.carbsPer100g(),
                request.fatPer100g(),
                writeQuickGrams(request.quickGrams()),
                FoodScope.CUSTOM,
                basis,
                request.brand() == null ? null : request.brand().trim(),
                null);
        FoodItem saved = foodRepository.saveAndFlush(food);
        unitService.createBaseUnits(saved, request.units());
        return toResponse(saved);
    }

    @Transactional
    public FoodItemResponse updateCustomFood(Long userId, Long foodItemId, CreateFoodItemRequest request) {
        FoodItem food = requireCustomOwned(userId, foodItemId);
        food.setName(request.name().trim());
        food.setStateTag(request.stateTag().label());
        food.setKcalPer100g(request.kcalPer100g());
        food.setProteinPer100g(request.proteinPer100g());
        food.setCarbsPer100g(request.carbsPer100g());
        food.setFatPer100g(request.fatPer100g());
        food.setBasis(request.basis() == null ? NutritionalBasis.PER_100_G : request.basis());
        food.setBrand(request.brand() == null ? null : request.brand().trim());
        food.setQuickGramsJson(writeQuickGrams(request.quickGrams()));
        return toResponse(foodRepository.saveAndFlush(food));
    }

    /** Soft delete: the row stays for historical logs but leaves the active catalog. */
    @Transactional
    public void deleteCustomFood(Long userId, Long foodItemId) {
        FoodItem food = requireCustomOwned(userId, foodItemId);
        food.setDeletedAt(Instant.now());
        foodRepository.saveAndFlush(food);
    }

    /** Loads a food the caller is allowed to log (global or their own, never deleted). */
    @Transactional(readOnly = true)
    public FoodItem requireVisibleFood(Long foodItemId, Long userId) {
        FoodItem item = foodRepository.findById(foodItemId)
                .orElseThrow(() -> new ResourceNotFoundException("No encontramos ese alimento"));
        if (!item.isVisibleTo(userId)) {
            // Same response as "not found": never reveal other users' or deleted items.
            throw new ResourceNotFoundException("No encontramos ese alimento");
        }
        return item;
    }

    private FoodItem requireCustomOwned(Long userId, Long foodItemId) {
        FoodItem food = foodRepository.findById(foodItemId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "food_not_found",
                        "No encontramos ese alimento"));
        if (food.getScope() != FoodScope.CUSTOM
                || !userId.equals(food.getUserId())
                || food.getDeletedAt() != null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_food",
                    "Solo puedes editar tus propios alimentos personalizados");
        }
        return food;
    }

    private boolean matches(FoodItem item, String needle) {
        if (needle == null) {
            return true;
        }
        return item.getName().toLowerCase(Locale.ROOT).contains(needle)
                || item.getStateTag().toLowerCase(Locale.ROOT).contains(needle);
    }

    private FoodItemResponse toResponse(FoodItem item) {
        return new FoodItemResponse(
                item.getId(),
                item.getUserId(),
                item.getName(),
                item.getStateTag(),
                item.getKcalPer100g(),
                item.getProteinPer100g(),
                item.getCarbsPer100g(),
                item.getFatPer100g(),
                readQuickGrams(item.getQuickGramsJson()),
                item.getCreatedAt(),
                item.getScope(),
                item.getBasis(),
                item.getBrand(),
                unitService.listUnits(item.getId()));
    }

    private List<Integer> readQuickGrams(String json) {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        try {
            List<Integer> parsed = objectMapper.readValue(json, GRAMS_TYPE);
            return parsed.stream()
                    .filter(value -> value != null && value > 0)
                    .sorted(Comparator.naturalOrder())
                    .toList();
        } catch (Exception ex) {
            log.warn("Ignoring unreadable quick_grams_json value: {}", json);
            return List.of();
        }
    }

    private String writeQuickGrams(List<Integer> grams) {
        if (grams == null || grams.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(grams);
        } catch (Exception ex) {
            log.warn("Could not serialize quick grams, storing null", ex);
            return null;
        }
    }
}
