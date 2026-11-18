import { Component, computed, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { apiMessage } from '../../core/api-error';
import {
  CreateFoodItemRequest,
  CreateFoodUnitRequest,
  FoodItem,
  FoodScope,
  FoodUnit,
  NUTRITIONAL_BASES,
  NUTRITIONAL_BASIS_LABELS,
  NutritionalBasis,
} from '../../core/api.models';
import { CatalogApi } from '../../core/catalog.api';

const STATE_TAGS = ['Cocido', 'Crudo', 'Pieza', 'Drenado', 'Directo'] as const;
type FoodFilter = 'ALL' | 'SYSTEM' | 'CUSTOM';

const FILTERS: readonly { value: FoodFilter; label: string }[] = [
  { value: 'ALL', label: 'Todos' },
  { value: 'SYSTEM', label: 'Sistema' },
  { value: 'CUSTOM', label: 'Personalizados' },
];

const AMBIGUOUS_UNIT_WARNING = 'Sin equivalencia definida — no se puede usar para cálculos';

@Component({
  selector: 'app-catalog',
  imports: [ReactiveFormsModule],
  templateUrl: './catalog.html',
  styleUrl: './catalog.css',
})
export class CatalogPage {
  private readonly api = inject(CatalogApi);
  private readonly fb = inject(FormBuilder);

  readonly stateTags = STATE_TAGS;
  readonly filters = FILTERS;
  readonly bases = NUTRITIONAL_BASES;
  readonly basisLabel = NUTRITIONAL_BASIS_LABELS;
  readonly ambiguousUnitWarning = AMBIGUOUS_UNIT_WARNING;

  readonly foods = signal<FoodItem[]>([]);
  readonly filter = signal<FoodFilter>('ALL');
  readonly query = signal('');
  readonly selectedFood = signal<FoodItem | null>(null);
  readonly units = signal<FoodUnit[]>([]);
  readonly loading = signal(true);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);

  readonly formOpen = signal(false);
  readonly editingFoodId = signal<number | null>(null);

  readonly visibleFoods = computed(() => {
    const scope = this.filter();
    const query = this.query().trim().toLowerCase();
    return this.foods().filter((food) => {
      if (scope !== 'ALL' && food.scope !== scope) {
        return false;
      }
      if (query === '') {
        return true;
      }
      return (
        food.name.toLowerCase().includes(query) ||
        (food.brand ?? '').toLowerCase().includes(query)
      );
    });
  });

  readonly customCount = computed(() => this.foods().filter((food) => food.scope === 'CUSTOM').length);

  readonly foodForm = this.fb.nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(160)]],
    stateTag: ['Cocido' as (typeof STATE_TAGS)[number], Validators.required],
    basis: ['' as NutritionalBasis | '', Validators.required],
    brand: [''],
    kcalPer100g: [0, [Validators.required, Validators.min(0)]],
    proteinPer100g: [0, [Validators.required, Validators.min(0)]],
    carbsPer100g: [0, [Validators.required, Validators.min(0)]],
    fatPer100g: [0, [Validators.required, Validators.min(0)]],
    quickGrams: [''],
  });

  readonly unitForm = this.fb.group({
    label: this.fb.nonNullable.control('', Validators.required),
    gramsEquivalent: this.fb.control<number | null>(null),
    isDefault: this.fb.nonNullable.control(false),
  });

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.api.searchFoods('').subscribe({
      next: (foods) => {
        this.foods.set(foods);
        this.loading.set(false);
      },
      error: (error: unknown) => {
        this.loading.set(false);
        this.error.set(apiMessage(error, 'No pudimos cargar el catálogo.'));
      },
    });
  }

  setFilter(value: FoodFilter): void {
    this.filter.set(value);
  }

  onQuery(value: string): void {
    this.query.set(value);
  }

  selectFood(food: FoodItem): void {
    this.selectedFood.set(food);
    this.units.set(food.units);
    this.error.set(null);
  }

  openNewFood(): void {
    this.editingFoodId.set(null);
    this.foodForm.reset({
      name: '',
      stateTag: 'Cocido',
      basis: '',
      brand: '',
      kcalPer100g: 0,
      proteinPer100g: 0,
      carbsPer100g: 0,
      fatPer100g: 0,
      quickGrams: '',
    });
    this.formOpen.set(true);
    this.error.set(null);
  }

  editFood(food: FoodItem): void {
    if (food.scope !== 'CUSTOM') {
      return;
    }
    this.editingFoodId.set(food.id);
    this.foodForm.patchValue({
      name: food.name,
      stateTag: food.stateTag as (typeof STATE_TAGS)[number],
      basis: food.basis,
      brand: food.brand ?? '',
      kcalPer100g: food.kcalPer100g,
      proteinPer100g: food.proteinPer100g,
      carbsPer100g: food.carbsPer100g,
      fatPer100g: food.fatPer100g,
      quickGrams: food.quickGrams.join(', '),
    });
    this.formOpen.set(true);
    this.error.set(null);
    this.selectFood(food);
  }

  closeForm(): void {
    this.formOpen.set(false);
    this.editingFoodId.set(null);
  }

  saveFood(): void {
    if (this.foodForm.invalid) {
      this.foodForm.markAllAsTouched();
      return;
    }
    if (this.busy()) {
      return;
    }

    const raw = this.foodForm.getRawValue();
    // `basis` is always explicit. We never infer an implicit gram equivalence.
    const payload: CreateFoodItemRequest = {
      name: raw.name.trim(),
      stateTag: raw.stateTag,
      basis: raw.basis as NutritionalBasis,
      kcalPer100g: raw.kcalPer100g,
      proteinPer100g: raw.proteinPer100g,
      carbsPer100g: raw.carbsPer100g,
      fatPer100g: raw.fatPer100g,
    };
    const quickGrams = this.parseQuickGrams(raw.quickGrams);
    if (quickGrams !== undefined) {
      payload.quickGrams = quickGrams;
    }
    const brand = raw.brand.trim();
    if (brand !== '') {
      payload.brand = brand;
    }

    const editingId = this.editingFoodId();
    this.busy.set(true);
    this.error.set(null);
    const request =
      editingId === null ? this.api.createFood(payload) : this.api.updateFood(editingId, payload);
    request.subscribe({
      next: (saved) => {
        this.busy.set(false);
        this.upsertFood(saved);
        this.closeForm();
        this.selectFood(saved);
      },
      error: (error: unknown) => {
        this.busy.set(false);
        this.error.set(apiMessage(error, 'No pudimos guardar el alimento.'));
      },
    });
  }

  archiveFood(food: FoodItem): void {
    if (food.scope !== 'CUSTOM' || this.busy()) {
      return;
    }
    if (!window.confirm(`¿Archivar "${food.name}"? Ya no podrás usarlo en el catálogo.`)) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    this.api.deleteFood(food.id).subscribe({
      next: () => {
        this.busy.set(false);
        this.foods.update((list) => list.filter((candidate) => candidate.id !== food.id));
        if (this.selectedFood()?.id === food.id) {
          this.selectedFood.set(null);
          this.units.set([]);
        }
        if (this.editingFoodId() === food.id) {
          this.closeForm();
        }
      },
      error: (error: unknown) => {
        this.busy.set(false);
        this.error.set(apiMessage(error, 'No pudimos archivar el alimento.'));
      },
    });
  }

  addUnit(): void {
    const food = this.selectedFood();
    if (food === null || this.busy()) {
      return;
    }
    if (this.unitForm.invalid) {
      this.unitForm.markAllAsTouched();
      return;
    }

    const raw = this.unitForm.getRawValue();
    // A null equivalence stays null: we must never assume an implicit one (RN-010).
    const payload: CreateFoodUnitRequest = {
      label: raw.label.trim(),
      gramsEquivalent: raw.gramsEquivalent,
      isDefault: raw.isDefault,
    };

    this.busy.set(true);
    this.error.set(null);
    this.api.addFoodUnit(food.id, payload).subscribe({
      next: (unit) => {
        this.busy.set(false);
        this.units.update((list) => [...list, unit]);
        this.unitForm.reset({ label: '', gramsEquivalent: null, isDefault: false });
      },
      error: (error: unknown) => {
        this.busy.set(false);
        this.error.set(apiMessage(error, 'No pudimos agregar la unidad.'));
      },
    });
  }

  isAmbiguous(unit: FoodUnit): boolean {
    return unit.gramsEquivalent === null;
  }

  scopeLabel(scope: FoodScope): string {
    return scope === 'CUSTOM' ? 'Personalizado' : 'Sistema';
  }

  private upsertFood(saved: FoodItem): void {
    this.foods.update((list) => {
      const index = list.findIndex((food) => food.id === saved.id);
      if (index === -1) {
        return [...list, saved];
      }
      const next = [...list];
      next[index] = saved;
      return next;
    });
  }

  private parseQuickGrams(raw: string): number[] | undefined {
    const values = raw
      .split(',')
      .map((part) => Number(part.trim()))
      .filter((value) => Number.isFinite(value) && value > 0);
    return values.length > 0 ? values : undefined;
  }
}
