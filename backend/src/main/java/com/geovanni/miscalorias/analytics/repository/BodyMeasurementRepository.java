package com.geovanni.miscalorias.analytics.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.geovanni.miscalorias.analytics.domain.BodyMeasurement;

public interface BodyMeasurementRepository extends JpaRepository<BodyMeasurement, Long> {

    /** The most recent measurement by date, with id as the tie-breaker. */
    Optional<BodyMeasurement> findTopByUserIdOrderByMeasuredOnDescIdDesc(Long userId);

    Optional<BodyMeasurement> findByUserIdAndMeasuredOn(Long userId, LocalDate measuredOn);

    List<BodyMeasurement> findByUserIdOrderByMeasuredOnDesc(Long userId);

    List<BodyMeasurement> findByUserIdAndMeasuredOnBetweenOrderByMeasuredOnAsc(
            Long userId, LocalDate from, LocalDate to);
}
