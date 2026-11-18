import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FoodItem } from '../../core/api.models';
import { CatalogPage } from './catalog';

const SYSTEM_FOOD: FoodItem = {
  id: 1,
  userId: null,
  name: 'Pechuga de pollo',
  stateTag: 'Cocido',
  kcalPer100g: 165,
  proteinPer100g: 31,
  carbsPer100g: 0,
  fatPer100g: 3.6,
  quickGrams: [100, 150],
  createdAt: '2026-01-01T00:00:00Z',
  scope: 'SYSTEM',
  basis: 'PER_100_G',
  brand: null,
  units: [{ id: 11, foodItemId: 1, label: 'g', gramsEquivalent: 1, isDefault: true }],
};

const CUSTOM_FOOD: FoodItem = {
  id: 2,
  userId: 1,
  name: 'Avena casera',
  stateTag: 'Cocido',
  kcalPer100g: 380,
  proteinPer100g: 13,
  carbsPer100g: 67,
  fatPer100g: 6,
  quickGrams: [30, 50],
  createdAt: '2026-01-02T00:00:00Z',
  scope: 'CUSTOM',
  basis: 'PER_100_G',
  brand: '3B',
  units: [
    { id: 21, foodItemId: 2, label: 'taza', gramsEquivalent: 80, isDefault: true },
    { id: 22, foodItemId: 2, label: 'pieza', gramsEquivalent: null, isDefault: false },
  ],
};

describe('CatalogPage', () => {
  let fixture: ComponentFixture<CatalogPage>;
  let http: HttpTestingController;
  let page: CatalogPage;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [CatalogPage],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();

    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(CatalogPage);
    page = fixture.componentInstance;
  });

  afterEach(() => http.verify());

  function render(): void {
    fixture.detectChanges();
    http.expectOne((request) => request.url === '/api/foods' && request.method === 'GET').flush([
      SYSTEM_FOOD,
      CUSTOM_FOOD,
    ]);
    fixture.detectChanges();
  }

  function text(): string {
    return (fixture.nativeElement as HTMLElement).textContent ?? '';
  }

  function clickButton(label: string): void {
    const button = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button')).find(
      (candidate) => candidate.textContent?.trim() === label,
    );
    if (!button) {
      throw new Error(`No se encontró el botón "${label}"`);
    }
    button.click();
    fixture.detectChanges();
  }

  it('filtra sistema vs personalizados y solo muestra los alimentos del origen elegido', () => {
    render();

    expect(text()).toContain('Pechuga de pollo');
    expect(text()).toContain('Avena casera');

    clickButton('Sistema');
    expect(text()).toContain('Pechuga de pollo');
    expect(text()).not.toContain('Avena casera');

    clickButton('Personalizados');
    expect(text()).toContain('Avena casera');
    expect(text()).not.toContain('Pechuga de pollo');
  });

  it('crea un alimento CUSTOM con base explícita sin asumir gramos implícitos', () => {
    render();

    clickButton('Nuevo alimento personalizado');
    page.foodForm.patchValue({
      name: 'Arroz cocido',
      stateTag: 'Cocido',
      basis: 'PER_100_ML',
      kcalPer100g: 130,
      proteinPer100g: 2.7,
      carbsPer100g: 28,
      fatPer100g: 0.3,
    });
    page.saveFood();

    const request = http.expectOne(
      (candidate) => candidate.url === '/api/foods' && candidate.method === 'POST',
    );
    expect(request.request.body).toEqual({
      name: 'Arroz cocido',
      stateTag: 'Cocido',
      basis: 'PER_100_ML',
      kcalPer100g: 130,
      proteinPer100g: 2.7,
      carbsPer100g: 28,
      fatPer100g: 0.3,
    });
    expect(Object.keys(request.request.body as object)).not.toContain('gramsEquivalent');

    request.flush({ ...CUSTOM_FOOD, id: 3, name: 'Arroz cocido', basis: 'PER_100_ML' });
    fixture.detectChanges();

    expect(text()).toContain('Arroz cocido');
    expect(page.formOpen()).toBe(false);
  });

  it('advierte sobre unidades sin equivalencia y conserva gramsEquivalent null al enviarlas', () => {
    render();

    page.selectFood(CUSTOM_FOOD);
    fixture.detectChanges();

    expect(text()).toContain('Sin equivalencia definida — no se puede usar para cálculos');

    page.unitForm.patchValue({ label: 'cucharón', gramsEquivalent: null, isDefault: false });
    page.addUnit();

    const request = http.expectOne(
      (candidate) => candidate.url === '/api/foods/2/units' && candidate.method === 'POST',
    );
    expect(request.request.body).toEqual({
      label: 'cucharón',
      gramsEquivalent: null,
      isDefault: false,
    });

    request.flush({ id: 23, foodItemId: 2, label: 'cucharón', gramsEquivalent: null, isDefault: false });
    fixture.detectChanges();

    expect(page.units().some((unit) => unit.id === 23 && unit.gramsEquivalent === null)).toBe(true);
  });
});
