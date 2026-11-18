package com.geovanni.miscalorias.analytics.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.geovanni.miscalorias.analytics.domain.BodyMeasurement;
import com.geovanni.miscalorias.analytics.domain.Evaluation;
import com.geovanni.miscalorias.analytics.domain.EvaluationDecision;
import com.geovanni.miscalorias.analytics.domain.EvaluationStatus;
import com.geovanni.miscalorias.analytics.repository.BodyMeasurementRepository;
import com.geovanni.miscalorias.analytics.repository.EvaluationRepository;
import com.geovanni.miscalorias.auth.domain.AppUser;
import com.geovanni.miscalorias.auth.repository.AppUserRepository;
import com.geovanni.miscalorias.config.AppTimeProperties;
import com.geovanni.miscalorias.config.EvaluationProperties;
import com.geovanni.miscalorias.config.EvaluationProperties.WeightBand;
import com.geovanni.miscalorias.daily.domain.DailyLog;
import com.geovanni.miscalorias.daily.repository.DailyLogRepository;
import com.geovanni.miscalorias.nutritionplan.domain.NutritionPlan;
import com.geovanni.miscalorias.nutritionplan.repository.NutritionPlanRepository;
import com.geovanni.miscalorias.nutritionplan.service.NutritionPlanService;
import com.geovanni.miscalorias.nutritionplan.web.dto.CreatePlanProposalRequest;
import com.geovanni.miscalorias.nutritionplan.web.dto.NutritionPlanResponse;
import com.geovanni.miscalorias.shared.web.ApiException;
import com.geovanni.miscalorias.shared.web.ResourceNotFoundException;

/**
 * Evaluates a fortnight of body measurements and daily logs against the
 * configured expectations of the active plan modality. An evaluation is only
 * advisory: a new plan version is created when the user accepts a proposal.
 */
