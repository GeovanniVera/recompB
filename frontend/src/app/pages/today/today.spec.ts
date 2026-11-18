import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import {
  DailySummary,
  FoodItem,
  MealEntry,
  RecipeSummary,
} from '../../core/api.models';
import { TodayPage } from './today';

const LUNCH_ENTRY = {
  id: 1,
  entryName: 'Pechuga/Fajitas Pollo 3B (Cocido)',
  foodItemId: 1,
  recipeId: null,
  grams: 150,
  kcal: 248,
  protein: 46.5,
  carbs: 0,
  fat: 5.4,
  isOffPlan: false,
  loggedTime: '13:05',
  mealType: 'LUNCH',
  sourceType: 'FOOD',
  quantity: 150,
  unitId: 3,
  unitLabel: 'g',
  gramsEquivalent: 1,
  loggedAt: '13:05:00',
  updatedAt: null,
} satisfies MealEntry;

const BREAKFAST_ENTRY: MealEntry = {
  ...LUNCH_ENTRY,
  id: 2,
  entryName: 'Avena con agua',
  foodItemId: null,
  recipeId: 5,
  grams: null,
  kcal: 320,
  protein: 20,
  carbs: 30,
  fat: 12,
  isOffPlan: true,
  loggedTime: '08:30',
  mealType: 'BREAKFAST',
  sourceType: 'RECIPE',
  quantity: null,
  unitId: null,
  unitLabel: null,
  gramsEquivalent: null,
  loggedAt: '08:30:00',
};

const SUMMARY: DailySummary = {
  date: '2026-11-16',
  isGymDay: true,
  waterMl: 250,
  waterTargetMl: 2950,
  targets: {
    tmb: 1643,
    tdee: 2431,
    targetKcal: 2139,
    minGreenKcal: 2032,
    maxGreenKcal: 2246,
    proteinGrams: 140,
    minGreenProtein: 126,
    carbsGrams: 269,
    fatGrams: 56,
    waterRestMl: 2450,
    waterGymMl: 2950,
  },
  consumed: { kcal: 248, protein: 46.5, carbs: 0, fat: 5.4 },
  remaining: { kcal: 1891, protein: 93.5, carbs: 269, fat: 50.6 },
  missingToTmb: 1395,
  inGreenMargin: false,
  cleanEatingPct: 100,
  entries: [LUNCH_ENTRY, BREAKFAST_ENTRY],
  planVersion: 1,
  hasPlan: true,
};

const FOOD: FoodItem = {
  id: 7,
  userId: null,
  name: 'Avena',
  stateTag: 'Cocido',
  kcalPer100g: 380,
  proteinPer100g: 13,
  carbsPer100g: 67,
  fatPer100g: 6,
  quickGrams: [30, 50],
  createdAt: '2026-01-01T00:00:00Z',
  scope: 'SYSTEM',
  basis: 'PER_100_G',
  units: [
    { id: 11, foodItemId: 7, label: 'pieza', gramsEquivalent: null, isDefault: false },
    { id: 12, foodItemId: 7, label: 'taza', gramsEquivalent: 80, isDefault: true },
  ],
};

