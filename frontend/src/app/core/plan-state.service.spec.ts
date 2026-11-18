import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { ActivityProfile, NutritionPlan, Profile, Targets } from './api.models';
import { NutritionPlanApi } from './nutrition-plan.api';
import { PlanStateService } from './plan-state.service';
import { ProfileApi } from './profile.api';

const TARGETS: Targets = {
  tmb: 1600,
  tdee: 2368,
  targetKcal: 2084,
  minGreenKcal: 1980,
  maxGreenKcal: 2188,
  proteinGrams: 150,
  minGreenProtein: 135,
  carbsGrams: 230,
  fatGrams: 60,
  waterRestMl: 2450,
  waterGymMl: 2950,
};

const PROFILE: Profile = {
  id: 1,
  userId: 1,
  sex: 'MALE',
  age: 30,
  heightCm: 175,
  currentWeightKg: 75,
  gymDaysPerWeek: 4,
  activityFactor: 1.48,
  deficitPct: 0.12,
  proteinPerKg: 2,
  fatPerKg: 0.8,
  updatedAt: '2026-11-18T10:00:00Z',
  targets: TARGETS,
  birthDate: '1996-01-01',
  requiresBirthDateUpdate: false,
};

const ACTIVITY: ActivityProfile = {
  id: 2,
  userId: 1,
  dailyActivityLevel: 'MODERATE',
  trainingDaysPerWeek: 4,
  trainingMinutes: 60,
  trainingIntensity: 'MODERATE',
  trainingType: 'MIXED',
  validFrom: '2026-11-18',
  validTo: null,
  current: true,
  createdAt: '2026-11-18T10:00:00Z',
};

const ACTIVE_PLAN: NutritionPlan = {
  id: 3,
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
};

const profileGet = vi.fn(() => of(PROFILE));
const activityGet = vi.fn(() => of(ACTIVITY));
const activePlanGet = vi.fn(() => of<NutritionPlan | null>(ACTIVE_PLAN));
const historyGet = vi.fn(() => of<NutritionPlan[]>([]));

describe('PlanStateService', () => {
  let service: PlanStateService;

  beforeEach(() => {
    profileGet.mockClear();
    activityGet.mockClear();
    activePlanGet.mockClear();
    historyGet.mockClear();
    profileGet.mockReturnValue(of(PROFILE));
    activePlanGet.mockReturnValue(of<NutritionPlan | null>(ACTIVE_PLAN));

    TestBed.configureTestingModule({
      providers: [
        {
          provide: ProfileApi,
          useValue: {
            get: profileGet,
            getActivity: activityGet,
            update: vi.fn(),
            updateActivity: vi.fn(),
          },
        },
        {
          provide: NutritionPlanApi,
          useValue: {
            getActivePlan: activePlanGet,
            getHistory: historyGet,
            createProposal: vi.fn(),
            confirmProposal: vi.fn(),
            rejectProposal: vi.fn(),
            getById: vi.fn(),
          },
        },
      ],
    });
    service = TestBed.inject(PlanStateService);
  });

  it('cachea la carga compartida entre dos suscriptores', () => {
    service.ensureLoaded().subscribe();
    service.ensureLoaded().subscribe();

    expect(profileGet).toHaveBeenCalledTimes(1);
    expect(activityGet).toHaveBeenCalledTimes(1);
    expect(activePlanGet).toHaveBeenCalledTimes(1);
    expect(service.profile()).toEqual(PROFILE);
    expect(service.activity()).toEqual(ACTIVITY);
    expect(service.activePlan()).toEqual(ACTIVE_PLAN);
    expect(service.loading()).toBe(false);
  });

  it('refresca haciendo una nueva carga', () => {
    service.ensureLoaded().subscribe();
    service.refresh().subscribe();

    expect(profileGet).toHaveBeenCalledTimes(2);
  });

  it('necesita onboarding si el perfil pide actualizar la fecha de nacimiento', () => {
    profileGet.mockReturnValue(of({ ...PROFILE, requiresBirthDateUpdate: true }));

    service.ensureLoaded().subscribe();

    expect(service.needsOnboarding()).toBe(true);
  });

  it('necesita onboarding si no hay plan activo', () => {
    activePlanGet.mockReturnValue(of(null));

    service.ensureLoaded().subscribe();

    expect(service.needsOnboarding()).toBe(true);
  });

  it('no necesita onboarding con perfil completo y plan activo', () => {
    service.ensureLoaded().subscribe();

    expect(service.needsOnboarding()).toBe(false);
  });

  it('setActivePlan cambia el estado calculado de onboarding', () => {
    service.ensureLoaded().subscribe();
    expect(service.needsOnboarding()).toBe(false);

    service.setActivePlan(null);
    expect(service.needsOnboarding()).toBe(true);

    service.setActivePlan(ACTIVE_PLAN);
    expect(service.needsOnboarding()).toBe(false);
  });

  it('propaga errores no-404 del plan activo e invalida la caché para reintentar', () => {
    for (const status of [503, 0]) {
      // Start each cycle with a fresh cached load (no HTTP until subscription).
      service.refresh();
      activePlanGet.mockReturnValue(throwError(() => new HttpErrorResponse({ status })));

      let captured: unknown = null;
      service.ensureLoaded().subscribe({ error: (value) => (captured = value) });

      expect(captured).toBeInstanceOf(HttpErrorResponse);
      expect((captured as HttpErrorResponse).status).toBe(status);
      expect(service.loading()).toBe(false);

      const callsBeforeRetry = activePlanGet.mock.calls.length;
      activePlanGet.mockReturnValue(of<NutritionPlan | null>(ACTIVE_PLAN));
      service.ensureLoaded().subscribe();

      expect(activePlanGet.mock.calls.length).toBeGreaterThan(callsBeforeRetry);
      expect(service.activePlan()).toEqual(ACTIVE_PLAN);
      expect(service.needsOnboarding()).toBe(false);
    }
  });
});
