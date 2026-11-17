package com.geovanni.miscalorias.catalog.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.geovanni.miscalorias.catalog.domain.FoodUnit;

public interface FoodUnitRepository extends JpaRepository<FoodUnit, Long> {

    List<FoodUnit> findByFoodItemIdOrderByIsDefaultDescLabelAsc(Long foodItemId);

    Optional<FoodUnit> findByIdAndFoodItemId(Long id, Long foodItemId);

    Optional<FoodUnit> findByFoodItemIdAndLabel(Long foodItemId, String label);

    void deleteByFoodItemId(Long foodItemId);
}
