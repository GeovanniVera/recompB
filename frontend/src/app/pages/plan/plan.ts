import { Component, computed, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { apiMessage } from '../../core/api-error';
import {
  CreatePlanProposalRequest,
  DAILY_ACTIVITY_LEVELS,
  DailyActivityLevel,
  METABOLIC_EQUATIONS,
  MetabolicEquation,
  NUTRITION_MODALITIES,
  NutritionModality,
  NutritionPlan,
  TRAINING_INTENSITIES,
  TRAINING_TYPES,
  TrainingIntensity,
  TrainingType,
} from '../../core/api.models';
import { AuthService } from '../../core/auth.service';
import { formatDate } from '../../core/date.util';
import { NutritionPlanApi } from '../../core/nutrition-plan.api';
import { PlanStateService } from '../../core/plan-state.service';
import { ProfileApi } from '../../core/profile.api';
import { THEMES, Theme, ThemeService } from '../../core/theme.service';
import { minimumAge18 } from '../../core/validators';

interface Section {
  id: string;
  title: string;
  body: string;
}

interface DiffRow {
  label: string;
  before: string;
  after: string;
}

@Component({
  selector: 'app-plan',
  imports: [ReactiveFormsModule],
  templateUrl: './plan.html',
  styleUrl: './plan.css',
})
export class PlanPage {
  private readonly profileApi = inject(ProfileApi);
  private readonly planApi = inject(NutritionPlanApi);
  private readonly planState = inject(PlanStateService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly themeService = inject(ThemeService);
  private readonly fb = inject(FormBuilder);

  readonly themes = THEMES;
  readonly theme = this.themeService.theme;

  readonly profile = this.planState.profile;
  readonly activity = this.planState.activity;
  readonly activePlan = this.planState.activePlan;
  readonly loading = this.planState.loading;

  readonly error = signal<string | null>(null);
  readonly notice = signal<string | null>(null);
  readonly history = signal<NutritionPlan[]>([]);
  readonly proposal = signal<NutritionPlan | null>(null);
  readonly savingProfile = signal(false);
  readonly savingActivity = signal(false);
  readonly proposing = signal(false);
  readonly historyOpen = signal(false);

  readonly busy = computed(
    () => this.savingProfile() || this.savingActivity() || this.proposing(),
  );

  readonly supersededPlans = computed(() =>
    this.history().filter((plan) => plan.status === 'SUPERSEDED'),
  );

  readonly diff = computed<DiffRow[]>(() => {
    const before = this.activePlan();
    const after = this.proposal();
    if (before === null || after === null) {
      return [];
    }
    return [
      { label: 'Objetivo (kcal)', before: `${before.targetKcal}`, after: `${after.targetKcal}` },
      { label: 'Proteína', before: `${before.proteinG} g`, after: `${after.proteinG} g` },
      { label: 'Grasas', before: `${before.fatG} g`, after: `${after.fatG} g` },
      { label: 'Carbohidratos', before: `${before.carbsG} g`, after: `${after.carbsG} g` },
      {
        label: 'Factor de actividad',
        before: `${before.activityFactor}`,
        after: `${after.activityFactor}`,
      },
      { label: 'GER', before: `${before.gerKcal}`, after: `${after.gerKcal}` },
      { label: 'GET', before: `${before.getKcal}`, after: `${after.getKcal}` },
      {
        label: 'Ajuste energético',
        before: `${before.energyAdjustmentPct}%`,
        after: `${after.energyAdjustmentPct}%`,
      },
      {
        label: 'Advertencias',
        before: before.warnings.length > 0 ? before.warnings.join(' · ') : 'Ninguna',
        after: after.warnings.length > 0 ? after.warnings.join(' · ') : 'Ninguna',
      },
    ];
  });

  readonly profileForm = this.fb.nonNullable.group({
    heightCm: [170, [Validators.required, Validators.min(120), Validators.max(250)]],
    birthDate: ['', [Validators.required, minimumAge18]],
    currentWeightKg: [75, [Validators.required, Validators.min(35), Validators.max(300)]],
  });

  readonly activityForm = this.fb.nonNullable.group({
    dailyActivityLevel: ['MODERATE' as DailyActivityLevel, Validators.required],
    trainingDaysPerWeek: [3, [Validators.required, Validators.min(0), Validators.max(7)]],
    trainingMinutes: [60, [Validators.required, Validators.min(0), Validators.max(600)]],
    trainingIntensity: ['MODERATE' as TrainingIntensity, Validators.required],
    trainingType: ['MIXED' as TrainingType, Validators.required],
  });

  readonly planForm = this.fb.nonNullable.group({
    modality: ['RECOMPOSITION' as NutritionModality, Validators.required],
    equation: ['MIFFLIN_ST_JEOR' as MetabolicEquation, Validators.required],
    changeReason: [''],
  });

  readonly modalities = NUTRITION_MODALITIES;
  readonly equations = METABOLIC_EQUATIONS;
  readonly activityLevels = DAILY_ACTIVITY_LEVELS;
  readonly intensities = TRAINING_INTENSITIES;
  readonly trainingTypes = TRAINING_TYPES;

  private readonly labels: Record<string, string> = {
    DRAFT: 'Borrador',
    ACTIVE: 'Activo',
    SUPERSEDED: 'Superado',
    CANCELLED: 'Cancelado',
    MALE: 'Hombre',
    FEMALE: 'Mujer',
    SEDENTARY: 'Sedentario',
    LIGHT: 'Ligero',
    MODERATE: 'Moderado',
    VERY_ACTIVE: 'Muy activo',
    LEGACY: 'Legacy',
    LOW: 'Bajo',
    HIGH: 'Alto',
    STRENGTH: 'Fuerza',
    CARDIO: 'Cardio',
    MIXED: 'Mixto',
    NONE: 'Ninguno',
    RECOMPOSITION: 'Recomposición',
    FAT_LOSS: 'Pérdida de grasa',
    BULKING: 'Volumen',
    MAINTENANCE: 'Mantenimiento',
    MIFFLIN_ST_JEOR: 'Mifflin-St Jeor',
    HARRIS_BENEDICT: 'Harris-Benedict',
  };

  readonly openSection = signal<string | null>('active');

  readonly sections: readonly Section[] = [
    {
      id: 'active',
      title: 'Plan activo y versiones',
      body: 'Cada propuesta confirmada queda guardada como una versión. El plan activo es el que usan las metas de hoy; las versiones anteriores quedan en el historial como referencia.',
    },
    {
      id: 'ger',
      title: 'GER · Gasto en reposo',
      body: 'Es lo que tu cuerpo quema en reposo absoluto. El backend lo calcula con la ecuación elegida y tus datos de esa versión.',
    },
    {
      id: 'activity',
      title: 'Factor de actividad',
      body: 'Multiplica el GER según tu rutina real. Al confirmar un plan se guarda una instantánea de la actividad para que el cálculo original no cambie si luego editas tu perfil.',
    },
    {
      id: 'get',
      title: 'GET · Gasto diario',
      body: 'GER × factor de actividad. Es el punto de partida sobre el que se aplica el ajuste energético de la modalidad.',
    },
    {
      id: 'adjustment',
      title: 'Ajuste energético',
      body: 'Recorte o excedente aplicado al GET según la modalidad. Lo define el servidor al crear la propuesta; aquí solo se compara antes y después.',
    },
    {
      id: 'protein',
      title: 'Proteína',
      body: 'Se calcula sobre el peso de referencia de la versión. Es el macro que protege músculo cuando hay déficit.',
    },
    {
      id: 'fat',
      title: 'Grasas',
      body: 'Se calculan sobre el peso de referencia para sostener hormonas y saciedad.',
    },
    {
      id: 'carbs',
      title: 'Carbohidratos',
      body: 'Son las calorías que quedan después de proteína y grasa. No se editan a mano: salen del cálculo del backend.',
    },
  ];

  ngOnInit(): void {
    this.planState.ensureLoaded().subscribe({
      next: () => this.syncForms(),
      error: (error: unknown) => {
        this.error.set(apiMessage(error, 'No pudimos cargar tu plan.'));
      },
    });
    this.loadHistory();
  }

  label(value: string): string {
    return this.labels[value] ?? value;
  }

  formatDateLabel(iso: string | null): string {
    return iso === null ? '—' : formatDate(iso.slice(0, 10));
  }

  toggleSection(id: string): void {
    this.openSection.set(this.openSection() === id ? null : id);
  }

  toggleHistory(): void {
    this.historyOpen.update((open) => !open);
  }

  saveProfile(): void {
    if (this.busy() || this.profileForm.invalid) {
      this.profileForm.markAllAsTouched();
      return;
    }
    const raw = this.profileForm.getRawValue();
    this.savingProfile.set(true);
    this.error.set(null);
    this.notice.set(null);

    this.profileApi
      .update({
        heightCm: raw.heightCm,
        birthDate: raw.birthDate,
        currentWeightKg: raw.currentWeightKg,
      })
      .subscribe({
        next: (profile) => {
          this.planState.setProfile(profile);
          this.savingProfile.set(false);
          this.notice.set('Tus datos físicos quedaron guardados.');
        },
        error: (error: unknown) => {
          this.savingProfile.set(false);
          this.error.set(apiMessage(error, 'No pudimos guardar tus datos físicos.'));
        },
      });
  }

  saveActivity(): void {
    if (this.busy() || this.activityForm.invalid) {
      this.activityForm.markAllAsTouched();
      return;
    }
    const raw = this.activityForm.getRawValue();
    this.savingActivity.set(true);
    this.error.set(null);
    this.notice.set(null);

    this.profileApi
      .updateActivity({
        dailyActivityLevel: raw.dailyActivityLevel,
        trainingDaysPerWeek: raw.trainingDaysPerWeek,
        trainingMinutes: raw.trainingMinutes,
        trainingIntensity: raw.trainingIntensity,
        trainingType: raw.trainingType,
      })
      .subscribe({
        next: (activity) => {
          this.planState.setActivity(activity);
          this.savingActivity.set(false);
          this.notice.set('Tu actividad quedó guardada.');
        },
        error: (error: unknown) => {
          this.savingActivity.set(false);
          this.error.set(apiMessage(error, 'No pudimos guardar tu actividad.'));
        },
      });
  }

  createProposal(): void {
    if (this.busy() || this.planForm.invalid) {
      this.planForm.markAllAsTouched();
      return;
    }
    const raw = this.planForm.getRawValue();
    const profile = this.profile();
    const activity = this.activity();
    const changeReason = raw.changeReason.trim();

    // The server owns all calorie and macro math. We only forward stored inputs.
    const payload: CreatePlanProposalRequest = {
      modality: raw.modality,
      equation: raw.equation,
      changeReason: changeReason === '' ? undefined : changeReason,
      sex: profile?.sex,
      birthDate: profile?.birthDate ?? undefined,
      weightReferenceKg: profile?.currentWeightKg,
      heightCm: profile?.heightCm,
      dailyActivityLevel: activity?.dailyActivityLevel,
      trainingDaysPerWeek: activity?.trainingDaysPerWeek,
      trainingMinutes: activity?.trainingMinutes,
      trainingIntensity: activity?.trainingIntensity,
      trainingType: activity?.trainingType,
    };

    this.proposing.set(true);
    this.error.set(null);
    this.notice.set(null);
    this.planApi.createProposal(payload).subscribe({
      next: (proposal) => {
        this.proposing.set(false);
        this.proposal.set(proposal);
      },
      error: (error: unknown) => {
        this.proposing.set(false);
        this.error.set(apiMessage(error, 'No pudimos generar la propuesta. Intenta de nuevo.'));
      },
    });
  }

  confirmProposal(): void {
    const proposal = this.proposal();
    if (proposal === null || this.busy()) {
      return;
    }
    const changeReason = this.planForm.getRawValue().changeReason.trim();
    this.proposing.set(true);
    this.error.set(null);

    this.planApi
      .confirmProposal(
        proposal.id,
        changeReason === '' ? undefined : changeReason,
      )
      .subscribe({
        next: (plan: NutritionPlan) => {
          this.planState.setActivePlan(plan);
          this.proposal.set(null);
          this.proposing.set(false);
          this.notice.set('Plan confirmado. Ya es tu versión activa.');
          this.loadHistory();
        },
        error: (error: unknown) => {
          this.proposing.set(false);
          this.error.set(apiMessage(error, 'No pudimos confirmar el plan. Intenta de nuevo.'));
        },
      });
  }

  rejectProposal(): void {
    const proposal = this.proposal();
    if (proposal === null || this.busy()) {
      return;
    }
    this.proposing.set(true);
    this.error.set(null);

    this.planApi.rejectProposal(proposal.id).subscribe({
      next: () => {
        this.proposing.set(false);
        this.proposal.set(null);
        this.notice.set('Descartamos la propuesta. Puedes corregir los datos y generar otra.');
      },
      error: (error: unknown) => {
        this.proposing.set(false);
        this.error.set(apiMessage(error, 'No pudimos descartar la propuesta. Intenta de nuevo.'));
      },
    });
  }

  /** Keeps the form untouched so the user can adjust the rejected proposal. */
  correct(): void {
    this.proposal.set(null);
    this.error.set(null);
    this.notice.set(null);
  }

  goToOnboarding(): void {
    void this.router.navigate(['/onboarding']);
  }

  setTheme(theme: Theme): void {
    this.themeService.setTheme(theme);
  }

  logout(): void {
    this.auth.logout();
    void this.router.navigate(['/login']);
  }

  private loadHistory(): void {
    this.planApi.getHistory().subscribe({
      next: (plans) => this.history.set(plans),
      error: (error: unknown) => {
        this.error.set(apiMessage(error, 'No pudimos cargar el historial de versiones.'));
      },
    });
  }

  private syncForms(): void {
    const profile = this.profile();
    if (profile !== null) {
      this.profileForm.patchValue({
        heightCm: profile.heightCm,
        birthDate: profile.birthDate ?? '',
        currentWeightKg: profile.currentWeightKg,
      });
    }
    const activity = this.activity();
    if (activity !== null) {
      this.activityForm.patchValue({
        dailyActivityLevel: activity.dailyActivityLevel,
        trainingDaysPerWeek: activity.trainingDaysPerWeek,
        trainingMinutes: activity.trainingMinutes,
        trainingIntensity: activity.trainingIntensity,
        trainingType: activity.trainingType,
      });
    }
  }
}
