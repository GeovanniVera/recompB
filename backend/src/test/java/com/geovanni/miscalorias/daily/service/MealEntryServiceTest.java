package com.geovanni.miscalorias.daily.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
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
import com.geovanni.miscalorias.catalog.domain.Recipe;
import com.geovanni.miscalorias.catalog.domain.RecipeStatus;
import com.geovanni.miscalorias.catalog.repository.FoodItemRepository;
import com.geovanni.miscalorias.catalog.repository.RecipeRepository;
import com.geovanni.miscalorias.catalog.service.CatalogService;
import com.geovanni.miscalorias.catalog.service.FoodUnitService;
import com.geovanni.miscalorias.catalog.service.RecipeService;
import com.geovanni.miscalorias.catalog.web.dto.MacroBreakdown;
import com.geovanni.miscalorias.catalog.web.dto.RecipeDetailResponse;
import com.geovanni.miscalorias.config.AppTimeProperties;
import com.geovanni.miscalorias.daily.domain.DailyLog;
import com.geovanni.miscalorias.daily.domain.EntrySourceType;
import com.geovanni.miscalorias.daily.domain.MealEntry;
import com.geovanni.miscalorias.daily.domain.MealType;
import com.geovanni.miscalorias.daily.repository.DailyLogRepository;
import com.geovanni.miscalorias.daily.repository.MealEntryRepository;
import com.geovanni.miscalorias.daily.web.dto.CreateMealEntryRequest;
import com.geovanni.miscalorias.daily.web.dto.DailySummaryResponse;
import com.geovanni.miscalorias.daily.web.dto.OffPlanEntryRequest;
import com.geovanni.miscalorias.daily.web.dto.UpdateMealEntryRequest;
import com.geovanni.miscalorias.nutritionplan.repository.NutritionPlanRepository;

