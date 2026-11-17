package com.geovanni.miscalorias.nutritionplan.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.geovanni.miscalorias.nutritionplan.domain.NutritionPlan;
import com.geovanni.miscalorias.nutritionplan.domain.PlanStatus;

public interface NutritionPlanRepository extends JpaRepository<NutritionPlan, Long> {

    /** The single ACTIVE plan of a user, if any. */
    Optional<NutritionPlan> findFirstByUserIdAndStatusOrderByVersionDesc(Long userId, PlanStatus status);

    default Optional<NutritionPlan> findActiveByUserId(Long userId) {
        return findFirstByUserIdAndStatusOrderByVersionDesc(userId, PlanStatus.ACTIVE);
    }

    /** Confirmed plans, newest version first. DRAFT rows have a null version and sort last. */
    List<NutritionPlan> findByUserIdOrderByVersionDescIdDesc(Long userId);

    Optional<NutritionPlan> findByIdAndUserId(Long id, Long userId);

    @Query("select max(p.version) from NutritionPlan p where p.userId = :userId")
    Integer findMaxVersionByUserId(@Param("userId") Long userId);
}
