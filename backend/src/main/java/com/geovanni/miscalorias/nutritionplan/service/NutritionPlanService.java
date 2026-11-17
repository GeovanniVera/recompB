package com.geovanni.miscalorias.nutritionplan.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.geovanni.miscalorias.auth.repository.AppUserRepository;
import com.geovanni.miscalorias.config.AppTimeProperties;
import com.geovanni.miscalorias.metabolic.MetabolicCalculationInput;
import com.geovanni.miscalorias.metabolic.MetabolicCalculationResult;
import com.geovanni.miscalorias.metabolic.MetabolicCalculationService;
import com.geovanni.miscalorias.metabolic.MetabolicEquation;
import com.geovanni.miscalorias.metabolic.NutritionModality;
import com.geovanni.miscalorias.nutritionplan.domain.NutritionPlan;
import com.geovanni.miscalorias.nutritionplan.repository.NutritionPlanRepository;
import com.geovanni.miscalorias.nutritionplan.web.dto.CreatePlanProposalRequest;
import com.geovanni.miscalorias.nutritionplan.web.dto.NutritionPlanResponse;
import com.geovanni.miscalorias.profile.domain.ActivityProfile;
import com.geovanni.miscalorias.profile.domain.DailyActivityLevel;
import com.geovanni.miscalorias.profile.domain.Sex;
import com.geovanni.miscalorias.profile.domain.TrainingIntensity;
import com.geovanni.miscalorias.profile.domain.TrainingType;
import com.geovanni.miscalorias.profile.domain.UserProfile;
import com.geovanni.miscalorias.profile.repository.ActivityProfileRepository;
import com.geovanni.miscalorias.profile.repository.UserProfileRepository;
import com.geovanni.miscalorias.profile.service.ProfileService;
import com.geovanni.miscalorias.shared.web.ApiException;
import com.geovanni.miscalorias.shared.web.ResourceNotFoundException;

/**
 * Orchestrates the metabolic engine and the versioned persistence. The engine
 * stays pure; this service is the only place that maps entities to its input
 * and stores the resulting snapshot.
 */
@Service
public class NutritionPlanService {

    private final NutritionPlanRepository planRepository;
    private final AppUserRepository appUserRepository;
    private final UserProfileRepository profileRepository;
    private final ActivityProfileRepository activityProfileRepository;
    private final ProfileService profileService;
    private final MetabolicCalculationService metabolicService;
    private final AppTimeProperties timeProperties;
    private final Clock clock;

    public NutritionPlanService(NutritionPlanRepository planRepository, AppUserRepository appUserRepository,
            UserProfileRepository profileRepository, ActivityProfileRepository activityProfileRepository,
            ProfileService profileService, MetabolicCalculationService metabolicService,
            AppTimeProperties timeProperties, Clock clock) {
        this.planRepository = planRepository;
        this.appUserRepository = appUserRepository;
        this.profileRepository = profileRepository;
        this.activityProfileRepository = activityProfileRepository;
        this.profileService = profileService;
        this.metabolicService = metabolicService;
        this.timeProperties = timeProperties;
        this.clock = clock;
    }

    @Transactional
    public NutritionPlanResponse createProposal(Long userId, CreatePlanProposalRequest request) {
        UserProfile profile = profileRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No hay perfil para el usuario %d".formatted(userId)));
        LocalDate today = LocalDate.now(timeProperties.zoneId());

        NutritionModality modality = request.modality() != null
                ? request.modality() : NutritionModality.RECOMPOSITION;
        MetabolicEquation equation = request.equation() != null
                ? request.equation() : MetabolicEquation.MIFFLIN_ST_JEOR;
        Sex sex = request.sex() != null ? request.sex() : profile.getSex();
        int age = resolveAge(request, profile, today);
        BigDecimal weight = request.weightReferenceKg() != null
                ? request.weightReferenceKg() : resolveWeight(userId, profile);
        BigDecimal height = request.heightCm() != null ? request.heightCm() : profile.getHeightCm();

        ActivityProfile activity = activityProfileRepository
                .findFirstByUserIdAndValidToIsNullOrderByValidFromDesc(userId)
                .orElse(null);
        DailyActivityLevel level = request.dailyActivityLevel() != null
                ? request.dailyActivityLevel()
                : activity != null ? activity.getDailyActivityLevel() : DailyActivityLevel.LEGACY;
        int days = request.trainingDaysPerWeek() != null
                ? request.trainingDaysPerWeek()
                : activity != null ? activity.getTrainingDaysPerWeek() : profile.getGymDaysPerWeek();
        int minutes = request.trainingMinutes() != null
                ? request.trainingMinutes()
                : activity != null ? activity.getTrainingMinutes() : (days == 0 ? 0 : 60);
        TrainingIntensity intensity = request.trainingIntensity() != null
                ? request.trainingIntensity()
                : activity != null ? activity.getTrainingIntensity() : TrainingIntensity.LEGACY;
        TrainingType type = request.trainingType() != null
                ? request.trainingType()
                : activity != null ? activity.getTrainingType() : TrainingType.LEGACY;

        MetabolicCalculationResult result = metabolicService.calculate(new MetabolicCalculationInput(
                sex, age, weight, height, equation, level, days, minutes, intensity, type, modality));

        Map<String, Object> activitySnapshot = new LinkedHashMap<>();
        activitySnapshot.put("dailyActivityLevel", level.name());
        activitySnapshot.put("trainingDaysPerWeek", days);
        activitySnapshot.put("trainingMinutes", minutes);
        activitySnapshot.put("trainingIntensity", intensity.name());
        activitySnapshot.put("trainingType", type.name());

        Map<String, Object> parameters = new LinkedHashMap<>(result.calculationParameters());
        parameters.put("warnings", result.warnings());

        NutritionPlan plan = new NutritionPlan(
                userId,
                modality,
                equation,
                sex,
                age,
                weight,
                height,
                (int) result.gerKcal(),
                result.activityFactor(),
                (int) result.getKcal(),
                result.energyAdjustmentPct(),
                (int) result.targetKcal(),
                (int) result.proteinG(),
                (int) result.fatG(),
                (int) result.carbsG(),
                activitySnapshot,
                parameters,
                request.changeReason());

        return NutritionPlanResponse.of(planRepository.saveAndFlush(plan));
    }

