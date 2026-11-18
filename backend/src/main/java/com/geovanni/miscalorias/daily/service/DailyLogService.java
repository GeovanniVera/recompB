package com.geovanni.miscalorias.daily.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.geovanni.miscalorias.catalog.domain.FoodItem;
import com.geovanni.miscalorias.catalog.domain.FoodPortion;
import com.geovanni.miscalorias.catalog.domain.FoodUnit;
import com.geovanni.miscalorias.catalog.domain.QuickPlate;
import com.geovanni.miscalorias.catalog.domain.Recipe;
import com.geovanni.miscalorias.catalog.domain.RecipeStatus;
import com.geovanni.miscalorias.catalog.repository.FoodItemRepository;
import com.geovanni.miscalorias.catalog.repository.RecipeRepository;
import com.geovanni.miscalorias.catalog.service.CatalogService;
import com.geovanni.miscalorias.catalog.service.FoodUnitService;
import com.geovanni.miscalorias.catalog.service.RecipeService;
import com.geovanni.miscalorias.catalog.web.dto.FoodUnitResponse;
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
import com.geovanni.miscalorias.daily.web.dto.MacroTotals;
import com.geovanni.miscalorias.daily.web.dto.MealEntryResponse;
import com.geovanni.miscalorias.daily.web.dto.OffPlanEntryRequest;
import com.geovanni.miscalorias.daily.web.dto.QuickPlateEntryRequest;
import com.geovanni.miscalorias.daily.web.dto.ScaleEntryRequest;
import com.geovanni.miscalorias.daily.web.dto.UpdateDailyLogRequest;
import com.geovanni.miscalorias.daily.web.dto.UpdateMealEntryRequest;
import com.geovanni.miscalorias.nutritionplan.domain.NutritionPlan;
import com.geovanni.miscalorias.nutritionplan.repository.NutritionPlanRepository;
import com.geovanni.miscalorias.nutritionplan.service.PlanTargetMapper;
import com.geovanni.miscalorias.profile.web.dto.TargetResponse;
import com.geovanni.miscalorias.shared.web.ApiException;
import com.geovanni.miscalorias.shared.web.ResourceNotFoundException;

/**
 * Daily food log. Every public method returns the full {@link DailySummaryResponse}
 * so the client always renders one consistent snapshot.
 *
 * <p>Goals come exclusively from the plan linked to the day. Reading a day never
 * recomputes them from the live profile and never inserts rows. Entry macros are
 * likewise frozen at write time (RN-009): {@code getDay}/{@code summarize} only
 * read stored values.
 */
@Service
public class DailyLogService {

    private static final BigDecimal ZERO_MACRO = new BigDecimal("0.0");
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final DailyLogRepository logRepository;
    private final MealEntryRepository entryRepository;
    private final CatalogService catalogService;
    private final NutritionPlanRepository planRepository;
    private final AppTimeProperties timeProperties;
    private final FoodUnitService foodUnitService;
    private final RecipeService recipeService;
    private final FoodItemRepository foodItemRepository;
    private final RecipeRepository recipeRepository;

    public DailyLogService(DailyLogRepository logRepository, MealEntryRepository entryRepository,
            CatalogService catalogService, NutritionPlanRepository planRepository,
            AppTimeProperties timeProperties, FoodUnitService foodUnitService,
            RecipeService recipeService, FoodItemRepository foodItemRepository,
            RecipeRepository recipeRepository) {
        this.logRepository = logRepository;
        this.entryRepository = entryRepository;
        this.catalogService = catalogService;
        this.planRepository = planRepository;
        this.timeProperties = timeProperties;
        this.foodUnitService = foodUnitService;
        this.recipeService = recipeService;
        this.foodItemRepository = foodItemRepository;
        this.recipeRepository = recipeRepository;
    }

    /**
     * Read-only view of a day. A persisted day uses its own plan; a missing day is
     * projected from the current ACTIVE plan when it is today or in the future,
     * and reported without goals when it is in the past. Never writes.
     */
    @Transactional(readOnly = true)
    public DailySummaryResponse getDay(Long userId, LocalDate date) {
        Optional<DailyLog> existing = logRepository.findByUserIdAndLogDate(userId, date);
        if (existing.isPresent()) {
            return summarize(existing.get());
        }

        LocalDate today = LocalDate.now(timeProperties.zoneId());
        if (!date.isBefore(today)) {
            Optional<NutritionPlan> active = planRepository.findActiveByUserId(userId);
            if (active.isPresent()) {
                return projectedDay(date, active.get());
            }
        }
        return emptyDay(date);
    }

