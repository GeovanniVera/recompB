package com.geovanni.miscalorias.daily.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.geovanni.miscalorias.catalog.domain.FoodItem;
import com.geovanni.miscalorias.catalog.domain.QuickPlate;
import com.geovanni.miscalorias.catalog.service.CatalogService;
import com.geovanni.miscalorias.config.AppTimeProperties;
import com.geovanni.miscalorias.daily.domain.DailyLog;
import com.geovanni.miscalorias.daily.domain.MealEntry;
import com.geovanni.miscalorias.daily.repository.DailyLogRepository;
import com.geovanni.miscalorias.daily.repository.MealEntryRepository;
import com.geovanni.miscalorias.daily.web.dto.DailySummaryResponse;
import com.geovanni.miscalorias.daily.web.dto.MacroTotals;
import com.geovanni.miscalorias.daily.web.dto.MealEntryResponse;
import com.geovanni.miscalorias.daily.web.dto.OffPlanEntryRequest;
import com.geovanni.miscalorias.daily.web.dto.QuickPlateEntryRequest;
import com.geovanni.miscalorias.daily.web.dto.ScaleEntryRequest;
import com.geovanni.miscalorias.daily.web.dto.UpdateDailyLogRequest;
import com.geovanni.miscalorias.nutritionplan.domain.NutritionPlan;
import com.geovanni.miscalorias.nutritionplan.repository.NutritionPlanRepository;
import com.geovanni.miscalorias.nutritionplan.service.PlanTargetMapper;
import com.geovanni.miscalorias.profile.web.dto.TargetResponse;
import com.geovanni.miscalorias.shared.web.ResourceNotFoundException;

/**
 * Daily food log. Every public method returns the full {@link DailySummaryResponse}
 * so the client always renders one consistent snapshot.
 *
 * <p>Goals come exclusively from the plan linked to the day. Reading a day never
 * recomputes them from the live profile and never inserts rows.
 */
@Service
public class DailyLogService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal ZERO_MACRO = new BigDecimal("0.0");
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final DailyLogRepository logRepository;
    private final MealEntryRepository entryRepository;
    private final CatalogService catalogService;
    private final NutritionPlanRepository planRepository;
    private final AppTimeProperties timeProperties;

    public DailyLogService(DailyLogRepository logRepository, MealEntryRepository entryRepository,
            CatalogService catalogService, NutritionPlanRepository planRepository,
            AppTimeProperties timeProperties) {
        this.logRepository = logRepository;
        this.entryRepository = entryRepository;
        this.catalogService = catalogService;
        this.planRepository = planRepository;
        this.timeProperties = timeProperties;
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

    @Transactional
    public DailySummaryResponse addScaleEntry(Long userId, LocalDate date, ScaleEntryRequest request) {
        DailyLog log = getOrCreate(userId, date);
        FoodItem food = catalogService.requireVisibleFood(request.foodItemId(), userId);

        BigDecimal factor = request.grams().divide(HUNDRED, 6, RoundingMode.HALF_UP);
        long kcal = Math.round(food.getKcalPer100g().multiply(factor).doubleValue());
        BigDecimal protein = DayMetricsCalculator.scale1(food.getProteinPer100g().multiply(factor));
        BigDecimal carbs = DayMetricsCalculator.scale1(food.getCarbsPer100g().multiply(factor));
        BigDecimal fat = DayMetricsCalculator.scale1(food.getFatPer100g().multiply(factor));

        entryRepository.save(new MealEntry(log, food.getId(), entryName(food), request.grams(),
                BigDecimal.valueOf(kcal), protein, carbs, fat, false, resolveTime(request.loggedTime())));
        entryRepository.flush();

        return summarize(log);
    }

    @Transactional
    public DailySummaryResponse addQuickPlateEntry(Long userId, LocalDate date, QuickPlateEntryRequest request) {
        DailyLog log = getOrCreate(userId, date);
        QuickPlate plate = catalogService.requireVisiblePlate(request.quickPlateId(), userId);

        entryRepository.save(new MealEntry(log, null, plate.getTitle(), null,
                plate.getKcal(), plate.getProtein(), plate.getCarbs(), plate.getFat(), false,
                resolveTime(request.loggedTime())));
        entryRepository.flush();

        return summarize(log);
    }

    @Transactional
    public DailySummaryResponse addOffPlanEntry(Long userId, LocalDate date, OffPlanEntryRequest request) {
        DailyLog log = getOrCreate(userId, date);

        entryRepository.save(new MealEntry(log, null, request.label().trim(), null,
                BigDecimal.valueOf(request.kcal()), ZERO_MACRO, ZERO_MACRO, ZERO_MACRO, true,
                resolveTime(request.loggedTime())));
        entryRepository.flush();

        return summarize(log);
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

    private String resolveTime(String requested) {
        return StringUtils.hasText(requested) ? requested
                : LocalTime.now(timeProperties.zoneId()).format(HH_MM);
    }
}