const RECIPE: RecipeSummary = {
  id: 5,
  title: 'Pollo al horno',
  description: null,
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

describe('TodayPage', () => {
  let fixture: ComponentFixture<TodayPage>;
  let http: HttpTestingController;
  let page: TodayPage;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [TodayPage],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(TodayPage);
    page = fixture.componentInstance;
    page.date.set('2026-11-16');
  });

  afterEach(() => {
    http.verify();
  });

  function flushInitial(summary: DailySummary = SUMMARY): void {
    http.expectOne((request) => request.url.includes('/api/daily-logs/')).flush(summary);
    http.expectOne('/api/quick-plates').flush([]);
  }

  async function render(summary: DailySummary = SUMMARY): Promise<void> {
    fixture.detectChanges();
    flushInitial(summary);
    await fixture.whenStable();
    fixture.detectChanges();
  }

  function text(): string {
    return (fixture.nativeElement as HTMLElement).textContent ?? '';
  }

  it('muestra las calorías, el piso TMB y el aviso preventivo', async () => {
    await render();

    expect(text()).toContain('248');
    expect(text()).toContain('2139');
    expect(text()).toContain('Te faltan 1395 kcal');
    expect(text()).toContain('Pechuga/Fajitas Pollo 3B');
    expect(text()).toContain('250 ml');
  });

  it('no muestra el aviso cuando ya se alcanzó el piso TMB', async () => {
    await render({ ...SUMMARY, consumed: { ...SUMMARY.consumed, kcal: 1800 }, missingToTmb: 0 });

    expect(text()).not.toContain('Te faltan');
  });

  it('muestra Plan v2 cuando la fecha tiene plan con versión 2', async () => {
    await render({ ...SUMMARY, planVersion: 2, hasPlan: true });

    expect(text()).toContain('Plan v2');
    expect(text()).toContain('Con plan');
    expect(text()).not.toContain('Objetivos históricos no registrados');
  });

  it('sin plan oculta objetivos y barras, pero conserva entradas y agua', async () => {
    await render({
      ...SUMMARY,
      hasPlan: false,
      planVersion: null,
      targets: null,
      remaining: null,
    });

    const html = fixture.nativeElement as HTMLElement;
    expect(text()).toContain('Objetivos históricos no registrados para esta fecha');
    expect(text()).toContain('Pechuga/Fajitas Pollo 3B');
    expect(text()).toContain('250 ml');
    expect(text()).toContain('meta 2950 ml');

    expect(text()).not.toContain('2139');
    expect(text()).not.toContain('Piso vital');
    expect(text()).not.toContain('Te faltan');
    expect(html.querySelectorAll('.kcal').length).toBe(0);
    expect(html.querySelectorAll('.macro').length).toBe(0);
  });

  it('agrupa las entradas por comida y muestra el subtotal de cada bloque', async () => {
    await render();

    const groups = (fixture.nativeElement as HTMLElement).querySelectorAll('.meal-group');
    expect(groups.length).toBe(2);

    const byTitle = (label: string): string =>
      Array.from(groups)
        .find((group) => group.querySelector('.meal-group__title')?.textContent?.trim() === label)
        ?.querySelector('.meal-group__total')?.textContent ?? '';

    expect(text()).toContain('Desayuno');
    expect(text()).toContain('Comida');
    expect(byTitle('Comida')).toContain('248 kcal');
    expect(byTitle('Comida')).toContain('P 46.5');
    expect(byTitle('Desayuno')).toContain('320 kcal');
    expect(byTitle('Desayuno')).toContain('P 20');
  });

  it('bloquea una unidad sin gramos y publica la unidad válida sin cálculos locales', async () => {
    await render();

    page.openEntrySheet();
    page.selectFood(FOOD);
    page.entryForm.patchValue({ unitId: 11, quantity: 2, mealType: 'LUNCH', loggedAt: '12:30' });
    page.saveEntry();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(text()).toContain('sin equivalencia en gramos');
    http.expectNone((request) => request.url === '/api/daily-logs/2026-11-16/entries');

    page.entryForm.patchValue({ unitId: 12, quantity: 3 });
    page.saveEntry();

    const request = http.expectOne((candidate) =>
      candidate.url === '/api/daily-logs/2026-11-16/entries' && candidate.method === 'POST',
    );
    const body = request.request.body as Record<string, unknown>;
    expect(body['sourceType']).toBe('FOOD');
    expect(body['unitId']).toBe(12);
    expect(body['quantity']).toBe(3);
    expect(body['mealType']).toBe('LUNCH');
    expect(body['loggedAt']).toBe('12:30:00');
    expect(Object.keys(body)).not.toContain('kcal');
    expect(Object.keys(body)).not.toContain('protein');
    expect(Object.keys(body)).not.toContain('carbs');
    expect(Object.keys(body)).not.toContain('fat');
    request.flush(SUMMARY);
    await fixture.whenStable();
    fixture.detectChanges();
  });

  it('publica recetas con porciones y edita entradas con PUT', async () => {
    await render();

    page.openEntrySheet();
    page.setSourceType('RECIPE');
    http.expectOne('/api/recipes').flush([RECIPE]);
    fixture.detectChanges();

    page.entryForm.patchValue({ recipeId: 5, portionCount: 2, mealType: 'DINNER', loggedAt: '20:00' });
    page.saveEntry();

    const post = http.expectOne((candidate) =>
      candidate.url === '/api/daily-logs/2026-11-16/entries' && candidate.method === 'POST',
    );
    expect(post.request.body).toEqual({
      sourceType: 'RECIPE',
      recipeId: 5,
      portionCount: 2,
      mealType: 'DINNER',
      loggedAt: '20:00:00',
    });
    post.flush(SUMMARY);
    await fixture.whenStable();
    fixture.detectChanges();

    page.openEntrySheet(LUNCH_ENTRY);
    page.entryForm.patchValue({ mealType: 'DINNER', loggedAt: '21:10', quantity: 200 });
    page.saveEntry();

    const put = http.expectOne((candidate) =>
      candidate.url === '/api/daily-logs/2026-11-16/entries/1' && candidate.method === 'PUT',
    );
    expect(put.request.body).toEqual({
      mealType: 'DINNER',
      loggedAt: '21:10:00',
      quantity: 200,
    });
    put.flush(SUMMARY);
    await fixture.whenStable();
    fixture.detectChanges();
  });

  it('abre el cajón de hidratación y registra 250 ml con PATCH al día', async () => {
    await render();

    page.openWaterSheet();
    fixture.detectChanges();
    expect(page.waterSheetOpen()).toBe(true);

    const button = Array.from(
      (fixture.nativeElement as HTMLElement).querySelectorAll('.water-quick__btn'),
    ).find((candidate) => candidate.textContent?.trim() === '250 ml') as HTMLButtonElement | undefined;
    expect(button).toBeTruthy();
    button!.click();

    const patch = http.expectOne((candidate) =>
      candidate.url === '/api/daily-logs/2026-11-16' && candidate.method === 'PATCH',
    );
    expect(patch.request.body).toEqual({ addWaterMl: 250 });
    patch.flush(SUMMARY);
    await fixture.whenStable();
    fixture.detectChanges();

    expect(page.waterSheetOpen()).toBe(false);
  });
});