    /** Structured write path. All frozen values are computed here, never on read. */
    @Transactional
    public DailySummaryResponse addEntry(Long userId, LocalDate date, CreateMealEntryRequest request) {
        DailyLog log = getOrCreate(userId, date);
        EntrySourceType source = request.sourceType();
        if (source == null) {
            throw invalidRequest("El tipo de entrada es obligatorio");
        }

        Long foodItemId = null;
        Long recipeId = null;
        String entryName = null;
        BigDecimal grams = null;
        BigDecimal kcal = null;
        BigDecimal protein = null;
        BigDecimal carbs = null;
        BigDecimal fat = null;
        boolean offPlan = false;
        BigDecimal quantity = null;
        Long unitId = null;
        String unitLabel = null;
        BigDecimal gramsEquivalent = null;

        switch (source) {
            case FOOD -> {
                if (request.foodItemId() == null || request.unitId() == null
                        || request.quantity() == null || request.quantity().signum() <= 0) {
                    throw invalidRequest("Alimento, unidad y cantidad son obligatorios");
                }
                FoodItem food = catalogService.requireVisibleFood(request.foodItemId(), userId);
                FoodUnit unit = foodUnitService.requireUsableUnit(request.foodItemId(), request.unitId());
                FoodPortion portion = foodUnitService.calculatePortion(
                        request.foodItemId(), request.unitId(), request.quantity());
                foodItemId = request.foodItemId();
                entryName = entryName(food);
                grams = portion.baseAmount();
                kcal = portion.kcal();
                protein = portion.proteinG();
                carbs = portion.carbsG();
                fat = portion.fatG();
                gramsEquivalent = portion.baseAmount();
                quantity = request.quantity();
                unitId = request.unitId();
                unitLabel = unit.getLabel();
            }
            case RECIPE -> {
                if (request.recipeId() == null) {
                    throw invalidRequest("La receta es obligatoria");
                }
                Recipe recipe = recipeRepository.findByIdAndUserId(request.recipeId(), userId)
                        .orElseThrow(() -> new ResourceNotFoundException("No encontramos esa receta"));
                if (recipe.getStatus() != RecipeStatus.ACTIVE) {
                    throw invalidRequest("No puedes registrar una receta archivada");
                }
                RecipeDetailResponse detail = recipeService.getRecipeDetail(userId, request.recipeId());
                boolean byPortion = request.portionCount() != null && request.portionCount() > 0;
                boolean byGrams = request.consumedGrams() != null && request.consumedGrams().signum() > 0;
                if (byPortion == byGrams) {
                    throw invalidRequest("Indica porciones o gramos consumidos, pero no ambos");
                }
                MacroBreakdown macros;
                int portions = detail.portions();
                if (byPortion) {
                    int count = request.portionCount();
                    macros = scale(recipeService.perPortion(detail.totals(), portions),
                            BigDecimal.valueOf(count));
                    quantity = BigDecimal.valueOf(count);
                    unitLabel = "porción";
                    gramsEquivalent = detail.finalWeightG()
                            .divide(BigDecimal.valueOf(portions), 3, RoundingMode.HALF_UP)
                            .multiply(BigDecimal.valueOf(count));
                } else {
                    macros = recipeService.forConsumedGrams(
                            detail.totals(), request.consumedGrams(), detail.finalWeightG());
                    quantity = request.consumedGrams();
                    gramsEquivalent = request.consumedGrams();
                    unitLabel = "g";
                }
                recipeId = request.recipeId();
                entryName = detail.title();
                kcal = macros.kcal();
                protein = macros.proteinG();
                carbs = macros.carbsG();
                fat = macros.fatG();
            }
            case OFF_PLAN, QUICK_PLATE -> {
                if (!StringUtils.hasText(request.entryName()) || request.kcal() == null
                        || request.kcal().signum() <= 0) {
                    throw invalidRequest("El nombre y las kcal son obligatorios");
                }
                entryName = request.entryName().trim();
                kcal = request.kcal();
                protein = request.protein() == null ? ZERO_MACRO : request.protein();
                carbs = request.carbs() == null ? ZERO_MACRO : request.carbs();
                fat = request.fat() == null ? ZERO_MACRO : request.fat();
                offPlan = source == EntrySourceType.OFF_PLAN;
            }
            default -> throw invalidRequest("Tipo de entrada no soportado");
        }

        MealType mealType = request.mealType() == null ? MealType.UNCLASSIFIED : request.mealType();
        LocalTime loggedAt = request.loggedAt() == null
                ? LocalTime.now(timeProperties.zoneId()) : request.loggedAt();
        String loggedTime = loggedAt.format(HH_MM);

        MealEntry entry = new MealEntry(log, foodItemId, recipeId, entryName, grams,
                kcal, protein, carbs, fat, offPlan, loggedTime, mealType, source,
                quantity, unitId, unitLabel, gramsEquivalent, loggedAt, null);
        entryRepository.saveAndFlush(entry);
        return summarize(log);
    }

