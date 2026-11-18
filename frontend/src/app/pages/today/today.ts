import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { Observable } from 'rxjs';
import { apiMessage } from '../../core/api-error';
import {
  CreateFoodItem,
  CreateMealEntryRequest,
  DailySummary,
  EntrySourceType,
  FoodItem,
  FoodUnit,
  MealEntry,
  MealType,
  QuickPlate,
  RecipeSummary,
  UpdateMealEntryRequest,
  MEAL_TYPES,
} from '../../core/api.models';
import { CatalogApi } from '../../core/catalog.api';
import { DailyApi } from '../../core/daily.api';
import { formatDate, nowTime, todayIso } from '../../core/date.util';
import { clampPercent, inputValue } from '../../core/dom.util';
import { PlanStateService } from '../../core/plan-state.service';
import { Sheet } from '../../shared/sheet';

/** Required Spanish bucket labels (the shared model labels differ). */
const MEAL_LABELS: Record<MealType, string> = {
  BREAKFAST: 'Desayuno',
  LUNCH: 'Comida',
  DINNER: 'Cena',
  SNACK: 'Colación',
  PRE_WORKOUT: 'Pre-entreno',
  POST_WORKOUT: 'Post-entreno',
  UNCLASSIFIED: 'Sin clasificar',
};

const UNIT_WITHOUT_GRAMS_ERROR = 'Esta unidad no tiene equivalencia en gramos. Elige otra unidad.';
const RECIPE_QUANTITY_ERROR = 'Elige porciones o gramos consumidos (solo uno).';

type PortionMode = 'PORTIONS' | 'GRAMS';

export interface EntryGroup {
  mealType: MealType;
  label: string;
  entries: MealEntry[];
  kcal: number;
  protein: number;
  carbs: number;
  fat: number;
}

function defaultLoggedAt(): string {
  return nowTime();
}

/** The form keeps "HH:mm"; the API contract expects "HH:mm:ss". */
function toPayloadLoggedAt(value: string | null | undefined): string {
  const raw = (value ?? '').trim();
  if (!raw) {
    return `${defaultLoggedAt()}:00`;
  }
  return raw.length === 5 ? `${raw}:00` : raw;
}

/** Prefill an "HH:mm" input from either "HH:mm" or "HH:mm:ss". */
function toTimeInput(value: string | null | undefined): string {
  return (value ?? '').slice(0, 5) || defaultLoggedAt();
}

/**
 * A recipe entry needs exactly one positive quantity: portions XOR consumed grams.
 * Edit mode bypasses this because those fields are not editable there.
 */
function recipeQuantityValidator(control: AbstractControl): ValidationErrors | null {
  const value = control.value as {
    isEdit?: boolean;
    sourceType?: EntrySourceType;
    portionCount?: number | null;
    consumedGrams?: number | null;
  };
  if (value?.isEdit || value?.sourceType !== 'RECIPE') {
    return null;
  }
  const portions = Number(value.portionCount);
  const grams = Number(value.consumedGrams);
  const portionsOk = Number.isFinite(portions) && portions > 0;
  const gramsOk = Number.isFinite(grams) && grams > 0;
  return portionsOk !== gramsOk ? null : { recipeQuantity: true };
}

@Component({
  selector: 'app-today',
  imports: [ReactiveFormsModule, Sheet],
  templateUrl: './today.html',
  styleUrl: './today.css',
})
export class TodayPage implements OnInit {
  private readonly daily = inject(DailyApi);
  private readonly catalog = inject(CatalogApi);
  private readonly destroyRef = inject(DestroyRef);
  private readonly fb = inject(FormBuilder);
  private readonly planState = inject(PlanStateService);

  /** Read-only view of the plan already loaded by the onboarding guard; never triggers HTTP. */
  readonly ambientModality = computed(() => this.planState.activePlan()?.modality ?? null);

