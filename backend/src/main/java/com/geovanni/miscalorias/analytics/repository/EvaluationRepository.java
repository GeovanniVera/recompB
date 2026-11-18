package com.geovanni.miscalorias.analytics.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.geovanni.miscalorias.analytics.domain.Evaluation;

public interface EvaluationRepository extends JpaRepository<Evaluation, Long> {

    /** Newest evaluations first, with id as the tie-breaker. */
    List<Evaluation> findByUserIdOrderByEvaluatedOnDescIdDesc(Long userId);

    Optional<Evaluation> findByIdAndUserId(Long id, Long userId);
}
