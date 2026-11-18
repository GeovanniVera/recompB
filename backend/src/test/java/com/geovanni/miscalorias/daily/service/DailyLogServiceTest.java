package com.geovanni.miscalorias.daily.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.geovanni.miscalorias.catalog.domain.FoodItem;
import com.geovanni.miscalorias.catalog.domain.FoodPortion;
import com.geovanni.miscalorias.catalog.domain.FoodUnit;
import com.geovanni.miscalorias.catalog.domain.QuickPlate;
import com.geovanni.miscalorias.catalog.repository.FoodItemRepository;
import com.geovanni.miscalorias.catalog.repository.RecipeRepository;
import com.geovanni.miscalorias.catalog.service.CatalogService;
import com.geovanni.miscalorias.catalog.service.FoodUnitService;
import com.geovanni.miscalorias.catalog.service.RecipeService;
import com.geovanni.miscalorias.catalog.web.dto.FoodUnitResponse;
import com.geovanni.miscalorias.config.AppTimeProperties;
import com.geovanni.miscalorias.daily.domain.DailyLog;
import com.geovanni.miscalorias.daily.domain.MealEntry;
import com.geovanni.miscalorias.daily.repository.DailyLogRepository;
import com.geovanni.miscalorias.daily.repository.MealEntryRepository;
import com.geovanni.miscalorias.daily.web.dto.DailySummaryResponse;
import com.geovanni.miscalorias.daily.web.dto.OffPlanEntryRequest;
import com.geovanni.miscalorias.daily.web.dto.QuickPlateEntryRequest;
import com.geovanni.miscalorias.daily.web.dto.ScaleEntryRequest;
import com.geovanni.miscalorias.daily.web.dto.UpdateDailyLogRequest;
import com.geovanni.miscalorias.metabolic.MetabolicEquation;
import com.geovanni.miscalorias.metabolic.NutritionModality;
import com.geovanni.miscalorias.nutritionplan.domain.NutritionPlan;
import com.geovanni.miscalorias.nutritionplan.repository.NutritionPlanRepository;
import com.geovanni.miscalorias.profile.domain.Sex;
import com.geovanni.miscalorias.shared.web.ResourceNotFoundException;

/**
 * Reference plan: male 70 kg / 170 cm / 25 y, factor 1.48, recomp -10%.
 * GER 1643 · GET 2431 · target 2188 · 154 P / 267 C / 56 F, water 2450/2950.
 */
