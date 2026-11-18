import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CreatePlanProposalRequest, NutritionPlan } from './api.models';
import { NutritionPlanApi } from './nutrition-plan.api';

function plan(overrides: Partial<NutritionPlan> = {}): NutritionPlan {
  return {
    id: 10,
    userId: 1,
    version: 1,
    status: 'ACTIVE',
    modality: 'RECOMPOSITION',
    equation: 'MIFFLIN_ST_JEOR',
    sexUsed: 'MALE',
    ageAtCalculation: 30,
    weightReferenceKg: 75,
    heightCm: 175,
    gerKcal: 1600,
    activityFactor: 1.48,
    getKcal: 2368,
    energyAdjustmentPct: -12,
    targetKcal: 2084,
    proteinG: 150,
    fatG: 60,
    carbsG: 230,
    activitySnapshot: {},
    calculationParameters: {},
    warnings: [],
    changeReason: null,
    validFrom: '2026-11-18',
    validTo: null,
    createdAt: '2026-11-18T10:00:00Z',
    ...overrides,
  };
}

describe('NutritionPlanApi', () => {
  let api: NutritionPlanApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    api = TestBed.inject(NutritionPlanApi);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('crea una propuesta con POST a /proposals', () => {
    const payload: CreatePlanProposalRequest = {
      modality: 'FAT_LOSS',
      equation: 'HARRIS_BENEDICT',
      changeReason: 'cambio de peso',
    };
    let received: NutritionPlan | undefined;
    api.createProposal(payload).subscribe((value) => (received = value));

    const request = http.expectOne('/api/nutrition-plans/proposals');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual(payload);

    const expected = plan({ id: 77, status: 'DRAFT', version: null });
    request.flush(expected);
    expect(received).toEqual(expected);
  });

  it('confirma enviando changeReason cuando se proporciona', () => {
    let received: NutritionPlan | undefined;
    api.confirmProposal(7, 'ajuste').subscribe((value) => (received = value));

    const request = http.expectOne('/api/nutrition-plans/7/confirm');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ changeReason: 'ajuste' });

    const expected = plan({ id: 7, changeReason: 'ajuste' });
    request.flush(expected);
    expect(received).toEqual(expected);
  });

  it('confirma sin cuerpo cuando no hay changeReason', () => {
    api.confirmProposal(8).subscribe();

    const request = http.expectOne('/api/nutrition-plans/8/confirm');
    expect(request.request.method).toBe('POST');
    expect(request.request.body == null).toBe(true);
    request.flush(plan({ id: 8 }));
  });

  it('rechaza mapeado a undefined sin importar el cuerpo', () => {
    let received: unknown = 'sin-valor';
    api.rejectProposal(9).subscribe((value) => (received = value));

    const request = http.expectOne('/api/nutrition-plans/9/reject');
    expect(request.request.method).toBe('POST');
    request.flush({ cualquier: 'cuerpo' });
    expect(received).toBeUndefined();
  });

  it('obtiene el plan activo', () => {
    let received: NutritionPlan | undefined;
    api.getActivePlan().subscribe((value) => (received = value));

    const request = http.expectOne('/api/nutrition-plans/active');
    expect(request.request.method).toBe('GET');
    const expected = plan();
    request.flush(expected);
    expect(received).toEqual(expected);
  });

  it('obtiene el historial como arreglo', () => {
    let received: NutritionPlan[] | undefined;
    api.getHistory().subscribe((value) => (received = value));

    const request = http.expectOne('/api/nutrition-plans/history');
    expect(request.request.method).toBe('GET');
    const expected = [plan(), plan({ id: 11, version: 2, status: 'SUPERSEDED' })];
    request.flush(expected);
    expect(received).toEqual(expected);
    expect(received?.length).toBe(2);
  });

  it('obtiene un plan por id', () => {
    let received: NutritionPlan | undefined;
    api.getById(42).subscribe((value) => (received = value));

    const request = http.expectOne('/api/nutrition-plans/42');
    expect(request.request.method).toBe('GET');
    const expected = plan({ id: 42 });
    request.flush(expected);
    expect(received).toEqual(expected);
  });
});