  readonly date = signal(todayIso());
  readonly dateLabel = computed(() => formatDate(this.date()));
  readonly quickGramOptions = [50, 100, 150, 200];
  readonly stateTags = ['Cocido', 'Crudo', 'Pieza', 'Drenado', 'Directo'];
  readonly mealTypes = MEAL_TYPES;
  readonly mealLabels = MEAL_LABELS;
  readonly unitWithoutGramsError = UNIT_WITHOUT_GRAMS_ERROR;

  readonly summary = signal<DailySummary | null>(null);
  readonly loading = signal(true);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);

  readonly quickPlates = signal<QuickPlate[]>([]);

  // ---- unified entry sheet ----
  readonly sheetOpen = signal(false);
  readonly editingEntry = signal<MealEntry | null>(null);

  // ---- hydration drawer ----
  readonly waterSheetOpen = signal(false);
  readonly waterQuickOptions = [250, 500, 750];

  readonly entryForm = this.fb.group(
    {
      isEdit: [false],
      sourceType: ['FOOD' as EntrySourceType, Validators.required],
      mealType: ['UNCLASSIFIED' as MealType, Validators.required],
      loggedAt: [defaultLoggedAt(), Validators.required],
      foodItemId: [null as number | null],
      unitId: [null as number | null],
      quantity: [null as number | null, [Validators.min(0.000001)]],
      recipeId: [null as number | null],
      portionMode: ['PORTIONS' as PortionMode],
      portionCount: [null as number | null, [Validators.min(0.000001)]],
      consumedGrams: [null as number | null, [Validators.min(0.000001)]],
      entryName: [''],
      kcal: [null as number | null, [Validators.min(0)]],
      protein: [null as number | null, [Validators.min(0)]],
      carbs: [null as number | null, [Validators.min(0)]],
      fat: [null as number | null, [Validators.min(0)]],
    },
    { validators: [recipeQuantityValidator] },
  );

  // ---- food search / creation ----
  readonly foodQuery = signal('');
  readonly foods = signal<FoodItem[]>([]);
  readonly searching = signal(false);
  readonly selectedFood = signal<FoodItem | null>(null);

  readonly newFoodForm = this.fb.nonNullable.group({
    name: ['', Validators.required],
    stateTag: ['Cocido', Validators.required],
    kcalPer100g: [0, [Validators.required, Validators.min(0)]],
    proteinPer100g: [0, [Validators.required, Validators.min(0)]],
    carbsPer100g: [0, [Validators.required, Validators.min(0)]],
    fatPer100g: [0, [Validators.required, Validators.min(0)]],
  });
  readonly creatingFood = signal(false);
  readonly showNewFood = signal(false);

  // ---- recipes ----
  readonly recipes = signal<RecipeSummary[]>([]);

  private searchTimer: ReturnType<typeof setTimeout> | null = null;

  // ---- derived view state ----

  readonly kcalBar = computed(() => {
    const data = this.summary();
    if (!data?.targets) {
      return null;
    }
    const targets = data.targets;
    const max = Math.max(
      targets.maxGreenKcal * 1.2,
      targets.targetKcal * 1.2,
      data.consumed.kcal,
      1,
    );
    const toPct = (value: number) => clampPercent((value / max) * 100);
    const bandLeft = toPct(targets.minGreenKcal);
    return {
      fill: toPct(data.consumed.kcal),
      bandLeft,
      bandWidth: Math.max(0, toPct(targets.maxGreenKcal) - bandLeft),
      tmb: toPct(targets.tmb),
    };
  });

  readonly macroBars = computed(() => {
    const data = this.summary();
    if (!data?.targets) {
      return null;
    }
    const targets = data.targets;
    const build = (value: number, target: number, minGreen?: number) => {
      const max = Math.max(target * 1.25, value, 1);
      return {
        value,
        target,
        percent: clampPercent((value / max) * 100),
        targetPercent: clampPercent((target / max) * 100),
        minGreenPercent: minGreen === undefined ? null : clampPercent((minGreen / max) * 100),
      };
    };
    return {
      protein: build(data.consumed.protein, targets.proteinGrams, targets.minGreenProtein),
      carbs: build(data.consumed.carbs, targets.carbsGrams),
      fat: build(data.consumed.fat, targets.fatGrams),
    };
  });

  readonly waterPercent = computed(() => {
    const data = this.summary();
    if (!data || data.waterTargetMl <= 0) {
      return 0;
    }
    return clampPercent((data.waterMl / data.waterTargetMl) * 100);
  });

  readonly groupedEntries = computed<EntryGroup[]>(() => {
    const data = this.summary();
    if (!data) {
      return [];
    }
    const buckets = new Map<MealType, MealEntry[]>();
    for (const entry of data.entries) {
      const type = entry.mealType ?? 'UNCLASSIFIED';
      const list = buckets.get(type) ?? [];
      list.push(entry);
      buckets.set(type, list);
    }
    return (['BREAKFAST', 'LUNCH', 'DINNER', 'SNACK', 'PRE_WORKOUT', 'POST_WORKOUT', 'UNCLASSIFIED'] as MealType[])
      .map((mealType) => {
        const entries = buckets.get(mealType) ?? [];
        return {
          mealType,
          label: MEAL_LABELS[mealType],
          entries,
          kcal: entries.reduce((sum, entry) => sum + entry.kcal, 0),
          protein: entries.reduce((sum, entry) => sum + entry.protein, 0),
          carbs: entries.reduce((sum, entry) => sum + entry.carbs, 0),
          fat: entries.reduce((sum, entry) => sum + entry.fat, 0),
        };
      })
      .filter((group) => group.entries.length > 0);
  });

  /** The unit currently chosen for the selected food. */
  get selectedUnit(): FoodUnit | null {
    const id = this.entryForm.controls.unitId.value;
    return this.selectedFood()?.units.find((unit) => unit.id === id) ?? null;
  }

  get quantityValue(): number {
    return Number(this.entryForm.controls.quantity.value ?? 0);
  }

  constructor() {
    this.destroyRef.onDestroy(() => {
      if (this.searchTimer) {
        clearTimeout(this.searchTimer);
      }
    });
  }

  ngOnInit(): void {
    this.loadDay();
    this.catalog.quickPlates().subscribe({
      next: (plates) => this.quickPlates.set(plates),
      error: () => this.quickPlates.set([]),
    });
  }

  // ---------- data ----------

  loadDay(): void {
    this.loading.set(true);
    this.daily.getDay(this.date()).subscribe({
      next: (data) => {
        this.summary.set(data);
        this.loading.set(false);
      },
      error: (error: unknown) => {
        this.loading.set(false);
        this.error.set(apiMessage(error, 'No pudimos cargar tu día.'));
      },
    });
  }

  onDateChange(event: Event): void {
    const value = inputValue(event);
    if (!value || value === this.date()) {
      return;
    }
    this.date.set(value);
    this.loadDay();
  }

  private apply(request: Observable<DailySummary>, fallback: string, onSuccess?: () => void): void {
    this.busy.set(true);
    this.error.set(null);
    request.subscribe({
      next: (data) => {
        this.summary.set(data);
        this.busy.set(false);
        onSuccess?.();
      },
      error: (error: unknown) => {
        this.busy.set(false);
        this.error.set(apiMessage(error, fallback));
      },
    });
  }

  // ---------- hydration & gym ----------

  toggleGym(checked: boolean): void {
    this.apply(this.daily.patchDay(this.date(), { isGymDay: checked }), 'No pudimos cambiar el día de gym.');
  }

  addWater(ml: number): void {
    this.apply(this.daily.patchDay(this.date(), { addWaterMl: ml }), 'No pudimos registrar el agua.');
  }

  openWaterSheet(): void {
    this.waterSheetOpen.set(true);
  }

  closeWaterSheet(): void {
    this.waterSheetOpen.set(false);
  }

  // ---------- quick plates ----------

  addQuickPlate(plate: QuickPlate): void {
    if (this.busy()) {
      return;
    }
    this.apply(this.daily.addQuickPlate(this.date(), plate.id), 'No pudimos registrar el plato.');
  }

  // ---------- unified entry sheet ----------

  openEntrySheet(entry?: MealEntry | null): void {
    this.error.set(null);
    this.editingEntry.set(entry ?? null);
    this.foods.set([]);
    this.selectedFood.set(null);
    this.entryForm.reset({
      isEdit: !!entry,
      sourceType: entry?.sourceType ?? 'FOOD',
      mealType: entry?.mealType ?? 'UNCLASSIFIED',
      loggedAt: toTimeInput(entry?.loggedAt ?? entry?.loggedTime),
      foodItemId: entry?.foodItemId ?? null,
      unitId: entry?.unitId ?? null,
      quantity: entry?.quantity ?? null,
      recipeId: entry?.recipeId ?? null,
      portionMode: 'PORTIONS',
      portionCount: null,
      consumedGrams: null,
      entryName: entry?.entryName ?? '',
      kcal: entry?.kcal ?? null,
      protein: entry?.protein ?? null,
      carbs: entry?.carbs ?? null,
      fat: entry?.fat ?? null,
    });
    this.sheetOpen.set(true);
  }

  closeEntrySheet(): void {
    this.sheetOpen.set(false);
    this.editingEntry.set(null);
    this.selectedFood.set(null);
    this.error.set(null);
  }

  editingHasUnit(): boolean {
    const entry = this.editingEntry();
    return !!entry && (entry.unitId != null || entry.unitLabel != null);
  }

  setSourceType(type: EntrySourceType): void {
    this.error.set(null);
    this.entryForm.controls.sourceType.setValue(type);
    if (type === 'RECIPE' && this.recipes().length === 0) {
      this.catalog.getRecipes().subscribe({
        next: (recipes) => this.recipes.set(recipes),
        error: () => this.recipes.set([]),
      });
    }
  }

  setPortionMode(mode: PortionMode): void {
    this.entryForm.controls.portionMode.setValue(mode);
    if (mode === 'PORTIONS') {
      this.entryForm.controls.consumedGrams.setValue(null);
    } else {
      this.entryForm.controls.portionCount.setValue(null);
    }
  }

  previewFor(recipe: RecipeSummary): string {
    return `${recipe.perPortion.kcal} kcal/porción · ${recipe.per100gFinal.kcal} kcal/100 g final`;
  }

  saveEntry(): void {
    this.error.set(null);
    this.entryForm.markAllAsTouched();
    if (this.entryForm.invalid) {
      this.error.set(
        this.entryForm.hasError('recipeQuantity')
          ? RECIPE_QUANTITY_ERROR
          : 'Revisa los campos del registro.',
      );
      return;
    }

    const value = this.entryForm.getRawValue();
    const loggedAt = toPayloadLoggedAt(value.loggedAt);
    const editing = this.editingEntry();

    if (editing) {
      const payload: UpdateMealEntryRequest = {
        mealType: value.mealType ?? 'UNCLASSIFIED',
        loggedAt,
      };
      if (this.editingHasUnit()) {
        payload.quantity = value.quantity ?? undefined;
      }
      this.apply(
        this.daily.updateEntry(this.date(), editing.id, payload),
        'No pudimos actualizar la entrada.',
        () => this.closeEntrySheet(),
      );
      return;
    }

    if (value.sourceType === 'FOOD') {
      const unit = this.selectedUnit;
      if (!unit || unit.gramsEquivalent === null) {
        this.error.set(UNIT_WITHOUT_GRAMS_ERROR);
        this.entryForm.controls.unitId.setErrors({ unitWithoutGrams: true });
        return;
      }
      const payload: CreateMealEntryRequest = {
        sourceType: 'FOOD',
        foodItemId: value.foodItemId ?? undefined,
        unitId: value.unitId ?? undefined,
        quantity: value.quantity ?? undefined,
        mealType: value.mealType ?? 'UNCLASSIFIED',
        loggedAt,
      };
      this.apply(
        this.daily.addEntry(this.date(), payload),
        'No pudimos guardar la comida.',
        () => this.closeEntrySheet(),
      );
      return;
    }

    if (value.sourceType === 'RECIPE') {
      const payload: CreateMealEntryRequest = {
        sourceType: 'RECIPE',
        recipeId: value.recipeId ?? undefined,
        mealType: value.mealType ?? 'UNCLASSIFIED',
        loggedAt,
      };
      if (value.portionMode === 'GRAMS') {
        payload.consumedGrams = value.consumedGrams ?? undefined;
      } else {
        payload.portionCount = value.portionCount ?? undefined;
      }
      this.apply(
        this.daily.addEntry(this.date(), payload),
        'No pudimos guardar la receta.',
        () => this.closeEntrySheet(),
      );
      return;
    }

    const entryName = value.entryName?.trim() ?? '';
    if (!entryName || value.kcal === null) {
      this.error.set('Escribe qué comiste y sus calorías.');
      return;
    }
    const payload: CreateMealEntryRequest = {
      sourceType: 'OFF_PLAN',
      entryName,
      kcal: value.kcal ?? undefined,
      protein: value.protein ?? undefined,
      carbs: value.carbs ?? undefined,
      fat: value.fat ?? undefined,
      mealType: value.mealType ?? 'UNCLASSIFIED',
      loggedAt,
    };
    this.apply(
      this.daily.addEntry(this.date(), payload),
      'No pudimos registrar el antojo.',
      () => this.closeEntrySheet(),
    );
  }

  deleteEntry(entry: MealEntry): void {
    if (!confirm(`¿Eliminar "${entry.entryName}"?`)) {
      return;
    }
    this.apply(this.daily.removeEntry(this.date(), entry.id), 'No pudimos eliminar la entrada.');
  }

  // ---------- food search ----------

  onFoodQuery(event: Event): void {
    this.searchFoods(inputValue(event));
  }

  private searchFoods(query: string): void {
    this.foodQuery.set(query);
    if (this.searchTimer) {
      clearTimeout(this.searchTimer);
    }
    this.searchTimer = setTimeout(() => {
      this.searching.set(true);
      this.catalog.searchFoods(query).subscribe({
        next: (items) => {
          this.foods.set(items);
          this.searching.set(false);
        },
        error: (error: unknown) => {
          this.searching.set(false);
          this.error.set(apiMessage(error, 'No pudimos buscar alimentos.'));
        },
      });
    }, 250);
  }

  selectFood(food: FoodItem): void {
    this.selectedFood.set(food);
    this.entryForm.controls.foodItemId.setValue(food.id);
    const firstUsable = food.units.find((unit) => unit.gramsEquivalent !== null) ?? food.units[0] ?? null;
    this.entryForm.controls.unitId.setValue(firstUsable?.id ?? null);
    this.entryForm.controls.quantity.setValue(firstUsable ? 1 : null);
    this.entryForm.controls.unitId.setErrors(null);
    this.error.set(null);
  }

  // ---------- new food ----------

  toggleNewFood(): void {
    const next = !this.showNewFood();
    this.showNewFood.set(next);
    if (next) {
      this.newFoodForm.reset({ stateTag: 'Cocido', kcalPer100g: 0, proteinPer100g: 0, carbsPer100g: 0, fatPer100g: 0 });
    }
  }

  createFood(): void {
    if (this.newFoodForm.invalid) {
      this.error.set('Revisa los datos del alimento.');
      return;
    }
    const value = this.newFoodForm.getRawValue();
    const body: CreateFoodItem = {
      name: value.name.trim(),
      stateTag: value.stateTag,
      kcalPer100g: value.kcalPer100g,
      proteinPer100g: value.proteinPer100g,
      carbsPer100g: value.carbsPer100g,
      fatPer100g: value.fatPer100g,
    };
    this.creatingFood.set(true);
    this.catalog.createFood(body).subscribe({
      next: (created) => {
        this.creatingFood.set(false);
        this.showNewFood.set(false);
        this.foods.set([created, ...this.foods()]);
        this.selectFood(created);
      },
      error: (error: unknown) => {
        this.creatingFood.set(false);
        this.error.set(apiMessage(error, 'No pudimos crear el alimento.'));
      },
    });
  }

  // ---------- template helpers ----------

  trackEntry(_index: number, entry: MealEntry): number {
    return entry.id;
  }
}
