package com.geovanni.miscalorias.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.geovanni.miscalorias.analytics.domain.BodyMeasurement;
import com.geovanni.miscalorias.analytics.domain.Evaluation;
import com.geovanni.miscalorias.analytics.domain.EvaluationDecision;
import com.geovanni.miscalorias.analytics.domain.EvaluationStatus;
import com.geovanni.miscalorias.analytics.domain.MeasurementSource;
import com.geovanni.miscalorias.analytics.repository.BodyMeasurementRepository;
import com.geovanni.miscalorias.analytics.repository.EvaluationRepository;
import com.geovanni.miscalorias.auth.domain.AppUser;
import com.geovanni.miscalorias.auth.repository.AppUserRepository;
import com.geovanni.miscalorias.config.AppTimeProperties;
import com.geovanni.miscalorias.config.EvaluationProperties;
import com.geovanni.miscalorias.config.EvaluationProperties.WeightBand;
import com.geovanni.miscalorias.daily.domain.DailyLog;
import com.geovanni.miscalorias.daily.repository.DailyLogRepository;
import com.geovanni.miscalorias.metabolic.MetabolicEquation;
import com.geovanni.miscalorias.metabolic.NutritionModality;
import com.geovanni.miscalorias.nutritionplan.domain.NutritionPlan;
import com.geovanni.miscalorias.nutritionplan.domain.PlanStatus;
import com.geovanni.miscalorias.nutritionplan.repository.NutritionPlanRepository;
import com.geovanni.miscalorias.nutritionplan.service.NutritionPlanService;
import com.geovanni.miscalorias.nutritionplan.web.dto.CreatePlanProposalRequest;
import com.geovanni.miscalorias.nutritionplan.web.dto.NutritionPlanResponse;
import com.geovanni.miscalorias.profile.domain.Sex;
import com.geovanni.miscalorias.shared.web.ApiException;