    /** Partial edit. A stale catalog recipe/food never rewrites the frozen macros (RN-009). */
    @Transactional
    public DailySummaryResponse updateEntry(Long userId, LocalDate date, Long entryId,
            UpdateMealEntryRequest request) {
        DailyLog log = logRepository.findByUserIdAndLogDate(userId, date)
                .orElseThrow(() -> new ResourceNotFoundException("No encontramos esa entrada"));
        MealEntry entry = entryRepository.findByIdAndDailyLogId(entryId, log.getId())
                .orElseThrow(() -> new ResourceNotFoundException("No encontramos esa entrada".formatted(entryId)));

        if (request.mealType() != null) {
            entry.setMealType(request.mealType());
        }
        if (request.loggedAt() != null) {
            entry.setLoggedAt(request.loggedAt());
            entry.setLoggedTime(request.loggedAt().format(HH_MM));
        }
        if (request.quantity() != null) {
            EntrySourceType source = entry.getSourceType();
            if (source == EntrySourceType.FOOD) {
                recalculateFood(userId, entry, request.quantity());
            } else if (source == EntrySourceType.RECIPE) {
                recalculateRecipe(userId, entry, request.quantity());
            } else {
                entry.setQuantity(request.quantity());
            }
        }

        entryRepository.saveAndFlush(entry);
        return summarize(log);
    }

    private void recalculateFood(Long userId, MealEntry entry, BigDecimal quantity) {
        Long foodId = entry.getFoodItemId();
        if (quantity.signum() <= 0 || foodId == null || entry.getUnitId() == null) {
            entry.setQuantity(quantity);
            return;
        }
        Optional<FoodItem> candidate = foodItemRepository.findById(foodId);
        if (candidate.isEmpty() || candidate.get().getDeletedAt() != null
                || !candidate.get().isVisibleTo(userId)) {
            entry.setQuantity(quantity);
            return;
        }
        try {
            foodUnitService.requireUsableUnit(foodId, entry.getUnitId());
            FoodPortion portion = foodUnitService.calculatePortion(foodId, entry.getUnitId(), quantity);
            entry.applyRecalculatedPortion(quantity, portion.baseAmount(), portion.baseAmount(),
                    portion.kcal(), portion.proteinG(), portion.carbsG(), portion.fatG());
        } catch (ApiException staleUnit) {
            // The unit is no longer usable: RN-009 keeps the frozen macros and name.
            entry.setQuantity(quantity);
        }
    }

    private void recalculateRecipe(Long userId, MealEntry entry, BigDecimal quantity) {
        Long recipeId = entry.getRecipeId();
        if (quantity.signum() <= 0 || recipeId == null) {
            entry.setQuantity(quantity);
            return;
        }
        Optional<Recipe> candidate = recipeRepository.findByIdAndUserId(recipeId, userId);
        if (candidate.isEmpty() || candidate.get().getStatus() != RecipeStatus.ACTIVE) {
            entry.setQuantity(quantity);
            return;
        }
        RecipeDetailResponse detail = recipeService.getRecipeDetail(userId, recipeId);
        if ("porción".equals(entry.getUnitLabel())) {
            int count = quantity.setScale(0, RoundingMode.HALF_UP).intValue();
            if (count < 1) {
                entry.setQuantity(quantity);
                return;
            }
            MacroBreakdown macros = scale(
                    recipeService.perPortion(detail.totals(), detail.portions()),
                    BigDecimal.valueOf(count));
            BigDecimal equivalent = detail.finalWeightG()
                    .divide(BigDecimal.valueOf(detail.portions()), 3, RoundingMode.HALF_UP)
                    .multiply(BigDecimal.valueOf(count));
            entry.applyRecalculatedPortion(quantity, equivalent, equivalent,
                    macros.kcal(), macros.proteinG(), macros.carbsG(), macros.fatG());
        } else {
            MacroBreakdown macros = recipeService.forConsumedGrams(
                    detail.totals(), quantity, detail.finalWeightG());
            entry.applyRecalculatedPortion(quantity, quantity, quantity,
                    macros.kcal(), macros.proteinG(), macros.carbsG(), macros.fatG());
        }
    }

