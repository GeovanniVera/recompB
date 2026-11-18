package com.geovanni.miscalorias.analytics.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.geovanni.miscalorias.analytics.domain.Evaluation;
import com.geovanni.miscalorias.analytics.domain.EvaluationDecision;
import com.geovanni.miscalorias.analytics.domain.EvaluationStatus;

/** Nullable metrics are always serialized so the client sees a stable shape. */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record EvaluationResponse(
        Long id,
        Long userId,
        Long planId,
        LocalDate evaluatedOn,
        LocalDate periodStart,
        LocalDate periodEnd,
        EvaluationStatus evaluationStatus,
        BigDecimal weightStartAvg,
        BigDecimal weightEndAvg,
        BigDecimal weightChangePct,
        BigDecimal adherencePct,
        String recommendation,
        EvaluationDecision decision,
        Instant decidedAt,
        String note,
        Instant createdAt) {

    public static EvaluationResponse of(Evaluation evaluation) {
        return new EvaluationResponse(
                evaluation.getId(),
                evaluation.getUser().getId(),
                evaluation.getPlan().getId(),
                evaluation.getEvaluatedOn(),
                evaluation.getPeriodStart(),
                evaluation.getPeriodEnd(),
                evaluation.getEvaluationStatus(),
                evaluation.getWeightStartAvg(),
                evaluation.getWeightEndAvg(),
                evaluation.getWeightChangePct(),
                evaluation.getAdherencePct(),
                evaluation.getRecommendation(),
                evaluation.getDecision(),
                evaluation.getDecidedAt(),
                evaluation.getNote(),
                evaluation.getCreatedAt());
    }
}
