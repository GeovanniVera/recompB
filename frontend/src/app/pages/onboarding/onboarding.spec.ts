import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { ActivityProfile, NutritionPlan, Profile, Targets } from '../../core/api.models';
import { Onboarding } from './onboarding';

const TARGETS: Targets = {
  tmb: 1500,
  tdee: 2200,
  targetKcal: 1936,
  minGreenKcal: 1839,
  maxGreenKcal: 2033,
  proteinGrams: 136,
  minGreenProtein: 122,
  carbsGrams: 210,
  fatGrams: 54,
  waterRestMl: 2300,
  waterGymMl: 2800,
};

const PROFILE: Profile = {
  id: 1,
  userId: 1,
  sex: 'FEMALE',
  age: 36,
  heightCm: 168,
  currentWeightKg: 68,
  gymDaysPerWeek: 4,
  activityFactor: 1.48,
  deficitPct: 0.12,
  proteinPerKg: 2,
  fatPerKg: 0.8,
  updatedAt: '2026-11-18T10:00:00Z',
  targets: TARGETS,
  birthDate: '1990-01-01',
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

/** Values only the backend would produce, deliberately different from any local estimate. */
const PROPOSAL: NutritionPlan = {
  id: 55,
  userId: 1,
  version: null,
  status: 'DRAFT',
  modality: 'RECOMPOSITION',
  equation: 'MIFFLIN_ST_JEOR',
  sexUsed: 'FEMALE',
  ageAtCalculation: 36,
  weightReferenceKg: 68,
  heightCm: 168,
  gerKcal: 1499,
  activityFactor: 1.55,
  getKcal: 2323,
  energyAdjustmentPct: -12,
  targetKcal: 2222,
  proteinG: 155,
  fatG: 77,
  carbsG: 288,
  activitySnapshot: {},
  calculationParameters: {},
  warnings: ['Peso de referencia estimado.'],
  changeReason: 'ONBOARDING',
  validFrom: null,
  validTo: null,
  createdAt: '2026-11-18T10:00:00Z',
};

const CONFIRMED: NutritionPlan = { ...PROPOSAL, id: 55, version: 1, status: 'ACTIVE' };

describe('Onboarding', () => {
  let fixture: ComponentFixture<Onboarding>;
  let http: HttpTestingController;
  let router: Router;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [Onboarding],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();

    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigate').mockResolvedValue(true);
    fixture = TestBed.createComponent(Onboarding);
    fixture.detectChanges();
  });

  afterEach(() => {
    http.verify();
    vi.restoreAllMocks();
  });

  async function advanceToProposal(): Promise<void> {
    const component = fixture.componentInstance;
    component.form.patchValue({
      sex: 'FEMALE',
      birthDate: '1990-01-01',
      heightCm: 168,
      weightKg: 68,
    });
    component.next();
    fixture.detectChanges();
    expect(component.step()).toBe(2);

    component.next();
    fixture.detectChanges();
    expect(component.step()).toBe(3);

    component.next();
    fixture.detectChanges();
  }

  /** Flushes the four-step chain in order and returns the proposal request body. */
  function flushProposalChain(): Record<string, unknown> {
    http.expectOne('/api/profile').flush(PROFILE);
    http.expectOne('/api/activity-profile').flush(ACTIVITY);

    const request = http.expectOne('/api/nutrition-plans/proposals');
    expect(request.request.method).toBe('POST');
    const body = request.request.body as Record<string, unknown>;
    request.flush(PROPOSAL);
    return body;
  }

  async function settledText(): Promise<string> {
    await fixture.whenStable();
    fixture.detectChanges();
    return (fixture.nativeElement as HTMLElement).textContent ?? '';
  }

  it('bloquea el avance y muestra el error si la fecha de nacimiento es menor de 18', async () => {
    const component = fixture.componentInstance;
    component.form.patchValue({ birthDate: '2012-01-01' });

    const submit = (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>(
      'button[type="submit"]',
    );
    expect(submit).not.toBeNull();
    submit?.click();
    fixture.detectChanges();

    const text = await settledText();
    expect(component.step()).toBe(1);
    expect(text).toContain('Debes tener al menos 18 años');
  });

  it('muestra los macros del backend y confirma la propuesta', async () => {
    await advanceToProposal();
    const body = flushProposalChain();

    // The client sends inputs only: no locally computed calories or macros.
    expect(Object.keys(body)).not.toContain('targetKcal');
    expect(Object.keys(body)).not.toContain('proteinG');
    expect(Object.keys(body)).not.toContain('fatG');
    expect(Object.keys(body)).not.toContain('carbsG');
    expect(body['weightReferenceKg']).toBe(68);

    let text = await settledText();
    expect(fixture.componentInstance.step()).toBe(4);
    expect(text).toContain('2222');
    expect(text).toContain('155');
    expect(text).toContain('77');
    expect(text).toContain('288');
    expect(text).toContain('Peso de referencia estimado.');

    fixture.componentInstance.confirm();

    const confirmRequest = http.expectOne('/api/nutrition-plans/55/confirm');
    expect(confirmRequest.request.method).toBe('POST');
    confirmRequest.flush(CONFIRMED);
    http.expectOne('/api/profile').flush(PROFILE);

    text = await settledText();
    expect(router.navigate).toHaveBeenCalledWith(['/today']);
    expect(text).toContain('2222');
  });

  it('rechaza la propuesta y vuelve al paso 3', async () => {
    await advanceToProposal();
    flushProposalChain();
    await settledText();

    fixture.componentInstance.reject();

    const rejectRequest = http.expectOne('/api/nutrition-plans/55/reject');
    expect(rejectRequest.request.method).toBe('POST');
    rejectRequest.flush({});

    const text = await settledText();
    expect(fixture.componentInstance.step()).toBe(3);
    expect(fixture.componentInstance.proposal()).toBeNull();
    expect(text).toContain('Descartamos la propuesta');
  });
});