@Service
public class EvaluationService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int WEIGHT_SCALE = 2;
    private static final int CHANGE_SCALE = 3;
    private static final int ADHERENCE_SCALE = 2;

    private final EvaluationRepository evaluationRepository;
    private final NutritionPlanRepository nutritionPlanRepository;
    private final BodyMeasurementRepository bodyMeasurementRepository;
    private final DailyLogRepository dailyLogRepository;
    private final AppUserRepository appUserRepository;
    private final NutritionPlanService nutritionPlanService;
    private final EvaluationProperties properties;
    private final AppTimeProperties timeProperties;
    private final Clock clock;

    public EvaluationService(EvaluationRepository evaluationRepository,
            NutritionPlanRepository nutritionPlanRepository,
            BodyMeasurementRepository bodyMeasurementRepository,
            DailyLogRepository dailyLogRepository,
            AppUserRepository appUserRepository,
            NutritionPlanService nutritionPlanService,
            EvaluationProperties properties,
            AppTimeProperties timeProperties,
            Clock clock) {
        this.evaluationRepository = evaluationRepository;
        this.nutritionPlanRepository = nutritionPlanRepository;
        this.bodyMeasurementRepository = bodyMeasurementRepository;
        this.dailyLogRepository = dailyLogRepository;
        this.appUserRepository = appUserRepository;
        this.nutritionPlanService = nutritionPlanService;
        this.properties = properties;
        this.timeProperties = timeProperties;
        this.clock = clock;
    }

    /** Runs an evaluation for the {@code periodDays}-long window ending on the given date. */
    @Transactional
    public Evaluation runEvaluation(Long userId, LocalDate evaluationDate) {
        NutritionPlan plan = nutritionPlanRepository.findActiveByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "no_active_plan",
                        "El usuario no tiene un plan activo"));
        AppUser user = appUserRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No existe el usuario %d".formatted(userId)));

        LocalDate periodEnd = evaluationDate != null
                ? evaluationDate
                : LocalDate.now(timeProperties.zoneId());
        LocalDate periodStart = periodEnd.minusDays(properties.periodDays() - 1L);

        List<BodyMeasurement> measurements = bodyMeasurementRepository
                .findByUserIdAndMeasuredOnBetweenOrderByMeasuredOnAsc(userId, periodStart, periodEnd);
        LocalDate halfStart = periodStart.plusDays(properties.halfWindowDays());
        BigDecimal startAvg = averageWeight(measurements, periodStart, halfStart.minusDays(1));
        BigDecimal endAvg = averageWeight(measurements, halfStart, periodEnd);

        if (startAvg == null || endAvg == null
                || measurements.size() < properties.minWeightMeasurements()) {
            String recommendation = insufficientDataReason(
                    startAvg, endAvg, measurements.size(), properties.minWeightMeasurements());
            return persist(new Evaluation(user, plan, periodEnd, periodStart, periodEnd,
                    EvaluationStatus.INSUFFICIENT_DATA, startAvg, endAvg, null, null,
                    recommendation, EvaluationDecision.PENDING, null));
        }

        BigDecimal weightChangePct = percentageChange(startAvg, endAvg);

        List<DailyLog> logs = dailyLogRepository
                .findByUserIdAndLogDateBetweenOrderByLogDateAsc(userId, periodStart, periodEnd);

        int minLoggedDays = properties.getMinLoggedDays();
        if (logs.size() < minLoggedDays) {
            String recommendation = ("Se requieren al menos %d días registrados para evaluar; "
                    + "solo hay %d.").formatted(minLoggedDays, logs.size());
            return persist(new Evaluation(user, plan, periodEnd, periodStart, periodEnd,
                    EvaluationStatus.INSUFFICIENT_DATA, startAvg, endAvg, weightChangePct, null,
                    recommendation, EvaluationDecision.PENDING, null));
        }

        BigDecimal adherencePct = BigDecimal.valueOf(logs.size())
                .multiply(HUNDRED)
                .divide(BigDecimal.valueOf(properties.periodDays()), ADHERENCE_SCALE, RoundingMode.HALF_UP);
        if (adherencePct.compareTo(HUNDRED) > 0) {
            adherencePct = HUNDRED;
        }

        EvaluationStatus status;
        String recommendation;
        if (adherencePct.compareTo(properties.minAdherencePct()) < 0) {
            status = EvaluationStatus.REVIEW;
            recommendation = ("Tu constancia al registrar días fue del %s%%, por debajo del mínimo del %s%%. "
                    + "Antes de cambiar las calorías, registra tus días de forma constante durante todo el período.")
                    .formatted(adherencePct.toPlainString(), properties.minAdherencePct().toPlainString());
        } else {
            WeightBand band = properties.bandFor(plan.getModality());
            if (weightChangePct.compareTo(band.minPct()) >= 0
                    && weightChangePct.compareTo(band.maxPct()) <= 0) {
                status = EvaluationStatus.MAINTAIN;
                recommendation = ("Tu cambio de peso fue del %s%%, dentro del rango esperado para %s "
                        + "(%s%% a %s%%). Mantén el plan actual.")
                        .formatted(weightChangePct.toPlainString(), plan.getModality().name(),
                                band.minPct().toPlainString(), band.maxPct().toPlainString());
            } else {
                status = EvaluationStatus.PROPOSE_ADJUSTMENT;
                String direction = weightChangePct.compareTo(band.minPct()) < 0
                        ? "aumentar las calorías" : "reducir las calorías";
                recommendation = ("Con la modalidad %s observaste un cambio de peso del %s%%, fuera del rango "
                        + "esperado de %s%% a %s%%. Se sugiere %s. Revisa la propuesta antes de aceptarla.")
                        .formatted(plan.getModality().name(), weightChangePct.toPlainString(),
                                band.minPct().toPlainString(), band.maxPct().toPlainString(), direction);
            }
        }

        return persist(new Evaluation(user, plan, periodEnd, periodStart, periodEnd, status,
                startAvg, endAvg, weightChangePct, adherencePct, recommendation,
                EvaluationDecision.PENDING, null));
    }

    /** Accepting an adjustment proposal creates a new plan version through NutritionPlanService. */
    @Transactional
    public Evaluation decideEvaluation(Long userId, Long evaluationId, EvaluationDecision decision, String note) {
        Evaluation evaluation = evaluationRepository.findByIdAndUserId(evaluationId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("No encontramos esa evaluación"));

        if (evaluation.getDecision() != EvaluationDecision.PENDING) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "evaluation_already_decided",
                    "Esta evaluación ya fue decidida");
        }
        if (decision == null || decision == EvaluationDecision.PENDING) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "evaluation_decision_required",
                    "La decisión debe ser ACEPTADA o RECHAZADA");
        }

        evaluation.decide(decision, Instant.now(clock), note);

        if (decision == EvaluationDecision.ACCEPTED
                && evaluation.getEvaluationStatus() == EvaluationStatus.PROPOSE_ADJUSTMENT) {
            NutritionPlan plan = evaluation.getPlan();
            String changeReason = "EVALUATION_" + evaluationId;
            BigDecimal latestWeight = bodyMeasurementRepository
                    .findTopByUserIdOrderByMeasuredOnDescIdDesc(userId)
                    .map(BodyMeasurement::getWeightKg)
                    .orElse(plan.getWeightReferenceKg());
            CreatePlanProposalRequest request = new CreatePlanProposalRequest(
                    plan.getModality(),
                    null, null, null, null,
                    latestWeight,
                    null, null, null, null, null, null,
                    changeReason);
            NutritionPlanResponse proposal = nutritionPlanService.createProposal(userId, request);
            nutritionPlanService.confirmProposal(userId, proposal.id(), changeReason);
        }

        return persist(evaluation);
    }

    @Transactional(readOnly = true)
    public List<Evaluation> getEvaluations(Long userId) {
        return evaluationRepository.findByUserIdOrderByEvaluatedOnDescIdDesc(userId);
    }

    private Evaluation persist(Evaluation evaluation) {
        return evaluationRepository.saveAndFlush(evaluation);
    }

    /** Average weight inside a closed date interval, or null when there is no measurement. */
    private BigDecimal averageWeight(List<BodyMeasurement> measurements, LocalDate from, LocalDate to) {
        List<BigDecimal> weights = measurements.stream()
                .filter(measurement -> !measurement.getMeasuredOn().isBefore(from)
                        && !measurement.getMeasuredOn().isAfter(to))
                .map(BodyMeasurement::getWeightKg)
                .toList();
        if (weights.isEmpty()) {
            return null;
        }
        BigDecimal sum = weights.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(weights.size()), WEIGHT_SCALE, RoundingMode.HALF_UP);
    }

    private BigDecimal percentageChange(BigDecimal start, BigDecimal end) {
        if (start.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO.setScale(CHANGE_SCALE);
        }
        return end.subtract(start).multiply(HUNDRED).divide(start, CHANGE_SCALE, RoundingMode.HALF_UP);
    }

    private String insufficientDataReason(BigDecimal startAvg, BigDecimal endAvg, int count, int required) {
        List<String> missing = new ArrayList<>();
        if (startAvg == null) {
            missing.add("un peso promedio en la primera mitad del período");
        }
        if (endAvg == null) {
            missing.add("un peso promedio en la segunda mitad del período");
        }
        if (count < required) {
            missing.add("al menos %d mediciones de peso en el período (solo hay %d)".formatted(required, count));
        }
        return "No hay datos suficientes para evaluar: falta " + String.join(", ", missing) + ".";
    }
}
