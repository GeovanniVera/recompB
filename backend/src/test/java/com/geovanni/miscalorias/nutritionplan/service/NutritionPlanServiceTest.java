package com.geovanni.miscalorias.nutritionplan.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.geovanni.miscalorias.auth.domain.AppUser;
import com.geovanni.miscalorias.auth.repository.AppUserRepository;
import com.geovanni.miscalorias.config.AppTimeProperties;
import com.geovanni.miscalorias.metabolic.MetabolicCalculationService;
import com.geovanni.miscalorias.metabolic.MetabolicProperties;
import com.geovanni.miscalorias.nutritionplan.domain.NutritionPlan;
import com.geovanni.miscalorias.nutritionplan.domain.PlanStatus;
import com.geovanni.miscalorias.nutritionplan.repository.NutritionPlanRepository;
import com.geovanni.miscalorias.nutritionplan.web.dto.CreatePlanProposalRequest;
import com.geovanni.miscalorias.nutritionplan.web.dto.NutritionPlanResponse;
import com.geovanni.miscalorias.profile.domain.Sex;
import com.geovanni.miscalorias.profile.domain.UserProfile;
import com.geovanni.miscalorias.profile.repository.ActivityProfileRepository;
import com.geovanni.miscalorias.profile.repository.UserProfileRepository;
import com.geovanni.miscalorias.profile.service.ProfileService;
import com.geovanni.miscalorias.shared.web.ApiException;

@ExtendWith(MockitoExtension.class)
class NutritionPlanServiceTest {

    private static final Long USER_ID = 1L;
    private static final ZoneId ZONE = ZoneId.of("America/Mexico_City");
    private static final Instant NOW = Instant.parse("2026-11-17T12:00:00Z");

    @Mock
    private NutritionPlanRepository planRepository;
    @Mock
    private AppUserRepository appUserRepository;
    @Mock
    private UserProfileRepository profileRepository;
    @Mock
    private ActivityProfileRepository activityProfileRepository;
    @Mock
    private ProfileService profileService;

    private NutritionPlanService service;
    private final List<NutritionPlan> store = new ArrayList<>();
    private final AtomicLong ids = new AtomicLong(1);