@ExtendWith(MockitoExtension.class)
class DailyLogServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long LOG_ID = 50L;
    private static final LocalDate DATE = LocalDate.of(2026, 11, 17);
    private static final ZoneId ZONE = ZoneId.of("America/Mexico_City");

    @Mock
    private DailyLogRepository logRepository;
    @Mock
    private MealEntryRepository entryRepository;
    @Mock
    private CatalogService catalogService;
    @Mock
    private NutritionPlanRepository planRepository;
    @Mock
    private FoodUnitService foodUnitService;
    @Mock
    private RecipeService recipeService;
    @Mock
    private FoodItemRepository foodItemRepository;
    @Mock
    private RecipeRepository recipeRepository;

    private DailyLogService service;
    private NutritionPlan plan;
    private DailyLog log;
    private List<MealEntry> store;

    @BeforeEach
    void setUp() {
        service = new DailyLogService(logRepository, entryRepository, catalogService, planRepository,
                new AppTimeProperties(null), foodUnitService, recipeService,
                foodItemRepository, recipeRepository);

        plan = planV1();
        log = new DailyLog(USER_ID, DATE);
        ReflectionTestUtils.setField(log, "id", LOG_ID);
        log.setPlan(plan);

        store = new ArrayList<>();

        lenient().when(logRepository.findByUserIdAndLogDate(USER_ID, DATE)).thenReturn(Optional.of(log));
        lenient().when(entryRepository.findByDailyLogIdOrderByIdAsc(LOG_ID))
                .thenAnswer(inv -> List.copyOf(store));
    }

    private NutritionPlan planV1() {
        NutritionPlan created = new NutritionPlan(USER_ID, NutritionModality.RECOMPOSITION,
                MetabolicEquation.MIFFLIN_ST_JEOR, Sex.MALE, 25,
                new BigDecimal("70.00"), new BigDecimal("170.00"),
                1643, new BigDecimal("1.4800"), 2431, new BigDecimal("-0.1000"),
                2188, 154, 56, 267, Map.<String, Object>of(), Map.<String, Object>of(), null);
        ReflectionTestUtils.setField(created, "id", 900L);
        created.activate(1, Instant.parse("2026-11-01T00:00:00Z"));
        return created;
    }

    // ---------- fixtures ----------

    private FoodItem chickenCooked() {
        FoodItem food = new FoodItem(null, "Pechuga/Fajitas Pollo 3B", "Cocido",
                new BigDecimal("165.00"), new BigDecimal("31.00"),
                new BigDecimal("0.00"), new BigDecimal("3.60"), "[100,150,200]");
        ReflectionTestUtils.setField(food, "id", 1L);
        return food;
    }

    private void stubEntrySave() {
        when(entryRepository.saveAndFlush(any(MealEntry.class))).thenAnswer(inv -> {
            MealEntry entry = inv.getArgument(0);
            if (entry.getId() == null) {
                ReflectionTestUtils.setField(entry, "id", (long) store.size() + 1);
                store.add(entry);
            }
            return entry;
        });
    }

    /** The legacy scale flow now delegates to addEntry and resolves the exact 'g' unit. */
    private void stubGramUnitForChicken() {
        when(foodUnitService.listUnits(1L)).thenReturn(List.of(
                new FoodUnitResponse(7L, 1L, "g", BigDecimal.ONE, true)));
        when(foodUnitService.requireUsableUnit(1L, 7L)).thenReturn(
                new FoodUnit(chickenCooked(), "g", BigDecimal.ONE, true));
        when(foodUnitService.calculatePortion(eq(1L), eq(7L), any(BigDecimal.class)))
                .thenAnswer(inv -> {
                    BigDecimal grams = inv.getArgument(2);
                    BigDecimal factor = grams.divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP);
                    return new FoodPortion(grams,
                            new BigDecimal("165.00").multiply(factor).setScale(0, RoundingMode.HALF_UP),
                            new BigDecimal("31.00").multiply(factor).setScale(2, RoundingMode.HALF_UP),
                            BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                            new BigDecimal("3.60").multiply(factor).setScale(2, RoundingMode.HALF_UP));
                });
    }

    private void stubDeleteLookup() {
        when(entryRepository.findByIdAndDailyLogId(anyLong(), eq(LOG_ID))).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return store.stream().filter(entry -> id.equals(entry.getId())).findFirst();
        });
    }

    private void stubDelete() {
        doAnswer(inv -> {
            MealEntry entry = inv.getArgument(0);
            store.removeIf(candidate -> candidate.getId().equals(entry.getId()));
            return null;
        }).when(entryRepository).delete(any(MealEntry.class));
    }

    private void stubLogSave() {
        lenient().when(logRepository.saveAndFlush(any(DailyLog.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private MealEntry entryOf(long kcal, String protein, boolean offPlan) {
        MealEntry entry = new MealEntry(log, null, "Test entry", null,
                BigDecimal.valueOf(kcal), new BigDecimal(protein),
                new BigDecimal("0.0"), new BigDecimal("0.0"), offPlan, "12:00");
        ReflectionTestUtils.setField(entry, "id", (long) store.size() + 100);
        return entry;
    }

    // ---------- reads ----------

    @Test
    void getDayDoesNotInsertWhenTheDayIsMissing() {
        LocalDate past = LocalDate.now(ZONE).minusDays(30);
        when(logRepository.findByUserIdAndLogDate(USER_ID, past)).thenReturn(Optional.empty());

        DailySummaryResponse summary = service.getDay(USER_ID, past);

        assertThat(summary.hasPlan()).isFalse();
        assertThat(summary.targets()).isNull();
        assertThat(summary.planVersion()).isNull();
        assertThat(summary.consumed().kcal()).isZero();
        verify(logRepository, never()).saveAndFlush(any(DailyLog.class));
        verify(planRepository, never()).findActiveByUserId(anyLong());
    }

    @Test
    void getDayProjectsTheActivePlanForTodayOrFutureWithoutWriting() {
        LocalDate future = LocalDate.now(ZONE).plusDays(3);
        when(logRepository.findByUserIdAndLogDate(USER_ID, future)).thenReturn(Optional.empty());
        when(planRepository.findActiveByUserId(USER_ID)).thenReturn(Optional.of(plan));

        DailySummaryResponse summary = service.getDay(USER_ID, future);

        assertThat(summary.hasPlan()).isTrue();
        assertThat(summary.planVersion()).isEqualTo(1);
        assertThat(summary.targets().targetKcal()).isEqualTo(2188);
        assertThat(summary.waterTargetMl()).isEqualTo(2950L);
        verify(logRepository, never()).saveAndFlush(any(DailyLog.class));
    }

    @Test
    void aPersistedDayWithoutPlanKeepsConsumptionButReportsNoTargets() {
        store.add(entryOf(300, "20.0", false));
        log.setPlan(null);

        DailySummaryResponse summary = service.getDay(USER_ID, DATE);

        assertThat(summary.hasPlan()).isFalse();
        assertThat(summary.targets()).isNull();
        assertThat(summary.remaining()).isNull();
        assertThat(summary.waterTargetMl()).isZero();
        assertThat(summary.consumed().kcal()).isEqualTo(300L);
        assertThat(summary.entries()).hasSize(1);
    }

    @Test
    void cleanEatingPctIsHundredWhenNothingLogged() {
        DailySummaryResponse summary = service.getDay(USER_ID, DATE);

        assertThat(summary.consumed().kcal()).isZero();
        assertThat(summary.cleanEatingPct()).isEqualTo(100);
        assertThat(summary.inGreenMargin()).isFalse();
    }

    // ---------- writes ----------

    @Test
    void scaleEntryComputesProportionallyToGrams() {
        stubEntrySave();
        stubGramUnitForChicken();
        when(catalogService.requireVisibleFood(1L, USER_ID)).thenReturn(chickenCooked());

        DailySummaryResponse summary = service.addScaleEntry(USER_ID, DATE,
                new ScaleEntryRequest(1L, new BigDecimal("150"), "13:05"));

        assertThat(summary.entries()).hasSize(1);
        var entry = summary.entries().getFirst();
        assertThat(entry.entryName()).isEqualTo("Pechuga/Fajitas Pollo 3B (Cocido)");
        assertThat(entry.kcal()).isEqualTo(248L);
        assertThat(entry.protein()).isEqualByComparingTo("46.5");
        assertThat(entry.carbs()).isEqualByComparingTo("0.0");
        assertThat(entry.fat()).isEqualByComparingTo("5.4");
        assertThat(entry.isOffPlan()).isFalse();
        assertThat(entry.loggedTime()).isEqualTo("13:05");

        assertThat(summary.consumed().kcal()).isEqualTo(248L);
        assertThat(summary.remaining().kcal()).isEqualTo(1940L);
        assertThat(summary.cleanEatingPct()).isEqualTo(100);
        assertThat(summary.planVersion()).isEqualTo(1);
    }

    @Test
    void creatingANewDayLinksTheCurrentActivePlan() {
        LocalDate future = LocalDate.now(ZONE).plusDays(1);
        when(logRepository.findByUserIdAndLogDate(USER_ID, future)).thenReturn(Optional.empty());
        when(planRepository.findActiveByUserId(USER_ID)).thenReturn(Optional.of(plan));
        stubLogSave();
        stubEntrySave();

        DailySummaryResponse summary = service.addOffPlanEntry(USER_ID, future,
                new OffPlanEntryRequest("Snack", 100, "10:00"));

        assertThat(summary.planVersion()).isEqualTo(1);
        assertThat(summary.hasPlan()).isTrue();
    }

    @Test
    void quickPlateEntryUsesPlateTotals() {
        stubEntrySave();
        QuickPlate plate = new QuickPlate(null, "Desayuno Base", "60 g avena + 2 huevos + 1 tortilla",
                new BigDecimal("728.00"), new BigDecimal("37.82"),
                new BigDecimal("87.22"), new BigDecimal("25.10"));
        ReflectionTestUtils.setField(plate, "id", 9L);
        when(catalogService.requireVisiblePlate(9L, USER_ID)).thenReturn(plate);

        DailySummaryResponse summary = service.addQuickPlateEntry(USER_ID, DATE,
                new QuickPlateEntryRequest(9L, "08:30"));

        assertThat(summary.entries()).hasSize(1);
        assertThat(summary.consumed().kcal()).isEqualTo(728L);
        assertThat(summary.consumed().protein()).isEqualByComparingTo("37.8");
        assertThat(summary.entries().getFirst().grams()).isNull();
        assertThat(summary.entries().getFirst().loggedTime()).isEqualTo("08:30");
    }

    @Test
    void offPlanEntryReducesCleanEatingPct() {
        stubEntrySave();
        stubGramUnitForChicken();
        when(catalogService.requireVisibleFood(1L, USER_ID)).thenReturn(chickenCooked());
        service.addScaleEntry(USER_ID, DATE, new ScaleEntryRequest(1L, new BigDecimal("150"), "13:05"));

        DailySummaryResponse summary = service.addOffPlanEntry(USER_ID, DATE,
                new OffPlanEntryRequest("Tacos al pastor", 200, "21:00"));

        assertThat(summary.consumed().kcal()).isEqualTo(448L);
        assertThat(summary.cleanEatingPct()).isEqualTo(55);
        assertThat(summary.entries()).hasSize(2);
        var offPlan = summary.entries().get(1);
        assertThat(offPlan.isOffPlan()).isTrue();
        assertThat(offPlan.protein()).isEqualByComparingTo("0.0");
    }

    @Test
    void missingToTmbNeverGoesBelowZero() {
        stubEntrySave();

        DailySummaryResponse light = service.addOffPlanEntry(USER_ID, DATE,
                new OffPlanEntryRequest("Snack", 500, "10:00"));
        assertThat(light.missingToTmb()).isEqualTo(1143L);

        DailySummaryResponse heavy = service.addOffPlanEntry(USER_ID, DATE,
                new OffPlanEntryRequest("Banquete", 2000, "20:00"));
        assertThat(heavy.consumed().kcal()).isEqualTo(2500L);
        assertThat(heavy.missingToTmb()).isZero();
    }

    @Test
    void inGreenMarginRequiresCaloriesAndProtein() {
        store.add(entryOf(2188, "154.0", false));
        assertThat(service.getDay(USER_ID, DATE).inGreenMargin()).isTrue();

        store.clear();
        store.add(entryOf(2188, "130.0", false));
        assertThat(service.getDay(USER_ID, DATE).inGreenMargin()).isFalse();

        store.clear();
        store.add(entryOf(1900, "154.0", false));
        assertThat(service.getDay(USER_ID, DATE).inGreenMargin()).isFalse();

        store.clear();
        store.add(entryOf(2400, "154.0", false));
        assertThat(service.getDay(USER_ID, DATE).inGreenMargin()).isFalse();
    }

    @Test
    void waterTargetDependsOnGymFlagAndAddsUp() {
        stubLogSave();

        DailySummaryResponse rest = service.updateDay(USER_ID, DATE,
                new UpdateDailyLogRequest(null, null, false));
        assertThat(rest.isGymDay()).isFalse();
        assertThat(rest.waterTargetMl()).isEqualTo(2450L);

        DailySummaryResponse gym = service.updateDay(USER_ID, DATE,
                new UpdateDailyLogRequest(null, null, true));
        assertThat(gym.isGymDay()).isTrue();
        assertThat(gym.waterTargetMl()).isEqualTo(2950L);

        service.updateDay(USER_ID, DATE, new UpdateDailyLogRequest(null, 250, null));
        DailySummaryResponse twoGlasses = service.updateDay(USER_ID, DATE,
                new UpdateDailyLogRequest(null, 250, null));
        assertThat(twoGlasses.waterMl()).isEqualTo(500);

        DailySummaryResponse absolute = service.updateDay(USER_ID, DATE,
                new UpdateDailyLogRequest(1200, null, null));
        assertThat(absolute.waterMl()).isEqualTo(1200);
    }

    @Test
    void waterNeverGoesNegative() {
        stubLogSave();
        service.updateDay(USER_ID, DATE, new UpdateDailyLogRequest(null, 250, null));

        DailySummaryResponse summary = service.updateDay(USER_ID, DATE,
                new UpdateDailyLogRequest(null, -1000, null));

        assertThat(summary.waterMl()).isZero();
    }

    @Test
    void deletingAnEntryRecomputesTheDay() {
        stubEntrySave();
        stubGramUnitForChicken();
        stubDeleteLookup();
        stubDelete();
        when(catalogService.requireVisibleFood(1L, USER_ID)).thenReturn(chickenCooked());
        service.addScaleEntry(USER_ID, DATE, new ScaleEntryRequest(1L, new BigDecimal("150"), "13:05"));

        DailySummaryResponse summary = service.deleteEntry(USER_ID, DATE, 1L);

        assertThat(summary.entries()).isEmpty();
        assertThat(summary.consumed().kcal()).isZero();
    }

    @Test
    void deletingSomeoneElsesEntryFailsAsNotFound() {
        stubDeleteLookup();

        assertThatThrownBy(() -> service.deleteEntry(USER_ID, DATE, 999L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("No encontramos esa entrada");
    }
}