    @Transactional
    public DailySummaryResponse addScaleEntry(Long userId, LocalDate date, ScaleEntryRequest request) {
        catalogService.requireVisibleFood(request.foodItemId(), userId);
        Long unitId = foodUnitService.listUnits(request.foodItemId()).stream()
                .filter(unit -> "g".equalsIgnoreCase(unit.label()))
                .map(FoodUnitResponse::id)
                .findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "invalid_unit",
                        "No encontramos la unidad 'g' para este alimento"));

        return addEntry(userId, date, new CreateMealEntryRequest(
                EntrySourceType.FOOD, request.foodItemId(), unitId, request.grams(),
                null, null, null, null, null, null, null, null, null,
                parseTime(request.loggedTime())));
    }

    @Transactional
    public DailySummaryResponse addQuickPlateEntry(Long userId, LocalDate date, QuickPlateEntryRequest request) {
        QuickPlate plate = catalogService.requireVisiblePlate(request.quickPlateId(), userId);

        return addEntry(userId, date, new CreateMealEntryRequest(
                EntrySourceType.QUICK_PLATE, null, null, null, null, null, null,
                plate.getTitle(), plate.getKcal(), plate.getProtein(), plate.getCarbs(), plate.getFat(),
                null, parseTime(request.loggedTime())));
    }

    @Transactional
    public DailySummaryResponse addOffPlanEntry(Long userId, LocalDate date, OffPlanEntryRequest request) {
        return addEntry(userId, date, new CreateMealEntryRequest(
                EntrySourceType.OFF_PLAN, null, null, null, null, null, null,
                request.label().trim(), BigDecimal.valueOf(request.kcal()),
                ZERO_MACRO, ZERO_MACRO, ZERO_MACRO, null, parseTime(request.loggedTime())));
    }

    @Transactional
    public DailySummaryResponse deleteEntry(Long userId, LocalDate date, Long entryId) {
        DailyLog log = getOrCreate(userId, date);
        MealEntry entry = entryRepository.findByIdAndDailyLogId(entryId, log.getId())
                .orElseThrow(() -> new ResourceNotFoundException("No encontramos esa entrada".formatted(entryId)));

        entryRepository.delete(entry);
        entryRepository.flush();

        return summarize(log);
    }

    @Transactional
    public DailySummaryResponse updateDay(Long userId, LocalDate date, UpdateDailyLogRequest request) {
        DailyLog log = getOrCreate(userId, date);

        if (request.waterMl() != null) {
            log.setWaterMl(request.waterMl());
        }
        if (request.addWaterMl() != null) {
            log.setWaterMl(log.getWaterMl() + request.addWaterMl());
        }
        if (request.isGymDay() != null) {
            log.setGymDay(request.isGymDay());
        }

        DailyLog saved = logRepository.saveAndFlush(log);
        return summarize(saved);
    }

    /**
     * Write-path helper. A brand-new day inherits the current ACTIVE plan. An
     * existing day that has no plan (pre-V7 row) also adopts it, but only for
     * today or the future, so past history is never rewritten.
     */
    private DailyLog getOrCreate(Long userId, LocalDate date) {
        LocalDate today = LocalDate.now(timeProperties.zoneId());
        Optional<DailyLog> existing = logRepository.findByUserIdAndLogDate(userId, date);

        if (existing.isPresent()) {
            DailyLog log = existing.get();
            if (log.getPlan() == null && !date.isBefore(today)) {
                Optional<NutritionPlan> active = planRepository.findActiveByUserId(userId);
                if (active.isPresent()) {
                    log.setPlan(active.get());
                    return logRepository.saveAndFlush(log);
                }
            }
            return log;
        }

        DailyLog created = new DailyLog(userId, date);
        planRepository.findActiveByUserId(userId).ifPresent(created::setPlan);
        return logRepository.saveAndFlush(created);
    }

    private DailySummaryResponse summarize(DailyLog log) {
        List<MealEntry> entries = entryRepository.findByDailyLogIdOrderByIdAsc(log.getId());

        long consumedKcal = DayMetricsCalculator.consumedKcal(entries);
        BigDecimal protein = DayMetricsCalculator.consumedMacro(entries, MealEntry::getProtein);
        BigDecimal carbs = DayMetricsCalculator.consumedMacro(entries, MealEntry::getCarbs);
        BigDecimal fat = DayMetricsCalculator.consumedMacro(entries, MealEntry::getFat);
        MacroTotals consumed = new MacroTotals(consumedKcal, protein, carbs, fat);
        int cleanEatingPct = DayMetricsCalculator.cleanEatingPct(entries);
        List<MealEntryResponse> entryDtos = entries.stream().map(MealEntryResponse::of).toList();

        NutritionPlan plan = log.getPlan();
        if (plan == null) {
            // Persisted day without a plan: never guess goals from the live profile.
            return new DailySummaryResponse(log.getLogDate(), log.isGymDay(), log.getWaterMl(), 0,
                    null, consumed, null, 0, false, cleanEatingPct, entryDtos, null, false);
        }

        TargetResponse targets = PlanTargetMapper.toTargets(plan);
        MacroTotals remaining = new MacroTotals(
                targets.targetKcal() - consumedKcal,
                BigDecimal.valueOf(targets.proteinGrams()).subtract(protein),
                BigDecimal.valueOf(targets.carbsGrams()).subtract(carbs),
                BigDecimal.valueOf(targets.fatGrams()).subtract(fat));
        long missingToTmb = DayMetricsCalculator.missingToTmb(targets.tmb(), consumedKcal);
        boolean inGreenMargin = DayMetricsCalculator.inGreenMargin(consumedKcal, protein, targets);
        long waterTargetMl = log.isGymDay() ? targets.waterGymMl() : targets.waterRestMl();

        return new DailySummaryResponse(
                log.getLogDate(),
                log.isGymDay(),
                log.getWaterMl(),
                waterTargetMl,
                targets,
                consumed,
                remaining,
                missingToTmb,
                inGreenMargin,
                cleanEatingPct,
                entryDtos,
                plan.getVersion(),
                true);
    }

    private DailySummaryResponse projectedDay(LocalDate date, NutritionPlan plan) {
        TargetResponse targets = PlanTargetMapper.toTargets(plan);
        MacroTotals zero = new MacroTotals(0, ZERO_MACRO, ZERO_MACRO, ZERO_MACRO);
        MacroTotals remaining = new MacroTotals(
                targets.targetKcal(),
                BigDecimal.valueOf(targets.proteinGrams()),
                BigDecimal.valueOf(targets.carbsGrams()),
                BigDecimal.valueOf(targets.fatGrams()));
        return new DailySummaryResponse(date, true, 0, targets.waterGymMl(), targets, zero, remaining,
                targets.tmb(), false, 100, List.of(), plan.getVersion(), true);
    }

    private DailySummaryResponse emptyDay(LocalDate date) {
        MacroTotals zero = new MacroTotals(0, ZERO_MACRO, ZERO_MACRO, ZERO_MACRO);
        return new DailySummaryResponse(date, true, 0, 0, null, zero, null, 0, false, 100,
                List.of(), null, false);
    }

    private static String entryName(FoodItem food) {
        String composed = "%s (%s)".formatted(food.getName(), food.getStateTag());
        return composed.length() <= 200 ? composed : composed.substring(0, 200);
    }

    private static MacroBreakdown scale(MacroBreakdown macros, BigDecimal factor) {
        return new MacroBreakdown(
                macros.kcal().multiply(factor).setScale(0, RoundingMode.HALF_UP),
                macros.proteinG().multiply(factor).setScale(2, RoundingMode.HALF_UP),
                macros.carbsG().multiply(factor).setScale(2, RoundingMode.HALF_UP),
                macros.fatG().multiply(factor).setScale(2, RoundingMode.HALF_UP));
    }

    private LocalTime parseTime(String requested) {
        if (!StringUtils.hasText(requested)) {
            return LocalTime.now(timeProperties.zoneId());
        }
        try {
            return LocalTime.parse(requested.trim(), HH_MM);
        } catch (DateTimeParseException malformed) {
            return LocalTime.now(timeProperties.zoneId());
        }
    }

    private static ApiException invalidRequest(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "invalid_request", message);
    }
}
