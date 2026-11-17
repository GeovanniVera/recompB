package com.geovanni.miscalorias.catalog.service;

import java.util.List;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.geovanni.miscalorias.catalog.domain.FoodItem;
import com.geovanni.miscalorias.catalog.domain.NutritionalBasis;
import com.geovanni.miscalorias.catalog.domain.QuickPlate;
import com.geovanni.miscalorias.catalog.repository.QuickPlateRepository;
import com.geovanni.miscalorias.catalog.web.dto.CreateFoodItemRequest;
import com.geovanni.miscalorias.catalog.web.dto.CreateQuickPlateRequest;
import com.geovanni.miscalorias.catalog.web.dto.FoodItemResponse;
import com.geovanni.miscalorias.catalog.web.dto.QuickPlateResponse;
import com.geovanni.miscalorias.shared.web.ResourceNotFoundException;

@Service
public class CatalogService {

    private final QuickPlateRepository plateRepository;
    private final FoodItemService foodItemService;

    public CatalogService(QuickPlateRepository plateRepository, FoodItemService foodItemService) {
        this.plateRepository = plateRepository;
        this.foodItemService = foodItemService;
    }

    @Transactional(readOnly = true)
    public List<FoodItemResponse> searchFoods(Long userId, String query) {
        return foodItemService.listVisible(userId, query);
    }

    /** Legacy entry point: callers that omit the basis keep the PER_100_G default. */
    @Transactional
    public FoodItemResponse createFood(Long userId, CreateFoodItemRequest request) {
        NutritionalBasis basis = request.basis() == null ? NutritionalBasis.PER_100_G : request.basis();
        return foodItemService.createCustomFood(userId, new CreateFoodItemRequest(
                request.name(), request.stateTag(), request.kcalPer100g(), request.proteinPer100g(),
                request.carbsPer100g(), request.fatPer100g(), request.quickGrams(),
                basis, request.brand(), request.units()));
    }

    @Transactional(readOnly = true)
    public List<QuickPlateResponse> listQuickPlates(Long userId) {
        return plateRepository.findVisibleTo(userId).stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public QuickPlateResponse createQuickPlate(Long userId, CreateQuickPlateRequest request) {
        QuickPlate saved = plateRepository.saveAndFlush(new QuickPlate(
                userId,
                request.title().trim(),
                request.subtitle() == null ? null : request.subtitle().trim(),
                request.kcal(),
                request.protein(),
                request.carbs(),
                request.fat()));
        return toResponse(saved);
    }

    /** Loads a food the caller is allowed to log (global or their own). */
    @Transactional(readOnly = true)
    public FoodItem requireVisibleFood(Long foodItemId, Long userId) {
        return foodItemService.requireVisibleFood(foodItemId, userId);
    }

    /** Loads a quick plate the caller is allowed to use. */
    @Transactional(readOnly = true)
    public QuickPlate requireVisiblePlate(Long quickPlateId, Long userId) {
        QuickPlate plate = plateRepository.findById(quickPlateId)
                .orElseThrow(() -> new ResourceNotFoundException("No encontramos ese plato rápido".formatted(quickPlateId)));
        if (!plate.isVisibleTo(userId)) {
            throw new ResourceNotFoundException("No encontramos ese plato rápido".formatted(quickPlateId));
        }
        return plate;
    }

    private QuickPlateResponse toResponse(QuickPlate plate) {
        return new QuickPlateResponse(
                plate.getId(),
                plate.getUserId(),
                plate.getTitle(),
                plate.getSubtitle(),
                plate.getKcal(),
                plate.getProtein(),
                plate.getCarbs(),
                plate.getFat(),
                plate.getCreatedAt());
    }
}
