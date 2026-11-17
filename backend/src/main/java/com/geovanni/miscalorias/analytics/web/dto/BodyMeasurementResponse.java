package com.geovanni.miscalorias.analytics.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.geovanni.miscalorias.analytics.domain.BodyMeasurement;
import com.geovanni.miscalorias.analytics.domain.MeasurementSource;

public record BodyMeasurementResponse(
        Long id,
        LocalDate measuredOn,
        BigDecimal weightKg,
        BigDecimal waistCm,
        BigDecimal hipCm,
        BigDecimal bodyFatPct,
        String note,
        MeasurementSource source,
        Instant createdAt) {

    public static BodyMeasurementResponse of(BodyMeasurement measurement) {
        return new BodyMeasurementResponse(
                measurement.getId(),
                measurement.getMeasuredOn(),
                measurement.getWeightKg(),
                measurement.getWaistCm(),
                measurement.getHipCm(),
                measurement.getBodyFatPct(),
                measurement.getNote(),
                measurement.getSource(),
                measurement.getCreatedAt());
    }
}
