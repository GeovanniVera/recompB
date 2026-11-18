import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { WritableSignal, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import {
  BodyMeasurement,
  CheckIn,
  FourteenDays,
  NutritionPlan,
  PeriodStats,
  Profile,
  Evaluation,
} from '../../core/api.models';
import { PlanStateService } from '../../core/plan-state.service';
import { AnalyticsPage } from './analytics';

const START = '2026-11-03';
const END = '2026-11-16';

function periodStats(start: string, end: string): PeriodStats {
  return {
    startDate: start,
    endDate: end,
    totalDays: 7,
    loggedDays: 5,
    avgKcal: 2100,
    avgProtein: 130,
    greenDaysCount: 5,
    greenDaysPct: 71,
    avgCleanEatingPct: 85,
  };
}

const FOURTEEN: FourteenDays = {
  startDate: START,
  endDate: END,
  summary: periodStats(START, END),
  points: [],
  previousWeek: periodStats(START, '2026-11-09'),
  currentWeek: periodStats('2026-11-10', END),
  deltas: { kcalDelta: 0, proteinDelta: 0, greenPctDelta: 0, cleanPctDelta: 0 },
};

const PROFILE = {
  id: 1,
  userId: 1,
  sex: 'MALE',
  age: 30,
  heightCm: 175,
  currentWeightKg: 75,
  gymDaysPerWeek: 4,
  activityFactor: 1.5,
  deficitPct: 0.1,
  proteinPerKg: 1.8,
  fatPerKg: 0.8,
  updatedAt: '2026-11-01T00:00:00Z',
  birthDate: null,
  requiresBirthDateUpdate: false,
  targets: {
    tmb: 1600,
    tdee: 2400,
    targetKcal: 2100,
    minGreenKcal: 1995,
    maxGreenKcal: 2205,
    proteinGrams: 135,
    minGreenProtein: 121,
    carbsGrams: 260,
    fatGrams: 60,
    waterRestMl: 2500,
    waterGymMl: 3000,
  },
} satisfies Profile;

const CHECK_IN: CheckIn = {
  id: 1,
  checkinDate: END,
  weightKg: 70,
  waistCm: 82,
  greenDaysPct: 71,
  cleanEatingPct: 85,
  note: null,
  createdAt: '2026-11-16T08:00:00Z',
};

const MEASUREMENT: BodyMeasurement = {
  id: 1,
  measuredOn: END,
  weightKg: 70,
  waistCm: 82,
  hipCm: null,
  bodyFatPct: null,
  note: null,
  source: 'MANUAL',
  createdAt: '2026-11-16T08:30:00Z',
};

function evaluation(overrides: Partial<Evaluation> = {}): Evaluation {
  return {
    id: 10,
    userId: 1,
    planId: 3,
    evaluatedOn: END,
    periodStart: START,
    periodEnd: END,
    evaluationStatus: 'MAINTAIN',
    weightStartAvg: 71,
    weightEndAvg: 70,
    weightChangePct: -1.4,
    adherencePct: 92,
    recommendation: 'Mantener el plan actual.',
    decision: 'PENDING',
    decidedAt: null,
    note: null,
    createdAt: '2026-11-16T09:00:00Z',
    ...overrides,
  };
}

const PROPOSAL = evaluation({
  id: 12,
  evaluationStatus: 'PROPOSE_ADJUSTMENT',
  recommendation: 'Reducir el objetivo calórico y crear una nueva versión del plan.',
});

describe('AnalyticsPage', () => {
  let fixture: ComponentFixture<AnalyticsPage>;
  let http: HttpTestingController;
  let page: AnalyticsPage;
  let refreshSpy: ReturnType<typeof vi.fn>;
  let activePlan: WritableSignal<NutritionPlan | null>;

  beforeEach(async () => {
    activePlan = signal<NutritionPlan | null>(null);
    refreshSpy = vi.fn(() => {
      activePlan.set({ version: 7, status: 'ACTIVE' } as unknown as NutritionPlan);
      return of(undefined);
    });

    await TestBed.configureTestingModule({
      imports: [AnalyticsPage],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: PlanStateService, useValue: { activePlan, refresh: refreshSpy } },
      ],
    }).compileComponents();

    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(AnalyticsPage);
    page = fixture.componentInstance;
  });

  afterEach(() => {
    http.verify();
  });

  function flushInitial(evaluations: Evaluation[] = []): void {
    http.expectOne((request) => request.url === '/api/analytics/14-days').flush(FOURTEEN);
    http.expectOne((request) => request.url === '/api/checkins').flush([]);
    http.expectOne((request) => request.url === '/api/body-measurements/latest').flush(MEASUREMENT);
    http
      .expectOne(
        (request) => request.method === 'GET' && request.url === '/api/body-measurements',
      )
      .flush([MEASUREMENT]);
    http
      .expectOne((request) => request.method === 'GET' && request.url === '/api/evaluations')
      .flush(evaluations);
    http.expectOne((request) => request.url === '/api/profile').flush(PROFILE);
  }

  async function render(evaluations: Evaluation[] = []): Promise<void> {
    fixture.detectChanges();
    flushInitial(evaluations);
    await fixture.whenStable();
    fixture.detectChanges();
  }

  function text(): string {
    return (fixture.nativeElement as HTMLElement).textContent ?? '';
  }

  function button(label: string): HTMLButtonElement {
    const found = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button')).find(
      (candidate) => candidate.textContent?.includes(label),
    );
    if (!found) {
      throw new Error(`No button containing "${label}"`);
    }
    return found;
  }

  it('registra una medición atrasada con el payload exacto y recarga latest + historial', async () => {
    await render();

    const past = '2026-10-20';
    page.measurementForm.patchValue({
      measuredOn: past,
      weightKg: 71.5,
      waistCm: 82,
      hipCm: 95,
      bodyFatPct: 18.4,
      note: 'Control atrasado',
    });
    page.submitMeasurement();

    const post = http.expectOne(
      (request) => request.method === 'POST' && request.url === '/api/body-measurements',
    );
    const body = post.request.body as Record<string, unknown>;
    expect(body).toEqual({
      measuredOn: past,
      weightKg: 71.5,
      waistCm: 82,
      hipCm: 95,
      bodyFatPct: 18.4,
      note: 'Control atrasado',
      source: 'MANUAL',
    });
    // No client-side calorie / deficit / macro math leaves this page.
    expect(Object.keys(body)).not.toContain('kcal');
    expect(Object.keys(body)).not.toContain('deficitPct');
    expect(Object.keys(body)).not.toContain('targetKcal');

    const backdated: BodyMeasurement = {
      ...MEASUREMENT,
      id: 2,
      measuredOn: past,
      weightKg: 71.5,
      waistCm: 82,
      hipCm: 95,
      bodyFatPct: 18.4,
      note: 'Control atrasado',
    };
    post.flush(backdated);
    http.expectOne((request) => request.url === '/api/body-measurements/latest').flush(backdated);
    http
      .expectOne((request) => request.method === 'GET' && request.url === '/api/body-measurements')
      .flush([MEASUREMENT, backdated]);
    await fixture.whenStable();
    fixture.detectChanges();

    // The history is rendered oldest -> newest, straight from the backend rows.
    expect(page.measurements().map((item) => item.measuredOn)).toEqual([past, END]);
    expect(text()).toContain('no sobrescribe las mediciones posteriores');
    expect(text()).toContain('71.5 kg');
  });

  it('muestra el estado y la recomendación de INSUFFICIENT_DATA sin botones de decisión', async () => {
    await render([
      evaluation({
        evaluationStatus: 'INSUFFICIENT_DATA',
        weightStartAvg: null,
        weightEndAvg: null,
        weightChangePct: null,
        adherencePct: null,
        recommendation: 'Registrá más días para poder evaluar.',
      }),
    ]);

    expect(text()).toContain('Datos insuficientes');
    expect(text()).toContain('Registrá más días para poder evaluar.');
    expect(text()).not.toContain('Aceptar ajuste y crear nueva versión del plan');
    expect(text()).not.toContain('Rechazar y mantener plan actual');
  });

  it('acepta una propuesta pendiente: publica ACCEPTED y refresca el plan', async () => {
    await render([PROPOSAL]);

    expect(text()).toContain('Proponer ajuste');
    button('Aceptar ajuste y crear nueva versión del plan').click();

    const post = http.expectOne(
      (request) =>
        request.method === 'POST' && request.url === '/api/evaluations/12/decision',
    );
    expect(post.request.body).toEqual({ decision: 'ACCEPTED' });
    post.flush({ ...PROPOSAL, decision: 'ACCEPTED' });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(refreshSpy).toHaveBeenCalledTimes(1);
    expect(text()).toContain('v7');
  });

  it('rechaza una propuesta pendiente: publica REJECTED y no refresca el plan', async () => {
    await render([PROPOSAL]);

    button('Rechazar y mantener plan actual').click();

    const post = http.expectOne(
      (request) =>
        request.method === 'POST' && request.url === '/api/evaluations/12/decision',
    );
    expect(post.request.body).toEqual({ decision: 'REJECTED' });
    post.flush({ ...PROPOSAL, decision: 'REJECTED' });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(refreshSpy).not.toHaveBeenCalled();
    expect(text()).toContain('Decisión: rechazada.');
  });

  it('no queda deuda de déficit: sin botón de aplicación ni 0.14 en el DOM', async () => {
    await render();

    page.weight.set('70');
    page.waist.set('82');
    page.submitCheckIn();

    const checkInPost = http.expectOne(
      (request) => request.method === 'POST' && request.url === '/api/checkins',
    );
    checkInPost.flush({
      checkIn: CHECK_IN,
      adjustmentSuggested: true,
      suggestedDeficitPct: 0.14,
      message: 'El servidor sugiere revisar el plan.',
    });
    http.expectOne((request) => request.url === '/api/analytics/14-days').flush(FOURTEEN);
    http.expectOne((request) => request.url === '/api/checkins').flush([CHECK_IN]);
    await fixture.whenStable();
    fixture.detectChanges();

    expect(text()).not.toContain('Aplicar déficit');
    expect(text()).not.toContain('0.14');
    expect(text()).toContain('Sugerencia informativa del servidor: 14%');
    http.expectNone((request) => request.method === 'PUT' && request.url === '/api/profile');
  });
});