    @BeforeEach
    void setUp() {
        MetabolicProperties properties = new MetabolicProperties();
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new NutritionPlanService(planRepository, appUserRepository, profileRepository,
                activityProfileRepository, profileService, new MetabolicCalculationService(properties),
                new AppTimeProperties(null), clock);

        AppUser user = new AppUser("plan-test@example.com", "Plan Test", null);
        ReflectionTestUtils.setField(user, "id", USER_ID);
        UserProfile profile = new UserProfile(user, Sex.MALE, 25,
                new BigDecimal("170.00"), new BigDecimal("70.00"), 4,
                new BigDecimal("1.48"), new BigDecimal("0.12"),
                new BigDecimal("2.00"), new BigDecimal("0.80"));
        ReflectionTestUtils.setField(profile, "id", 10L);

        lenient().when(appUserRepository.findByIdForUpdate(USER_ID)).thenReturn(Optional.of(user));
        lenient().when(profileRepository.findByUserId(USER_ID)).thenReturn(Optional.of(profile));
        lenient().when(profileRepository.saveAndFlush(any(UserProfile.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(activityProfileRepository
                .findFirstByUserIdAndValidToIsNullOrderByValidFromDesc(USER_ID))
                .thenReturn(Optional.empty());

        lenient().when(planRepository.saveAndFlush(any(NutritionPlan.class))).thenAnswer(inv -> {
            NutritionPlan plan = inv.getArgument(0);
            if (plan.getId() == null) {
                ReflectionTestUtils.setField(plan, "id", ids.getAndIncrement());
                store.add(plan);
            }
            return plan;
        });
        lenient().when(planRepository.findByIdAndUserId(anyLong(), eq(USER_ID))).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return store.stream()
                    .filter(plan -> Objects.equals(plan.getId(), id) && Objects.equals(plan.getUserId(), USER_ID))
                    .findFirst();
        });
        lenient().when(planRepository.findActiveByUserId(USER_ID)).thenAnswer(inv ->
                store.stream().filter(NutritionPlan::isActive).findFirst());
        lenient().when(planRepository.findMaxVersionByUserId(USER_ID)).thenAnswer(inv ->
                store.stream().map(NutritionPlan::getVersion).filter(Objects::nonNull)
                        .max(Integer::compare).orElse(null));
        lenient().when(planRepository.findByUserIdOrderByVersionDescIdDesc(USER_ID)).thenAnswer(inv ->
                store.stream()
                        .filter(plan -> Objects.equals(plan.getUserId(), USER_ID))
                        .sorted(Comparator
                                .comparing(NutritionPlan::getVersion,
                                        Comparator.nullsLast(Comparator.reverseOrder()))
                                .thenComparing(NutritionPlan::getId, Comparator.reverseOrder()))
                        .toList());
    }

    private CreatePlanProposalRequest emptyRequest() {
        return new CreatePlanProposalRequest(null, null, null, null, null, null, null,
                null, null, null, null, null, null);
    }

    @Test
    void createProposalKeepsThePlanInDraftWithTheEngineOutput() {
        NutritionPlanResponse proposal = service.createProposal(USER_ID, emptyRequest());

        assertThat(proposal.status()).isEqualTo(PlanStatus.DRAFT);
        assertThat(proposal.version()).isNull();
        assertThat(proposal.targetKcal()).isEqualTo(2188);
        assertThat(proposal.proteinG()).isEqualTo(154);
        assertThat(proposal.fatG()).isEqualTo(56);
        assertThat(proposal.carbsG()).isEqualTo(267);
        assertThat(proposal.warnings()).isEmpty();
        assertThat(proposal.activitySnapshot()).containsEntry("dailyActivityLevel", "LEGACY");
    }

    @Test
    void confirmingTheFirstProposalActivatesVersionOne() {
        NutritionPlanResponse proposal = service.createProposal(USER_ID, emptyRequest());

        NutritionPlanResponse confirmed = service.confirmProposal(USER_ID, proposal.id(), "initial plan");

        assertThat(confirmed.status()).isEqualTo(PlanStatus.ACTIVE);
        assertThat(confirmed.version()).isEqualTo(1);
        assertThat(confirmed.validFrom()).isEqualTo(NOW);
        assertThat(confirmed.validTo()).isNull();
        assertThat(confirmed.changeReason()).isEqualTo("initial plan");
    }

    @Test
    void confirmingASecondProposalSupersedesTheFirstAndKeepsItsFrozenMacros() {
        NutritionPlanResponse v1 = confirm(service.createProposal(USER_ID, emptyRequest()));
        int v1Target = v1.targetKcal();
        int v1Protein = v1.proteinG();
        int v1Fat = v1.fatG();
        int v1Carbs = v1.carbsG();

        NutritionPlanResponse v2 = confirm(service.createProposal(USER_ID, emptyRequest()));

        assertThat(v2.status()).isEqualTo(PlanStatus.ACTIVE);
        assertThat(v2.version()).isEqualTo(2);

        NutritionPlanResponse reloadedV1 = service.getPlan(USER_ID, v1.id());
        assertThat(reloadedV1.status()).isEqualTo(PlanStatus.SUPERSEDED);
        assertThat(reloadedV1.validTo()).isEqualTo(NOW);
        assertThat(reloadedV1.targetKcal()).isEqualTo(v1Target);
        assertThat(reloadedV1.proteinG()).isEqualTo(v1Protein);
        assertThat(reloadedV1.fatG()).isEqualTo(v1Fat);
        assertThat(reloadedV1.carbsG()).isEqualTo(v1Carbs);

        assertThat(service.getActivePlan(USER_ID).id()).isEqualTo(v2.id());
    }

    @Test
    void rejectingAProposalCancelsItWithoutTouchingTheActivePlan() {
        NutritionPlanResponse v1 = confirm(service.createProposal(USER_ID, emptyRequest()));
        NutritionPlanResponse proposal = service.createProposal(USER_ID, emptyRequest());

        NutritionPlanResponse rejected = service.rejectProposal(USER_ID, proposal.id());

        assertThat(rejected.status()).isEqualTo(PlanStatus.CANCELLED);
        assertThat(rejected.version()).isNull();

        NutritionPlanResponse active = service.getActivePlan(USER_ID);
        assertThat(active.id()).isEqualTo(v1.id());
        assertThat(active.status()).isEqualTo(PlanStatus.ACTIVE);

        assertThat(service.getPlanHistory(USER_ID))
                .extracting(NutritionPlanResponse::status)
                .containsExactly(PlanStatus.ACTIVE, PlanStatus.CANCELLED);
    }

    @Test
    void confirmingANonDraftProposalFailsWithConflict() {
        NutritionPlanResponse v1 = confirm(service.createProposal(USER_ID, emptyRequest()));

        assertThatThrownBy(() -> service.confirmProposal(USER_ID, v1.id(), null))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void rejectingAnActivePlanFailsWithConflict() {
        NutritionPlanResponse v1 = confirm(service.createProposal(USER_ID, emptyRequest()));

        assertThatThrownBy(() -> service.rejectProposal(USER_ID, v1.id()))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void createProposalRejectsAnUnderageBirthDate() {
        CreatePlanProposalRequest request = new CreatePlanProposalRequest(null, null, null, null,
                LocalDate.now(ZONE).minusYears(16), null, null, null, null, null, null, null, null);

        assertThatThrownBy(() -> service.createProposal(USER_ID, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("al menos 18");
    }

    private NutritionPlanResponse confirm(NutritionPlanResponse proposal) {
        return service.confirmProposal(USER_ID, proposal.id(), null);
    }
}