/** A 14-day window with seven days in each half; the split starts on 2026-11-11. */
@ExtendWith(MockitoExtension.class)
class EvaluationServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long PLAN_ID = 10L;
    private static final Long EVALUATION_ID = 42L;
    private static final LocalDate END = LocalDate.of(2026, 11, 17);
    private static final LocalDate START = END.minusDays(13);
    private static final Instant NOW = Instant.parse("2026-11-17T12:00:00Z");

    @Mock
    private EvaluationRepository evaluationRepository;
    @Mock
    private NutritionPlanRepository nutritionPlanRepository;
    @Mock
    private BodyMeasurementRepository bodyMeasurementRepository;
    @Mock
    private DailyLogRepository dailyLogRepository;
    @Mock
    private AppUserRepository appUserRepository;
    @Mock
    private NutritionPlanService nutritionPlanService;

    private EvaluationService service;
    private AppUser user;
    private NutritionPlan plan;

    @BeforeEach
    void setUp() {
        EvaluationProperties properties = new EvaluationProperties(14, 2, 7, new BigDecimal("80.0"), Map.of(
                NutritionModality.FAT_LOSS,
                        new WeightBand(new BigDecimal("-3.0"), new BigDecimal("-0.5")),
                NutritionModality.BULKING,
                        new WeightBand(new BigDecimal("0.25"), new BigDecimal("1.5")),
                NutritionModality.RECOMPOSITION,
                        new WeightBand(new BigDecimal("-1.5"), new BigDecimal("0.5")),
                NutritionModality.MAINTENANCE,
                        new WeightBand(new BigDecimal("-1.0"), new BigDecimal("1.0"))));
        service = new EvaluationService(evaluationRepository, nutritionPlanRepository,
                bodyMeasurementRepository, dailyLogRepository, appUserRepository, nutritionPlanService,
                properties, new AppTimeProperties("America/Mexico_City"),
                Clock.fixed(NOW, ZoneOffset.UTC));

        user = new AppUser("evaluation-test@example.com", "Evaluation Test", null);
        ReflectionTestUtils.setField(user, "id", USER_ID);
        plan = plan(NutritionModality.FAT_LOSS);
        plan.activate(1, NOW);

        lenient().when(nutritionPlanRepository.findActiveByUserId(USER_ID)).thenReturn(Optional.of(plan));
        lenient().when(appUserRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        lenient().when(evaluationRepository.saveAndFlush(any(Evaluation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    // ---------- runEvaluation ----------

    @Test
    void missingSecondHalfMeasurementsProduceInsufficientDataWithoutTouchingThePlan() {
        when(bodyMeasurementRepository
                .findByUserIdAndMeasuredOnBetweenOrderByMeasuredOnAsc(USER_ID, START, END))
                .thenReturn(List.of(measurement(START, "80.00")));

        Evaluation result = service.runEvaluation(USER_ID, END);

        assertThat(result.getEvaluationStatus()).isEqualTo(EvaluationStatus.INSUFFICIENT_DATA);
        assertThat(result.getDecision()).isEqualTo(EvaluationDecision.PENDING);
        assertThat(result.getRecommendation()).contains("segunda mitad").contains("2 mediciones");
        assertThat(result.getWeightStartAvg()).isEqualByComparingTo("80.00");
        assertThat(result.getWeightEndAvg()).isNull();
        assertThat(result.getWeightChangePct()).isNull();
        verifyNoInteractions(nutritionPlanService);
        verifyNoInteractions(dailyLogRepository);
        assertThat(plan.getStatus()).isEqualTo(PlanStatus.ACTIVE);
        assertThat(plan.getVersion()).isEqualTo(1);
    }

    @Test
    void fewerLoggedDaysThanTheMinimumProduceInsufficientDataWithoutTouchingThePlan() {
        stubMeasurements("80.00", "78.50");
        when(dailyLogRepository.findByUserIdAndLogDateBetweenOrderByLogDateAsc(USER_ID, START, END))
                .thenReturn(logs(5));

        Evaluation result = service.runEvaluation(USER_ID, END);

        assertThat(result.getEvaluationStatus()).isEqualTo(EvaluationStatus.INSUFFICIENT_DATA);
        assertThat(result.getDecision()).isEqualTo(EvaluationDecision.PENDING);
        assertThat(result.getRecommendation())
                .contains("al menos 7 días registrados")
                .contains("solo hay 5");
        assertThat(result.getAdherencePct()).isNull();
        assertThat(result.getWeightChangePct()).isEqualByComparingTo("-1.875");
        verifyNoInteractions(nutritionPlanService);
        assertThat(plan.getStatus()).isEqualTo(PlanStatus.ACTIVE);
        assertThat(plan.getVersion()).isEqualTo(1);
    }

    @Test
    void lowAdherenceWithStalledWeightProducesReviewAndNoPlanChange() {
        stubMeasurements("80.00", "80.00");
        when(dailyLogRepository.findByUserIdAndLogDateBetweenOrderByLogDateAsc(USER_ID, START, END))
                .thenReturn(logs(7));

        Evaluation result = service.runEvaluation(USER_ID, END);

        assertThat(result.getEvaluationStatus()).isEqualTo(EvaluationStatus.REVIEW);
        assertThat(result.getDecision()).isEqualTo(EvaluationDecision.PENDING);
        assertThat(result.getWeightChangePct()).isEqualByComparingTo("0.000");
        assertThat(result.getAdherencePct()).isEqualByComparingTo("50.00");
        assertThat(result.getRecommendation()).contains("constancia").contains("calorías");
        verifyNoInteractions(nutritionPlanService);
        assertThat(plan.getStatus()).isEqualTo(PlanStatus.ACTIVE);
    }

    @Test
    void stalledFatLossWithGoodAdherenceProposesAdjustmentWithoutMutatingThePlan() {
        stubMeasurements("80.00", "80.00");
        when(dailyLogRepository.findByUserIdAndLogDateBetweenOrderByLogDateAsc(USER_ID, START, END))
                .thenReturn(logs(12));

        Evaluation result = service.runEvaluation(USER_ID, END);

        assertThat(result.getEvaluationStatus()).isEqualTo(EvaluationStatus.PROPOSE_ADJUSTMENT);
        assertThat(result.getDecision()).isEqualTo(EvaluationDecision.PENDING);
        assertThat(result.getAdherencePct()).isEqualByComparingTo("85.71");
        assertThat(result.getRecommendation())
                .contains("FAT_LOSS")
                .contains("0.000")
                .contains("-3.0")
                .contains("-0.5")
                .contains("reducir las calorías");
        verifyNoInteractions(nutritionPlanService);
        assertThat(plan.getStatus()).isEqualTo(PlanStatus.ACTIVE);
        assertThat(plan.getVersion()).isEqualTo(1);
        assertThat(plan.getWeightReferenceKg()).isEqualByComparingTo("80.00");
    }

    @Test
    void weightInsideTheConfiguredBandMaintainsThePlan() {
        stubMeasurements("80.00", "78.50");
        when(dailyLogRepository.findByUserIdAndLogDateBetweenOrderByLogDateAsc(USER_ID, START, END))
                .thenReturn(logs(12));

        Evaluation result = service.runEvaluation(USER_ID, END);

        assertThat(result.getEvaluationStatus()).isEqualTo(EvaluationStatus.MAINTAIN);
        assertThat(result.getWeightChangePct()).isEqualByComparingTo("-1.875");
        assertThat(result.getRecommendation()).contains("Mantén el plan actual");
        verifyNoInteractions(nutritionPlanService);
    }

    // ---------- decideEvaluation ----------

    @Test
    void acceptedAdjustmentCreatesAndConfirmsANewPlanVersionThroughThePlanService() {
        Evaluation evaluation = evaluation(EvaluationStatus.PROPOSE_ADJUSTMENT, EvaluationDecision.PENDING);
        when(evaluationRepository.findByIdAndUserId(EVALUATION_ID, USER_ID)).thenReturn(Optional.of(evaluation));
        when(bodyMeasurementRepository.findTopByUserIdOrderByMeasuredOnDescIdDesc(USER_ID))
                .thenReturn(Optional.of(measurement(END, "79.00")));
        NutritionPlan proposalPlan = plan(NutritionModality.FAT_LOSS);
        ReflectionTestUtils.setField(proposalPlan, "id", 99L);
        NutritionPlanResponse proposal = NutritionPlanResponse.of(proposalPlan);
        when(nutritionPlanService.createProposal(eq(USER_ID), any(CreatePlanProposalRequest.class)))
                .thenReturn(proposal);

        Evaluation result = service.decideEvaluation(USER_ID, EVALUATION_ID, EvaluationDecision.ACCEPTED, "aceptada");

        assertThat(result.getDecision()).isEqualTo(EvaluationDecision.ACCEPTED);
        assertThat(result.getDecidedAt()).isEqualTo(NOW);
        assertThat(result.getNote()).isEqualTo("aceptada");

        ArgumentCaptor<CreatePlanProposalRequest> requestCaptor =
                ArgumentCaptor.forClass(CreatePlanProposalRequest.class);
        verify(nutritionPlanService).createProposal(eq(USER_ID), requestCaptor.capture());
        CreatePlanProposalRequest sent = requestCaptor.getValue();
        assertThat(sent.modality()).isEqualTo(NutritionModality.FAT_LOSS);
        assertThat(sent.weightReferenceKg()).isEqualByComparingTo("79.00");
        assertThat(sent.changeReason()).isEqualTo("EVALUATION_42");
        verify(nutritionPlanService).confirmProposal(USER_ID, 99L, "EVALUATION_42");
    }

    @Test
    void rejectedEvaluationNeverTouchesThePlan() {
        Evaluation evaluation = evaluation(EvaluationStatus.PROPOSE_ADJUSTMENT, EvaluationDecision.PENDING);
        when(evaluationRepository.findByIdAndUserId(EVALUATION_ID, USER_ID)).thenReturn(Optional.of(evaluation));

        Evaluation result = service.decideEvaluation(USER_ID, EVALUATION_ID, EvaluationDecision.REJECTED, null);

        assertThat(result.getDecision()).isEqualTo(EvaluationDecision.REJECTED);
        assertThat(result.getDecidedAt()).isEqualTo(NOW);
        verifyNoInteractions(nutritionPlanService);
    }

    @Test
    void reDecidingAClosedEvaluationIsRejected() {
        Evaluation evaluation = evaluation(EvaluationStatus.MAINTAIN, EvaluationDecision.ACCEPTED);
        when(evaluationRepository.findByIdAndUserId(EVALUATION_ID, USER_ID)).thenReturn(Optional.of(evaluation));

        assertThatThrownBy(() -> service.decideEvaluation(
                USER_ID, EVALUATION_ID, EvaluationDecision.REJECTED, null))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo("evaluation_already_decided");
                    assertThat(ex).hasMessage("Esta evaluación ya fue decidida");
                });
        verifyNoInteractions(nutritionPlanService);
    }

    // ---------- helpers ----------

    private void stubMeasurements(String startWeight, String endWeight) {
        when(bodyMeasurementRepository
                .findByUserIdAndMeasuredOnBetweenOrderByMeasuredOnAsc(USER_ID, START, END))
                .thenReturn(List.of(measurement(START, startWeight), measurement(END, endWeight)));
    }

    private BodyMeasurement measurement(LocalDate date, String weight) {
        return new BodyMeasurement(user, date, new BigDecimal(weight), null, null, null, null,
                MeasurementSource.MANUAL);
    }

    private List<DailyLog> logs(int count) {
        List<DailyLog> result = new ArrayList<>();
        for (int day = 0; day < count; day++) {
            result.add(new DailyLog(USER_ID, START.plusDays(day)));
        }
        return result;
    }

    private NutritionPlan plan(NutritionModality modality) {
        NutritionPlan plan = new NutritionPlan(
                USER_ID,
                modality,
                MetabolicEquation.MIFFLIN_ST_JEOR,
                Sex.MALE,
                30,
                new BigDecimal("80.00"),
                new BigDecimal("175.00"),
                1600,
                new BigDecimal("1.5500"),
                2480,
                new BigDecimal("-0.2000"),
                1984,
                160,
                70,
                200,
                Map.of(),
                Map.of(),
                "TEST");
        ReflectionTestUtils.setField(plan, "id", PLAN_ID);
        return plan;
    }

    private Evaluation evaluation(EvaluationStatus status, EvaluationDecision decision) {
        Evaluation evaluation = new Evaluation(user, plan, END, START, END, status,
                new BigDecimal("80.00"), new BigDecimal("80.00"), new BigDecimal("0.000"),
                new BigDecimal("85.71"), "Prueba", decision, null);
        ReflectionTestUtils.setField(evaluation, "id", EVALUATION_ID);
        return evaluation;
    }
}
