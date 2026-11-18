import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FoodItem, RecipeDetail, RecipeSummary } from '../../core/api.models';
import { RecipesPage } from './recipes';

const FOOD: FoodItem = {
  id: 7,
  userId: null,
  name: 'Avena',
  stateTag: 'Cocido',
  kcalPer100g: 380,
  proteinPer100g: 13,
  carbsPer100g: 67,
  fatPer100g: 6,
  quickGrams: [30],
  createdAt: '2026-01-01T00:00:00Z',
  scope: 'SYSTEM',
  basis: 'PER_100_G',
  brand: null,
  units: [
    { id: 71, foodItemId: 7, label: 'taza', gramsEquivalent: 80, isDefault: true },
    { id: 72, foodItemId: 7, label: 'pieza', gramsEquivalent: null, isDefault: false },
  ],
};

const SUMMARY: RecipeSummary = {
  id: 5,
  title: 'Pollo al horno',
  description: 'Con especias',
  portions: 4,
  totalWeightG: 800,
  finalWeightG: 720,
  status: 'ACTIVE',
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
  totals: { kcal: 1200, proteinG: 160, carbsG: 40, fatG: 30 },
  perPortion: { kcal: 300, proteinG: 40, carbsG: 10, fatG: 7.5 },
  per100gFinal: { kcal: 166.7, proteinG: 22.2, carbsG: 5.6, fatG: 4.2 },
};

const DETAIL: RecipeDetail = {
  ...SUMMARY,
  perGramFinal: { kcal: 1.667, proteinG: 0.222, carbsG: 0.056, fatG: 0.042 },
  items: [
    {
      id: 90,
      foodItemId: 7,
      foodName: 'Avena',
      foodUnitId: 71,
      unitLabel: 'taza',
      basis: 'PER_100_G',
      quantity: 2,
      gramsEquivalent: 80,
      nutritionalSnapshot: {
        foodName: 'Avena',
        unitLabel: 'taza',
        basis: 'PER_100_G',
        kcal: 380,
        proteinG: 13,
        carbsG: 67,
        fatG: 6,
      },
      kcal: 608,
      proteinG: 20.8,
      carbsG: 107.2,
      fatG: 9.6,
    },
  ],
};

describe('RecipesPage', () => {
  let fixture: ComponentFixture<RecipesPage>;
  let http: HttpTestingController;
  let page: RecipesPage;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [RecipesPage],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(RecipesPage);
    page = fixture.componentInstance;
  });

  afterEach(() => http.verify());

  function render(): void {
    fixture.detectChanges();
    http.expectOne((request) => request.url === '/api/recipes' && request.method === 'GET').flush([
      SUMMARY,
    ]);
    http.expectOne((request) => request.url === '/api/foods' && request.method === 'GET').flush([
      FOOD,
    ]);
    fixture.detectChanges();
  }

  function text(): string {
    return (fixture.nativeElement as HTMLElement).textContent ?? '';
  }

  it('bloquea el envío cuando un ingrediente no tiene una unidad válida y no hace POST', () => {
    render();

    page.addIngredient();
    page.items.at(0).patchValue({ foodItemId: 7, quantity: 2 });
    page.save();
    fixture.detectChanges();

    expect(page.error()).toContain('unidad');
    expect(page.error()).toContain('gramos');
    expect(text()).toContain('RN-010');
    http.expectNone(
      (request) => request.url === '/api/recipes' && request.method === 'POST',
    );
  });

  it('publica la forma exacta de CreateRecipeRequest sin kcal ni macros calculados localmente', () => {
    render();

    page.form.patchValue({
      title: 'Mi receta',
      description: 'A mano',
      portions: 4,
      finalWeightG: 720,
    });
    page.addIngredient();
    page.items.at(0).patchValue({ foodItemId: 7, foodUnitId: 71, quantity: 2 });
    page.save();

    const request = http.expectOne(
      (candidate) => candidate.url === '/api/recipes' && candidate.method === 'POST',
    );
    expect(request.request.body).toEqual({
      title: 'Mi receta',
      description: 'A mano',
      portions: 4,
      finalWeightG: 720,
      items: [{ foodItemId: 7, foodUnitId: 71, quantity: 2 }],
    });
    expect(Object.keys(request.request.body as object)).not.toContain('kcal');
    expect(Object.keys(request.request.body as object)).not.toContain('proteinG');

    request.flush(DETAIL);
    fixture.detectChanges();
  });

  it('muestra los totales, por porción y por 100 g final que devuelve el backend', () => {
    render();

    page.selected.set(DETAIL);
    fixture.detectChanges();

    const rendered = text();
    expect(rendered).toContain('166.7');
    expect(rendered).toContain('22.2');
    expect(rendered).toContain('1200');
    expect(rendered).toContain('300');
    expect(rendered).toContain('80 g');
    expect(rendered).toContain('calculado por el servidor');
  });

  it('carga el detalle al editar y parchea el FormArray con sus ingredientes', () => {
    render();

    page.edit(SUMMARY);
    const request = http.expectOne(
      (candidate) => candidate.url === '/api/recipes/5' && candidate.method === 'GET',
    );
    request.flush(DETAIL);
    fixture.detectChanges();

    expect(page.form.controls.title.value).toBe('Pollo al horno');
    expect(page.form.controls.portions.value).toBe(4);
    expect(page.form.controls.finalWeightG.value).toBe(720);
    expect(page.items.length).toBe(1);
    expect(page.items.at(0).getRawValue()).toEqual({
      foodItemId: 7,
      foodUnitId: 71,
      quantity: 2,
    });
    expect(page.editingRecipeId()).toBe(5);
  });
});