/** Focused coverage for the V11 structured entry write and edit paths. */
@ExtendWith(MockitoExtension.class)
class MealEntryServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long LOG_ID = 50L;
    private static final LocalDate DATE = LocalDate.of(2026, 11, 18);
    private static final ZoneId ZONE = ZoneId.of("America/Mexico_City");
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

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
    private List<MealEntry> store;

    @BeforeEach
    void setUp() {
        service = new DailyLogService(logRepository, entryRepository, catalogService, planRepository,
                new AppTimeProperties("America/Mexico_City"), foodUnitService, recipeService,
                foodItemRepository, recipeRepository);

        DailyLog log = new DailyLog(USER_ID, DATE);
        ReflectionTestUtils.setField(log, "id", LOG_ID);
        store = new ArrayList<>();

        lenient().when(logRepository.findByUserIdAndLogDate(USER_ID, DATE)).thenReturn(Optional.of(log));
        lenient().when(entryRepository.findByDailyLogIdOrderByIdAsc(LOG_ID))
                .thenAnswer(inv -> List.copyOf(store));
        lenient().when(entryRepository.saveAndFlush(any(MealEntry.class))).thenAnswer(inv -> {
            MealEntry entry = inv.getArgument(0);
            if (entry.getId() == null) {
                ReflectionTestUtils.setField(entry, "id", (long) store.size() + 1);
                store.add(entry);
            }
            return entry;
        });
        lenient().when(entryRepository.findByIdAndDailyLogId(anyLong(), eq(LOG_ID))).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return store.stream().filter(entry -> id.equals(entry.getId())).findFirst();
        });
    }

    // ---------- fixtures ----------

    private static FoodItem food(String kcal, String protein, String carbs, String fat) {
        FoodItem item = new FoodItem(null, "Avena", "Cocida", new BigDecimal(kcal),
                new BigDecimal(protein), new BigDecimal(carbs), new BigDecimal(fat), null);
        ReflectionTestUtils.setField(item, "id", 1L);
        return item;
    }

    private static FoodUnit customUnit(FoodItem item) {
        FoodUnit unit = new FoodUnit(item, "taza", new BigDecimal("40.000"), false);
        ReflectionTestUtils.setField(unit, "id", 7L);
        return unit;
    }

    private static Recipe activeRecipe() {
        Recipe recipe = new Recipe(USER_ID, "Arroz con pollo", null, 4,
                new BigDecimal("1000.00"), new BigDecimal("1000.00"), RecipeStatus.ACTIVE);
        ReflectionTestUtils.setField(recipe, "id", 9L);
        return recipe;
    }

    private static RecipeDetailResponse detail(MacroBreakdown totals) {
        return new RecipeDetailResponse(9L, "Arroz con pollo", null, 4,
                new BigDecimal("1000.00"), new BigDecimal("1000.00"), RecipeStatus.ACTIVE,
                Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-01-01T00:00:00Z"),
                totals, null, null, List.of(), null);
    }

    private static MacroBreakdown totals() {
        return new MacroBreakdown(new BigDecimal("800"), new BigDecimal("60.00"),
                new BigDecimal("100.00"), new BigDecimal("20.00"));
    }

    private static CreateMealEntryRequest foodRequest(BigDecimal quantity, LocalTime time) {
        return new CreateMealEntryRequest(EntrySourceType.FOOD, 1L, 7L, quantity,
                null, null, null, null, null, null, null, null, MealType.BREAKFAST, time);
    }

    private static CreateMealEntryRequest offPlanRequest(String name, int kcal, LocalTime time) {
        return new CreateMealEntryRequest(EntrySourceType.OFF_PLAN, null, null, null,
                null, null, null, name, BigDecimal.valueOf(kcal), null, null, null, null, time);
    }

    private void stubFoodAdd(FoodItem item, BigDecimal quantity, FoodPortion portion) {
        when(catalogService.requireVisibleFood(1L, USER_ID)).thenReturn(item);
        when(foodUnitService.requireUsableUnit(1L, 7L)).thenReturn(customUnit(item));
        when(foodUnitService.calculatePortion(1L, 7L, quantity)).thenReturn(portion);
    }

    private void stubRecipeLookup(MacroBreakdown totals) {
        when(recipeRepository.findByIdAndUserId(9L, USER_ID)).thenReturn(Optional.of(activeRecipe()));
        when(recipeService.getRecipeDetail(USER_ID, 9L)).thenReturn(detail(totals));
    }

    // ---------- structured writes ----------

    @Test
    void foodEntryFreezesCustomUnitAndAllMacros() {
        FoodItem item = food("389.00", "16.90", "66.30", "6.90");
        stubFoodAdd(item, new BigDecimal("2"), new FoodPortion(new BigDecimal("80.000"),
                new BigDecimal("311"), new BigDecimal("13.52"),
                new BigDecimal("53.04"), new BigDecimal("5.52")));

        DailySummaryResponse summary = service.addEntry(USER_ID, DATE,
                foodRequest(new BigDecimal("2"), LocalTime.of(8, 30)));

        assertThat(store).hasSize(1);
        MealEntry entry = store.getFirst();
        assertThat(entry.getEntryName()).isEqualTo("Avena (Cocida)");
        assertThat(entry.getUnitLabel()).isEqualTo("taza");
        assertThat(entry.getUnitId()).isEqualTo(7L);
        assertThat(entry.getQuantity()).isEqualByComparingTo("2");
        assertThat(entry.getGramsEquivalent()).isEqualByComparingTo("80.000");
        assertThat(entry.getKcal()).isEqualByComparingTo("311");
        assertThat(entry.getProtein()).isEqualByComparingTo("13.52");
        assertThat(entry.getCarbs()).isEqualByComparingTo("53.04");
        assertThat(entry.getFat()).isEqualByComparingTo("5.52");
        assertThat(entry.getMealType()).isEqualTo(MealType.BREAKFAST);
        assertThat(entry.getSourceType()).isEqualTo(EntrySourceType.FOOD);
        assertThat(entry.getLoggedTime()).isEqualTo("08:30");
        assertThat(summary.entries()).hasSize(1);
        assertThat(summary.entries().getFirst().kcal()).isEqualTo(311L);
        assertThat(summary.entries().getFirst().unitLabel()).isEqualTo("taza");
    }

    @Test
    void recipeEntryByPortionScalesMacrosAndUsesPortionLabel() {
        MacroBreakdown totals = totals();
        stubRecipeLookup(totals);
        when(recipeService.perPortion(totals, 4)).thenReturn(
                new MacroBreakdown(new BigDecimal("200"), new BigDecimal("15.00"),
                        new BigDecimal("25.00"), new BigDecimal("5.00")));

        DailySummaryResponse summary = service.addEntry(USER_ID, DATE,
                new CreateMealEntryRequest(EntrySourceType.RECIPE, null, null, null,
                        9L, 2, null, null, null, null, null, null, null, LocalTime.of(13, 0)));

        MealEntry entry = store.getFirst();
        assertThat(entry.getEntryName()).isEqualTo("Arroz con pollo");
        assertThat(entry.getUnitLabel()).isEqualTo("porción");
        assertThat(entry.getQuantity()).isEqualByComparingTo("2");
        assertThat(entry.getGramsEquivalent()).isEqualByComparingTo("500.000");
        assertThat(entry.getKcal()).isEqualByComparingTo("400");
        assertThat(entry.getProtein()).isEqualByComparingTo("30.00");
        assertThat(entry.getCarbs()).isEqualByComparingTo("50.00");
        assertThat(entry.getFat()).isEqualByComparingTo("10.00");
        assertThat(entry.getRecipeId()).isEqualTo(9L);
        assertThat(summary.entries().getFirst().kcal()).isEqualTo(400L);
    }

    @Test
    void recipeEntryByCookedGramsUsesGramLabel() {
        MacroBreakdown totals = totals();
        stubRecipeLookup(totals);
        when(recipeService.forConsumedGrams(totals, new BigDecimal("250"), new BigDecimal("1000.00")))
                .thenReturn(new MacroBreakdown(new BigDecimal("200"), new BigDecimal("15.00"),
                        new BigDecimal("25.00"), new BigDecimal("5.00")));

        service.addEntry(USER_ID, DATE,
                new CreateMealEntryRequest(EntrySourceType.RECIPE, null, null, null,
                        9L, null, new BigDecimal("250"), null, null, null, null, null,
                        null, LocalTime.of(20, 0)));

        MealEntry entry = store.getFirst();
        assertThat(entry.getUnitLabel()).isEqualTo("g");
        assertThat(entry.getQuantity()).isEqualByComparingTo("250");
        assertThat(entry.getGramsEquivalent()).isEqualByComparingTo("250");
        assertThat(entry.getKcal()).isEqualByComparingTo("200");
        assertThat(entry.getProtein()).isEqualByComparingTo("15.00");
    }

    // ---------- edit path ----------

    @Test
    void editingFoodQuantityAndMealTypeRecalculatesFromLiveUnit() {
        FoodItem item = food("389.00", "16.90", "66.30", "6.90");
        stubFoodAdd(item, new BigDecimal("2"), new FoodPortion(new BigDecimal("80.000"),
                new BigDecimal("311"), new BigDecimal("13.52"),
                new BigDecimal("53.04"), new BigDecimal("5.52")));
        service.addEntry(USER_ID, DATE, foodRequest(new BigDecimal("2"), LocalTime.of(8, 30)));
        MealEntry entry = store.getFirst();

        when(foodItemRepository.findById(1L)).thenReturn(Optional.of(item));
        when(foodUnitService.calculatePortion(1L, 7L, new BigDecimal("3")))
                .thenReturn(new FoodPortion(new BigDecimal("120.000"), new BigDecimal("467"),
                        new BigDecimal("20.28"), new BigDecimal("79.56"), new BigDecimal("8.28")));

        DailySummaryResponse summary = service.updateEntry(USER_ID, DATE, entry.getId(),
                new UpdateMealEntryRequest(MealType.LUNCH, LocalTime.of(14, 15), new BigDecimal("3")));

        assertThat(entry.getMealType()).isEqualTo(MealType.LUNCH);
        assertThat(entry.getLoggedTime()).isEqualTo("14:15");
        assertThat(entry.getLoggedAt()).isEqualTo(LocalTime.of(14, 15));
        assertThat(entry.getQuantity()).isEqualByComparingTo("3");
        assertThat(entry.getGramsEquivalent()).isEqualByComparingTo("120.000");
        assertThat(entry.getKcal()).isEqualByComparingTo("467");
        assertThat(entry.getEntryName()).isEqualTo("Avena (Cocida)");
        assertThat(summary.entries().getFirst().kcal()).isEqualTo(467L);
    }

    @Test
    void editingOffPlanQuantityKeepsFrozenMacros() {
        service.addEntry(USER_ID, DATE, offPlanRequest("Tacos al pastor", 200, LocalTime.of(21, 0)));
        MealEntry entry = store.getFirst();

        service.updateEntry(USER_ID, DATE, entry.getId(),
                new UpdateMealEntryRequest(MealType.SNACK, null, new BigDecimal("2")));

        assertThat(entry.getMealType()).isEqualTo(MealType.SNACK);
        assertThat(entry.getQuantity()).isEqualByComparingTo("2");
        assertThat(entry.getKcal()).isEqualByComparingTo("200");
        assertThat(entry.getProtein()).isEqualByComparingTo("0.0");
        assertThat(entry.getLoggedTime()).isEqualTo("21:00");
    }

    // ---------- RN-009 immutability on read ----------

    @Test
    void changingTheCatalogFoodAfterLoggingDoesNotRewriteTheEntry() {
        FoodItem item = food("389.00", "16.90", "66.30", "6.90");
        stubFoodAdd(item, new BigDecimal("2"), new FoodPortion(new BigDecimal("80.000"),
                new BigDecimal("311"), new BigDecimal("13.52"),
                new BigDecimal("53.04"), new BigDecimal("5.52")));
        service.addEntry(USER_ID, DATE, foodRequest(new BigDecimal("2"), LocalTime.of(8, 30)));

        item.setKcalPer100g(new BigDecimal("999.00"));
        item.setName("Avena modificada");

        DailySummaryResponse reloaded = service.getDay(USER_ID, DATE);
        assertThat(reloaded.entries()).hasSize(1);
        assertThat(reloaded.entries().getFirst().kcal()).isEqualTo(311L);
        assertThat(reloaded.entries().getFirst().entryName()).isEqualTo("Avena (Cocida)");
        assertThat(reloaded.consumed().kcal()).isEqualTo(311L);
    }

    @Test
    void archivingTheRecipeAfterLoggingDoesNotRewriteTheEntry() {
        MacroBreakdown totals = totals();
        Recipe recipe = activeRecipe();
        when(recipeRepository.findByIdAndUserId(9L, USER_ID)).thenReturn(Optional.of(recipe));
        when(recipeService.getRecipeDetail(USER_ID, 9L)).thenReturn(detail(totals));
        when(recipeService.perPortion(totals, 4)).thenReturn(
                new MacroBreakdown(new BigDecimal("200"), new BigDecimal("15.00"),
                        new BigDecimal("25.00"), new BigDecimal("5.00")));
        service.addEntry(USER_ID, DATE,
                new CreateMealEntryRequest(EntrySourceType.RECIPE, null, null, null,
                        9L, 1, null, null, null, null, null, null, null, LocalTime.of(13, 0)));

        recipe.setStatus(RecipeStatus.ARCHIVED);

        DailySummaryResponse reloaded = service.getDay(USER_ID, DATE);
        assertThat(reloaded.entries()).hasSize(1);
        assertThat(reloaded.entries().getFirst().kcal()).isEqualTo(200L);
        assertThat(reloaded.entries().getFirst().entryName()).isEqualTo("Arroz con pollo");
    }

    // ---------- timezone defaults ----------

    @Test
    void missingLoggedAtDefaultsToTheConfiguredZoneAndKeepsLegacyTimeInSync() {
        LocalTime before = LocalTime.now(ZONE).minusSeconds(3);

        service.addEntry(USER_ID, DATE, offPlanRequest("Snack", 100, null));

        LocalTime after = LocalTime.now(ZONE).plusSeconds(3);
        MealEntry entry = store.getFirst();
        assertThat(entry.getLoggedAt()).isNotNull().isBetween(before, after);
        assertThat(entry.getLoggedTime()).matches("^([01]\\d|2[0-3]):[0-5]\\d$");
        assertThat(entry.getLoggedTime()).isEqualTo(entry.getLoggedAt().format(HH_MM));
    }

    @Test
    void blankLegacyTimeAlsoResolvesToTheConfiguredZone() {
        LocalTime before = LocalTime.now(ZONE).minusSeconds(3);

        service.addOffPlanEntry(USER_ID, DATE, new OffPlanEntryRequest("Snack manual", 90, "   "));

        LocalTime after = LocalTime.now(ZONE).plusSeconds(3);
        MealEntry entry = store.getFirst();
        assertThat(entry.getLoggedAt()).isNotNull().isBetween(before, after);
        assertThat(entry.getLoggedTime()).matches("^([01]\\d|2[0-3]):[0-5]\\d$");
    }
}
