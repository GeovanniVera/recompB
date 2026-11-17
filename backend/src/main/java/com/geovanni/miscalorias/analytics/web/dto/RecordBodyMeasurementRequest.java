package com.geovanni.miscalorias.analytics.web.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.geovanni.miscalorias.analytics.domain.MeasurementSource;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request to record or consolidate a measurement for one calendar day. */
public record RecordBodyMeasurementRequest(
        /** Defaults to today in the configured timezone when omitted. */
        LocalDate measuredOn,

        @NotNull(message = "weightKg is required")
        @DecimalMin(value = "20", inclusive = false, message = "weightKg must be greater than 20")
        @DecimalMax(value = "400", inclusive = false, message = "weightKg must be less than 400")
        @Digits(integer = 3, fraction = 2)
        BigDecimal weightKg,

        @DecimalMin(value = "30", inclusive = false, message = "waistCm must be greater than 30")
        @DecimalMax(value = "300", inclusive = false, message = "waistCm must be less than 300")
        @Digits(integer = 3, fraction = 2)
        BigDecimal waistCm,

        @DecimalMin(value = "30", inclusive = false, message = "hipCm must be greater than 30")
        @DecimalMax(value = "300", inclusive = false, message = "hipCm must be less than 300")
        @Digits(integer = 3, fraction = 2)
        BigDecimal hipCm,

        @DecimalMin(value = "2", message = "bodyFatPct must be at least 2")
        @DecimalMax(value = "70", message = "bodyFatPct must not exceed 70")
        @Digits(integer = 2, fraction = 2)
        BigDecimal bodyFatPct,

        @Size(max = 500, message = "note must not exceed 500 characters")
        String note,

        /** Defaults to MANUAL when omitted. */
        MeasurementSource source) {
}
