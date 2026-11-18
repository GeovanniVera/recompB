import { Component, inject, signal } from '@angular/core';
import {
  AbstractControl,
  FormArray,
  FormBuilder,
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { apiMessage } from '../../core/api-error';
import {
  CreateRecipeItemRequest,
  CreateRecipeRequest,
  FoodItem,
  FoodUnit,
  RecipeDetail,
  RecipeSummary,
} from '../../core/api.models';
import { CatalogApi } from '../../core/catalog.api';
import { RecipesApi } from '../../core/recipes.api';

type ItemForm = FormGroup<{
  foodItemId: FormControl<number | null>;
  foodUnitId: FormControl<number | null>;
  quantity: FormControl<number | null>;
}>;

const INVALID_UNIT_ERROR =
  'Cada ingrediente necesita una unidad con equivalencia en gramos definida (RN-010).';

/** Quantity accepts at most three decimal places. */
function maxThreeDecimals(control: AbstractControl): ValidationErrors | null {
  const value = control.value;
  if (value === null || value === '') {
    return null;
  }
  const text = String(value).trim();
  const match = /^-?\d+(?:\.(\d+))?$/.exec(text);
  if (match === null) {
    return { maxThreeDecimals: true };
  }
  return match[1] !== undefined && match[1].length > 3 ? { maxThreeDecimals: true } : null;
}

@Component({
  selector: 'app-recipes',
  imports: [ReactiveFormsModule],
  templateUrl: './recipes.html',
  styleUrl: './recipes.css',
})
export class RecipesPage {
  private readonly api = inject(RecipesApi);
  private readonly catalog = inject(CatalogApi);
  private readonly fb = inject(FormBuilder);

  readonly invalidUnitError = INVALID_UNIT_ERROR;

  readonly recipes = signal<RecipeSummary[]>([]);
  readonly selected = signal<RecipeDetail | null>(null);
  readonly foods = signal<FoodItem[]>([]);
  readonly loading = signal(true);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly editingRecipeId = signal<number | null>(null);

  readonly form = this.fb.group({
    title: this.fb.nonNullable.control('', [Validators.required, Validators.maxLength(160)]),
    description: this.fb.nonNullable.control(''),
    portions: this.fb.nonNullable.control(1, [Validators.required, Validators.min(1)]),
    finalWeightG: this.fb.control<number | null>(null, Validators.min(0.01)),
    items: this.fb.array<ItemForm>([]),
  });

  get items(): FormArray<ItemForm> {
    return this.form.controls.items;
  }

  ngOnInit(): void {
    this.loadRecipes();
    this.loadFoods();
  }

  addIngredient(): void {
    this.items.push(this.createItemGroup());
    this.error.set(null);
  }

  removeIngredient(index: number): void {
    this.items.removeAt(index);
  }

  onFoodChange(index: number): void {
    // A unit from a different food is never valid for the newly selected one.
    this.items.at(index)?.controls.foodUnitId.setValue(null);
  }

  /** Only units with a known gram equivalence are selectable (RN-010). */
  unitsFor(foodId: number | null): FoodUnit[] {
    if (foodId === null) {
      return [];
    }
    const food = this.foods().find((candidate) => candidate.id === foodId);
    return (food?.units ?? []).filter((unit) => unit.gramsEquivalent !== null);
  }

  foodName(foodId: number | null): string {
    if (foodId === null) {
      return '';
    }
    return this.foods().find((food) => food.id === foodId)?.name ?? `#${foodId}`;
  }

  save(): void {
    this.error.set(null);

    if (!this.validateItems()) {
      this.error.set(INVALID_UNIT_ERROR);
      this.form.markAllAsTouched();
      return;
    }
    if (this.busy() || this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    const raw = this.form.getRawValue();
    const items: CreateRecipeItemRequest[] = raw.items.map((item) => ({
      foodItemId: item.foodItemId as number,
      foodUnitId: item.foodUnitId as number,
      quantity: item.quantity as number,
    }));
    const description = raw.description.trim();
    // The server owns all kcal/macro math. Only stored inputs go over the wire.
    const payload: CreateRecipeRequest = {
      title: raw.title.trim(),
      description: description === '' ? null : description,
      portions: raw.portions,
      finalWeightG: raw.finalWeightG,
      items,
    };

    const editingId = this.editingRecipeId();
    this.busy.set(true);
    const request =
      editingId === null ? this.api.createRecipe(payload) : this.api.updateRecipe(editingId, payload);
    request.subscribe({
      next: (detail) => {
        this.busy.set(false);
        this.applyDetail(detail);
      },
      error: (error: unknown) => {
        this.busy.set(false);
        this.error.set(apiMessage(error, 'No pudimos guardar la receta.'));
      },
    });
  }

  edit(recipe: RecipeSummary): void {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    this.api.getRecipe(recipe.id).subscribe({
      next: (detail) => {
        this.busy.set(false);
        this.applyDetail(detail);
      },
      error: (error: unknown) => {
        this.busy.set(false);
        this.error.set(apiMessage(error, 'No pudimos cargar la receta.'));
      },
    });
  }

  newRecipe(): void {
    this.form.reset({
      title: '',
      description: '',
      portions: 1,
      finalWeightG: null,
    });
    this.items.clear();
    this.selected.set(null);
    this.editingRecipeId.set(null);
    this.error.set(null);
  }

  archiveRecipe(id: number): void {
    if (this.busy()) {
      return;
    }
    const recipe = this.recipes().find((candidate) => candidate.id === id);
    if (!window.confirm(`¿Archivar "${recipe?.title ?? 'esta receta'}"? No se podrá usar en el plan.`)) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    this.api.deleteRecipe(id).subscribe({
      next: () => {
        this.busy.set(false);
        this.recipes.update((list) => list.filter((candidate) => candidate.id !== id));
        if (this.selected()?.id === id) {
          this.selected.set(null);
          this.newRecipe();
        }
      },
      error: (error: unknown) => {
        this.busy.set(false);
        this.error.set(apiMessage(error, 'No pudimos archivar la receta.'));
      },
    });
  }

  private createItemGroup(value?: Partial<CreateRecipeItemRequest>): ItemForm {
    return this.fb.group({
      foodItemId: this.fb.control<number | null>(value?.foodItemId ?? null, Validators.required),
      foodUnitId: this.fb.control<number | null>(value?.foodUnitId ?? null, Validators.required),
      quantity: this.fb.control<number | null>(value?.quantity ?? null, [
        Validators.required,
        Validators.min(0.001),
        maxThreeDecimals,
      ]),
    });
  }

  private validateItems(): boolean {
    let valid = true;
    for (const group of this.items.controls) {
      // Recompute validator errors so a previous manual error is cleared first.
      group.controls.foodUnitId.updateValueAndValidity();
      const { foodItemId, foodUnitId, quantity } = group.getRawValue();
      const isEmpty = foodItemId === null && foodUnitId === null && quantity === null;
      if (isEmpty) {
        continue;
      }
      const unit = this.unitsFor(foodItemId).find((candidate) => candidate.id === foodUnitId);
      if (
        foodItemId === null ||
        foodUnitId === null ||
        unit === undefined ||
        unit.gramsEquivalent === null
      ) {
        group.controls.foodUnitId.setErrors({ invalidUnit: true });
        valid = false;
      }
    }
    return valid;
  }

  private applyDetail(detail: RecipeDetail): void {
    this.selected.set(detail);
    this.editingRecipeId.set(detail.id);
    this.form.patchValue({
      title: detail.title,
      description: detail.description ?? '',
      portions: detail.portions ?? 1,
      finalWeightG: detail.finalWeightG,
    });
    this.items.clear();
    for (const item of detail.items) {
      this.items.push(this.createItemGroup({
        foodItemId: item.foodItemId,
        foodUnitId: item.foodUnitId,
        quantity: item.quantity,
      }));
    }
    this.recipes.update((list) => {
      const index = list.findIndex((recipe) => recipe.id === detail.id);
      if (index === -1) {
        return [...list, detail];
      }
      const next = [...list];
      next[index] = detail;
      return next;
    });
  }

  private loadRecipes(): void {
    this.loading.set(true);
    this.api.getRecipes().subscribe({
      next: (recipes) => {
        this.recipes.set(recipes);
        this.loading.set(false);
      },
      error: (error: unknown) => {
        this.loading.set(false);
        this.error.set(apiMessage(error, 'No pudimos cargar las recetas.'));
      },
    });
  }

  private loadFoods(): void {
    this.catalog.searchFoods('').subscribe({
      next: (foods) => this.foods.set(foods),
      error: (error: unknown) => {
        this.error.set(apiMessage(error, 'No pudimos cargar los alimentos para las recetas.'));
      },
    });
  }
}