    @Transactional
    public NutritionPlanResponse confirmProposal(Long userId, Long proposalId, String changeReason) {
        // Serializes concurrent confirmations for the same user. The database
        // unique index is the second line of defense.
        appUserRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No existe el usuario %d".formatted(userId)));

        NutritionPlan proposal = planRepository.findByIdAndUserId(proposalId, userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No encontramos esa propuesta".formatted(proposalId)));
        if (!proposal.isDraft()) {
            throw new ApiException(HttpStatus.CONFLICT, "plan_not_draft",
                    "La propuesta ya no está en estado borrador.");
        }

        Instant now = clock.instant();

        // Close the current ACTIVE plan first so the generated-column unique index
        // never sees two ACTIVE rows, even for a single flushed statement.
        planRepository.findActiveByUserId(userId).ifPresent(active -> {
            active.supersede(now);
            planRepository.saveAndFlush(active);
        });

        int nextVersion = Optional.ofNullable(planRepository.findMaxVersionByUserId(userId)).orElse(0) + 1;
        proposal.activate(nextVersion, now);
        if (StringUtils.hasText(changeReason)) {
            proposal.setChangeReason(changeReason);
        }
        NutritionPlan saved = planRepository.saveAndFlush(proposal);

        // RN-002: BodyMeasurementService owns the legacy profile weight once any
        // measurement exists. Seed it from the plan only when there is no history.
        if (profileService.currentWeightKg(userId) == null) {
            profileRepository.findByUserId(userId).ifPresent(profile -> {
                profile.setCurrentWeightKg(proposal.getWeightReferenceKg());
                profileRepository.saveAndFlush(profile);
            });
        }

        return NutritionPlanResponse.of(saved);
    }

    @Transactional
    public NutritionPlanResponse rejectProposal(Long userId, Long proposalId) {
        NutritionPlan proposal = planRepository.findByIdAndUserId(proposalId, userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No encontramos esa propuesta".formatted(proposalId)));
        if (!proposal.isDraft()) {
            throw new ApiException(HttpStatus.CONFLICT, "plan_not_draft",
                    "Solo una propuesta en borrador se puede rechazar.");
        }
        proposal.cancel();
        return NutritionPlanResponse.of(planRepository.saveAndFlush(proposal));
    }

    @Transactional(readOnly = true)
    public NutritionPlanResponse getActivePlan(Long userId) {
        return planRepository.findActiveByUserId(userId)
                .map(NutritionPlanResponse::of)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No hay plan activo para el usuario %d".formatted(userId)));
    }

    @Transactional(readOnly = true)
    public List<NutritionPlanResponse> getPlanHistory(Long userId) {
        return planRepository.findByUserIdOrderByVersionDescIdDesc(userId).stream()
                .map(NutritionPlanResponse::of)
                .toList();
    }

    @Transactional(readOnly = true)
    public NutritionPlanResponse getPlan(Long userId, Long planId) {
        return planRepository.findByIdAndUserId(planId, userId)
                .map(NutritionPlanResponse::of)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No encontramos ese plan".formatted(planId)));
    }

    /** Prefers the latest measurement, keeping the legacy profile weight as fallback. */
    private BigDecimal resolveWeight(Long userId, UserProfile profile) {
        BigDecimal measured = profileService.currentWeightKg(userId);
        return measured != null ? measured : profile.getCurrentWeightKg();
    }

    private int resolveAge(CreatePlanProposalRequest request, UserProfile profile, LocalDate today) {
        if (request.birthDate() != null) {
            LocalDate birthDate = request.birthDate();
            if (birthDate.isAfter(today)) {
                throw new IllegalArgumentException("La fecha de nacimiento no puede estar en el futuro");
            }
            int age = Period.between(birthDate, today).getYears();
            if (age < UserProfile.MINIMUM_AGE) {
                throw new IllegalArgumentException(
                        "Debes tener al menos %d años".formatted(UserProfile.MINIMUM_AGE));
            }
            return age;
        }
        if (request.age() != null) {
            return request.age();
        }
        return profile.calculateAge(today);
    }
}
