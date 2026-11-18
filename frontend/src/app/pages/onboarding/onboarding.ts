import { Component, inject, signal } from '@angular/core';
import { AbstractControl, FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { catchError, of, switchMap, tap } from 'rxjs';
import { apiMessage } from '../../core/api-error';
import { todayIso } from '../../core/date.util';
import {
  DailyActivityLevel,
  MetabolicEquation,
  NutritionModality,
  NutritionPlan,
  SEXES,
  Sex,
  TRAINING_INTENSITIES,
  TRAINING_TYPES,
  TrainingIntensity,
  TrainingType,
} from '../../core/api.models';
import { NutritionPlanApi } from '../../core/nutrition-plan.api';
import { PlanStateService } from '../../core/plan-state.service';
import { ProfileApi } from '../../core/profile.api';
import { minimumAge18 } from '../../core/validators';

@Component({
  selector: 'app-onboarding',
  imports: [ReactiveFormsModule],
  templateUrl: './onboarding.html',
  styleUrl: './onboarding.css',
})
export class Onboarding {
  private readonly fb = inject(FormBuilder);
  private readonly profileApi = inject(ProfileApi);
  private readonly planApi = inject(NutritionPlanApi);
  private readonly planState = inject(PlanStateService);
  private readonly router = inject(Router);

  readonly step = signal(1);
  readonly busy = signal(false);
  readonly error = signal<string | null>(null);
  readonly info = signal<string | null>(null);
  readonly proposal = signal<NutritionPlan | null>(null);

  readonly steps = [1, 2, 3, 4, 5];

  readonly sexes = SEXES;
  readonly intensities = TRAINING_INTENSITIES;
  readonly trainingTypes = TRAINING_TYPES;

  /** Real-life NEAT scenarios; the backend LEGACY value is intentionally excluded. */
  readonly activityChoices: ReadonlyArray<{
    value: DailyActivityLevel;
    title: string;
    description: string;
  }> = [
    {
      value: 'SEDENTARY',
      title: 'Sedentario',
      description: 'Trabajo sentado y me muevo poco.',
    },
    {
      value: 'LIGHT',
      title: 'Ligero',
      description: 'Camino ratos sueltos y hago tareas ligeras.',
    },
    {
      value: 'MODERATE',
      title: 'Moderado',
      description: 'Camino varias veces al día y estoy seguido en movimiento.',
    },
    {
      value: 'ACTIVE',
      title: 'Activo',
      description: 'Camino mucho o tengo un trabajo físico.',
    },
    {
      value: 'VERY_ACTIVE',
      title: 'Muy activo',
      description: 'Me muevo o entreno físicamente casi todo el día.',
    },
  ];

  readonly trainingDays = [0, 1, 2, 3, 4, 5, 6, 7] as const;

  readonly modalityChoices: ReadonlyArray<{
    value: NutritionModality;
    title: string;
    description: string;
  }> = [
    {
      value: 'RECOMPOSITION',
      title: 'Recomposición',
      description: 'Gana músculo y baja grasa al mismo tiempo.',
    },
    {
      value: 'FAT_LOSS',
      title: 'Pérdida de grasa',
      description: 'Baja de peso cuidando tu masa magra.',
    },
    {
      value: 'BULKING',
      title: 'Volumen',
      description: 'Sube de peso ganando músculo y fuerza.',
    },
    {
      value: 'MAINTENANCE',
      title: 'Mantenimiento',
      description: 'Conserva tu peso y tu composición actual.',
    },
  ];

  readonly equationChoices: ReadonlyArray<{
    value: MetabolicEquation;
    title: string;
    description: string;
  }> = [
    {
      value: 'MIFFLIN_ST_JEOR',
      title: 'Mifflin-St Jeor',
      description: 'La más usada: buena base para la mayoría de las personas.',
    },
    {
      value: 'HARRIS_BENEDICT',
      title: 'Harris-Benedict',
      description: 'La clásica, útil si prefieres su fórmula tradicional.',
    },
  ];

  private readonly labels: Record<string, string> = {
    MALE: 'Hombre',
    FEMALE: 'Mujer',
    SEDENTARY: 'Sedentario',
    LIGHT: 'Ligero',
    MODERATE: 'Moderado',
    ACTIVE: 'Activo',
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

  label(value: string): string {
    return this.labels[value] ?? value;
  }

  readonly form = this.fb.nonNullable.group({
    sex: ['MALE' as Sex, Validators.required],
    birthDate: ['', [Validators.required, minimumAge18]],
    heightCm: [170, [Validators.required, Validators.min(120), Validators.max(250)]],
    weightKg: [75, [Validators.required, Validators.min(35), Validators.max(300)]],
    dailyActivityLevel: ['MODERATE' as DailyActivityLevel, Validators.required],
    trainingDaysPerWeek: [3, [Validators.required, Validators.min(0), Validators.max(7)]],
    trainingMinutes: [60, [Validators.required, Validators.min(0), Validators.max(600)]],
    trainingIntensity: ['MODERATE' as TrainingIntensity, Validators.required],
    trainingType: ['MIXED' as TrainingType, Validators.required],
    modality: ['RECOMPOSITION' as NutritionModality, Validators.required],
    equation: ['MIFFLIN_ST_JEOR' as MetabolicEquation, Validators.required],
  });

  /** Previous day count, used to restore defaults when leaving the "no training" case. */
  private lastTrainingDays = 3;

  /** Display-only age from the birthDate control; the validator stays authoritative. */
  displayAge(): number | null {
    const iso = this.form.controls.birthDate.value;
    const birth = /^(\d{4})-(\d{2})-(\d{2})$/.exec(iso);
    const today = /^(\d{4})-(\d{2})-(\d{2})$/.exec(todayIso());
    if (birth === null || today === null) {
      return null;
    }
    let age = Number(today[1]) - Number(birth[1]);
    if (
      Number(today[2]) < Number(birth[2]) ||
      (Number(today[2]) === Number(birth[2]) && Number(today[3]) < Number(birth[3]))
    ) {
      age -= 1;
    }
    return age >= 0 ? age : null;
  }

  /** Keeps the dependent training fields coherent with the chosen day count. */
  onTrainingDaysChange(): void {
    const days = this.form.controls.trainingDaysPerWeek.value;
    if (days === 0) {
      this.form.patchValue({ trainingMinutes: 0, trainingType: 'NONE' as TrainingType });
    } else if (this.lastTrainingDays === 0) {
      this.form.patchValue({
        trainingMinutes: 60,
        trainingIntensity: 'MODERATE' as TrainingIntensity,
        trainingType: 'MIXED' as TrainingType,
      });
    }
    this.lastTrainingDays = days;
  }

  next(): void {
    const step = this.step();
    if (step >= 5 || this.busy()) {
      return;
    }
    const controls = this.stepControls(step);
    if (controls.some((control) => control.invalid)) {
      for (const control of controls) {
        control.markAsTouched();
      }
      return;
    }
    this.error.set(null);
    this.info.set(null);
    if (step === 4) {
      this.calculate();
    } else {
      this.step.set(step + 1);
    }
  }

  back(): void {
    const step = this.step();
    if (step <= 1 || step >= 5 || this.busy()) {
      return;
    }
    this.error.set(null);
    this.info.set(null);
    this.step.set(step - 1);
  }

  calculate(): void {
    if (this.busy()) {
      return;
    }
    this.error.set(null);
    this.info.set(null);
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }

    const raw = this.form.getRawValue();
    this.busy.set(true);

    this.profileApi
      .update({
        birthDate: raw.birthDate,
        heightCm: raw.heightCm,
        currentWeightKg: raw.weightKg,
      })
      .pipe(
        switchMap((profile) => {
          this.planState.setProfile(profile);
          return this.profileApi.updateActivity({
            dailyActivityLevel: raw.dailyActivityLevel,
            trainingDaysPerWeek: raw.trainingDaysPerWeek,
            trainingMinutes: raw.trainingMinutes,
            trainingIntensity: raw.trainingIntensity,
            trainingType: raw.trainingType,
          });
        }),
        switchMap((activity) => {
          this.planState.setActivity(activity);
          return this.planApi.createProposal({
            modality: raw.modality,
            equation: raw.equation,
            sex: raw.sex,
            birthDate: raw.birthDate,
            weightReferenceKg: raw.weightKg,
            heightCm: raw.heightCm,
            dailyActivityLevel: raw.dailyActivityLevel,
            trainingDaysPerWeek: raw.trainingDaysPerWeek,
            trainingMinutes: raw.trainingMinutes,
            trainingIntensity: raw.trainingIntensity,
            trainingType: raw.trainingType,
            changeReason: 'ONBOARDING',
          });
        }),
      )
      .subscribe({
        next: (proposal) => {
          this.busy.set(false);
          this.proposal.set(proposal);
          this.step.set(5);
        },
        error: (error: unknown) => {
          this.busy.set(false);
          this.error.set(apiMessage(error, 'No pudimos calcular tu plan. Intenta de nuevo.'));
        },
      });
  }

  confirm(): void {
    const proposal = this.proposal();
    if (proposal === null || this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);

    this.planApi
      .confirmProposal(proposal.id)
      .pipe(
        switchMap((confirmed) => {
          this.planState.setActivePlan(confirmed);
          return this.profileApi.get().pipe(
            tap((profile) => this.planState.setProfile(profile)),
            catchError(() => of(null)),
          );
        }),
      )
      .subscribe({
        next: () => {
          this.busy.set(false);
          void this.router.navigate(['/today']);
        },
        error: (error: unknown) => {
          this.busy.set(false);
          this.error.set(apiMessage(error, 'No pudimos confirmar tu plan. Intenta de nuevo.'));
        },
      });
  }

  correct(): void {
    const proposal = this.proposal();
    if (proposal !== null) {
      this.planApi
        .rejectProposal(proposal.id)
        .pipe(catchError(() => of(undefined)))
        .subscribe();
    }
    this.proposal.set(null);
    this.error.set(null);
    this.info.set(null);
    this.step.set(1);
  }

  reject(): void {
    const proposal = this.proposal();
    if (proposal === null || this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);

    this.planApi.rejectProposal(proposal.id).subscribe({
      next: () => {
        this.busy.set(false);
        this.proposal.set(null);
        this.info.set('Descartamos la propuesta. Ajusta tus datos si quieres generar otra.');
        this.step.set(4);
      },
      error: (error: unknown) => {
        this.busy.set(false);
        this.error.set(apiMessage(error, 'No pudimos descartar la propuesta. Intenta de nuevo.'));
      },
    });
  }

  private stepControls(step: number): AbstractControl[] {
    const controls = this.form.controls;
    switch (step) {
      case 1:
        return [controls.sex, controls.birthDate, controls.heightCm, controls.weightKg];
      case 2:
        return [controls.dailyActivityLevel];
      case 3:
        return [
          controls.trainingDaysPerWeek,
          controls.trainingMinutes,
          controls.trainingIntensity,
          controls.trainingType,
        ];
      case 4:
        return [controls.modality, controls.equation];
      default:
        return [];
    }
  }
}
