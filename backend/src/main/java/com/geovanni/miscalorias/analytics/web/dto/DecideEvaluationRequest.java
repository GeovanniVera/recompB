package com.geovanni.miscalorias.analytics.web.dto;

import com.geovanni.miscalorias.analytics.domain.EvaluationDecision;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A decision must be explicit; the optional note is kept with the evaluation. */
public record DecideEvaluationRequest(
        @NotNull(message = "La decisión es obligatoria") EvaluationDecision decision,
        @Size(max = 1000, message = "La nota no puede pasar de 1000 caracteres") String note) {
}
