package com.geovanni.miscalorias.catalog.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.geovanni.miscalorias.catalog.domain.Recipe;
import com.geovanni.miscalorias.catalog.domain.RecipeStatus;

public interface RecipeRepository extends JpaRepository<Recipe, Long> {

    List<Recipe> findByUserIdAndStatusOrderByUpdatedAtDesc(Long userId, RecipeStatus status);

    Optional<Recipe> findByIdAndUserId(Long id, Long userId);
}
