package com.geovanni.miscalorias.catalog.web;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.geovanni.miscalorias.auth.security.JwtService.AuthenticatedUser;
import com.geovanni.miscalorias.catalog.domain.NutritionalBasis;
import com.geovanni.miscalorias.catalog.service.FoodItemService;
import com.geovanni.miscalorias.catalog.service.FoodUnitService;
import com.geovanni.miscalorias.catalog.web.dto.CreateFoodItemRequest;
import com.geovanni.miscalorias.catalog.web.dto.CreateFoodUnitRequest;
import com.geovanni.miscalorias.catalog.web.dto.FoodItemResponse;
import com.geovanni.miscalorias.catalog.web.dto.FoodUnitResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/foods")
@Tag(name = "Food catalog", description = "Global 3B foods plus the user's own items")
public class FoodController {

    private final FoodItemService foodItemService;
    private final FoodUnitService unitService;

    public FoodController(FoodItemService foodItemService, FoodUnitService unitService) {
        this.foodItemService = foodItemService;
        this.unitService = unitService;
    }

    @GetMapping
    @Operation(summary = "List visible foods, optionally filtered by name or state tag")
    public List<FoodItemResponse> list(@AuthenticationPrincipal AuthenticatedUser principal,
            @RequestParam(name = "q", required = false) String query) {
        return foodItemService.listVisible(principal.id(), query);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a custom 3B food item for the current user")
    public FoodItemResponse create(@AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody CreateFoodItemRequest request) {
        // Legacy Angular clients omit "basis"; keep them working as PER_100_G.
        return foodItemService.createCustomFood(principal.id(), withDefaultBasis(request));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a custom food owned by the current user")
    public FoodItemResponse update(@AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable Long id, @Valid @RequestBody CreateFoodItemRequest request) {
        return foodItemService.updateCustomFood(principal.id(), id, withDefaultBasis(request));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Soft-delete a custom food owned by the current user")
    public void delete(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable Long id) {
        foodItemService.deleteCustomFood(principal.id(), id);
    }

    @GetMapping("/{id}/units")
    @Operation(summary = "List the units defined for a food")
    public List<FoodUnitResponse> listUnits(@AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable Long id) {
        return unitService.listUnits(id);
    }

    @PostMapping("/{id}/units")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add or update a unit on a custom food")
    public FoodUnitResponse addUnit(@AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable Long id, @Valid @RequestBody CreateFoodUnitRequest request) {
        return unitService.addOrUpdateUnit(principal.id(), id, request);
    }

    private CreateFoodItemRequest withDefaultBasis(CreateFoodItemRequest request) {
        if (request.basis() != null) {
            return request;
        }
        return new CreateFoodItemRequest(
                request.name(), request.stateTag(), request.kcalPer100g(), request.proteinPer100g(),
                request.carbsPer100g(), request.fatPer100g(), request.quickGrams(),
                NutritionalBasis.PER_100_G, request.brand(), request.units());
    }
}
