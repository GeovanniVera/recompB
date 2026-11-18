package com.geovanni.miscalorias.catalog.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

/**
 * Unit management and portion calculation. Only units with a defined equivalence
 * (or an exact standard label) can be converted: ambiguous legacy quick amounts
 * are never interpreted (RN-010/RN-014).
 */
@Service
public class FoodUnitService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal ONE_THOUSAND = new BigDecimal("1000");

    private final FoodUnitRepository unitRepository;
    private final FoodItemRepository foodRepository;

    public FoodUnitService(FoodUnitRepository unitRepository, FoodItemRepository foodRepository) {
        this.unitRepository = unitRepository;
        this.foodRepository = foodRepository;
    }

    /**
     * Converts a quantity in the given unit to the food's base unit (grams for
     * PER_100_G, millilitres for PER_100_ML), with milligram precision.
     */
    @Transactional(readOnly = true)
    public BigDecimal toBaseAmount(Long foodItemId, Long unitId, BigDecimal quantity) {
        if (quantity == null || quantity.signum() <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_unit",
                    "La cantidad debe ser mayor a cero");
        }
        FoodUnit unit = unitRepository.findByIdAndFoodItemId(unitId, foodItemId)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "invalid_unit",
                        "La unidad no pertenece a este alimento"));

        BigDecimal stored = unit.getGramsEquivalent();
        if (stored == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_unit",
                    "La unidad no tiene una equivalencia definida y no puede usarse para el cálculo");
        }

        NutritionalBasis basis = unit.getFoodItem().getBasis();
        BigDecimal factor = exactFactor(unit.getLabel(), basis);
        if (factor == null) {
            factor = stored;
        }
        return quantity.multiply(factor).setScale(3, RoundingMode.HALF_UP);
    }

    /** Scales all per-100 values to the concrete portion described by the unit. */
    @Transactional(readOnly = true)
    public FoodPortion calculatePortion(Long foodItemId, Long unitId, BigDecimal quantity) {
        FoodItem food = foodRepository.findById(foodItemId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "food_not_found",
                        "No encontramos ese alimento"));
        BigDecimal baseAmount = toBaseAmount(foodItemId, unitId, quantity);
        BigDecimal factor = baseAmount.divide(HUNDRED, 6, RoundingMode.HALF_UP);
        return new FoodPortion(
                baseAmount,
                food.getKcalPer100g().multiply(factor).setScale(0, RoundingMode.HALF_UP),
                food.getProteinPer100g().multiply(factor).setScale(2, RoundingMode.HALF_UP),
                food.getCarbsPer100g().multiply(factor).setScale(2, RoundingMode.HALF_UP),
                food.getFatPer100g().multiply(factor).setScale(2, RoundingMode.HALF_UP));
    }

    /**
     * Resolves a unit that belongs to the given food and can be used for a
     * calculation. The caller uses the returned label for display; macros and the
     * base amount still come from {@link #calculatePortion(Long, Long, BigDecimal)}.
     */
    @Transactional(readOnly = true)
    public FoodUnit requireUsableUnit(Long foodItemId, Long unitId) {
        FoodUnit unit = unitRepository.findByIdAndFoodItemId(unitId, foodItemId)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "invalid_unit",
                        "La unidad no pertenece a este alimento"));
        if (unit.getGramsEquivalent() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_unit",
                    "La unidad no tiene una equivalencia definida y no puede usarse para el cálculo");
        }
        return unit;
    }

    /**
     * Exact conversion for standard labels, preferred over any stored value so a
     * mistyped equivalence for 'g'/'kg'/'ml'/'l' cannot corrupt calculations.
     */
    private BigDecimal exactFactor(String label, NutritionalBasis basis) {
        if (basis == NutritionalBasis.PER_100_G) {
            if ("g".equals(label)) {
                return BigDecimal.ONE;
            }
            if ("kg".equals(label)) {
                return ONE_THOUSAND;
            }
        } else if (basis == NutritionalBasis.PER_100_ML) {
            if ("ml".equals(label)) {
                return BigDecimal.ONE;
            }
            if ("l".equals(label)) {
                return ONE_THOUSAND;
            }
        }
        return null;
    }

    /** Adds or updates a unit on a CUSTOM food owned by the caller. */
    @Transactional
    public FoodUnitResponse addOrUpdateUnit(Long userId, Long foodItemId, CreateFoodUnitRequest request) {
        FoodItem food = foodRepository.findById(foodItemId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "food_not_found",
                        "No encontramos ese alimento"));
        requireCustomOwned(food, userId);

        String label = request.label().trim();
        // The unique key uses a case-insensitive collation, so normalize the Java
        // lookup key as well to keep the intent explicit and consistent.
        String lookupLabel = label.toLowerCase(Locale.ROOT);
        FoodUnit unit = unitRepository.findByFoodItemIdAndLabel(foodItemId, lookupLabel).orElse(null);
        if (unit == null) {
            unit = new FoodUnit(food, label, request.gramsEquivalent(),
                    Boolean.TRUE.equals(request.isDefault()));
            unitRepository.saveAndFlush(unit);
        } else {
            unit.setGramsEquivalent(request.gramsEquivalent());
            unit.setDefault(Boolean.TRUE.equals(request.isDefault()));
            unitRepository.saveAndFlush(unit);
        }

        if (unit.isDefault()) {
            clearOtherDefaults(foodItemId, unit.getId());
        }
        return toResponse(unit);
    }

    @Transactional(readOnly = true)
    public List<FoodUnitResponse> listUnits(Long foodItemId) {
        return unitRepository.findByFoodItemIdOrderByIsDefaultDescLabelAsc(foodItemId).stream()
                .map(this::toResponse)
                .toList();
    }

    /**
     * Creates the exact base unit plus any extra units supplied at creation time.
     * Duplicates and labels colliding with the base unit are skipped so the unique
     * (food_item_id, label) constraint is never violated. At most one unit is
     * marked as default.
     */
    @Transactional
    public void createBaseUnits(FoodItem food, List<CreateFoodUnitRequest> extras) {
        String baseLabel = food.getBasis() == NutritionalBasis.PER_100_ML ? "ml" : "g";
        Set<String> used = new LinkedHashSet<>();
        used.add(baseLabel);
        List<CreateFoodUnitRequest> validExtras = new ArrayList<>();
        if (extras != null) {
            for (CreateFoodUnitRequest extra : extras) {
                String label = extra.label() == null ? null : extra.label().trim();
                if (label == null || label.isBlank()) {
                    continue;
                }
                // The DB unique key (food_item_id, label) uses utf8mb4_unicode_ci,
                // so collisions must be detected case-insensitively too. The
                // normalized key is only for dedup; the entity keeps the original
                // trimmed label so user-visible labels are unchanged.
                String key = label.toLowerCase(Locale.ROOT);
                if (!used.add(key)) {
                    continue;
                }
                validExtras.add(extra);
            }
        }

        // Exactly one default: the first valid extra that requests it, otherwise the base unit.
        boolean defaultOnExtra = validExtras.stream().anyMatch(extra -> Boolean.TRUE.equals(extra.isDefault()));
        unitRepository.saveAndFlush(new FoodUnit(food, baseLabel, BigDecimal.ONE, !defaultOnExtra));

        boolean defaultAssigned = false;
        for (CreateFoodUnitRequest extra : validExtras) {
            boolean isDefault = Boolean.TRUE.equals(extra.isDefault()) && !defaultAssigned;
            if (isDefault) {
                defaultAssigned = true;
            }
            unitRepository.saveAndFlush(new FoodUnit(food, extra.label().trim(), extra.gramsEquivalent(), isDefault));
        }
    }

    private void clearOtherDefaults(Long foodItemId, Long keepId) {
        for (FoodUnit other : unitRepository.findByFoodItemIdOrderByIsDefaultDescLabelAsc(foodItemId)) {
            if (other.isDefault() && !other.getId().equals(keepId)) {
                other.setDefault(false);
            }
        }
    }

    private void requireCustomOwned(FoodItem food, Long userId) {
        if (food.getScope() != FoodScope.CUSTOM
                || !userId.equals(food.getUserId())
                || food.getDeletedAt() != null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_food",
                    "Solo puedes modificar unidades de tus propios alimentos personalizados");
        }
    }

    private FoodUnitResponse toResponse(FoodUnit unit) {
        return new FoodUnitResponse(
                unit.getId(),
                unit.getFoodItem().getId(),
                unit.getLabel(),
                unit.getGramsEquivalent(),
                unit.isDefault());
    }
}
