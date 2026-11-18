import { Component, OnInit, computed, inject, signal } from '@angular/core';
import {
  AbstractControl,
  FormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  ValidatorFn,
  Validators,
} from '@angular/forms';
import { apiMessage } from '../../core/api-error';
import { AnalyticsApi } from '../../core/analytics.api';
import {
  BodyMeasurement,
  CheckIn,
  CheckInResult,
  DailyPoint,
  EVALUATION_STATUS_LABELS,
  Evaluation,
  EvaluationDecision,
  FourteenDays,
  MEASUREMENT_SOURCES,
  MEASUREMENT_SOURCE_LABELS,
  MeasurementSource,
  RecordBodyMeasurementRequest,
  WeekComparison,
} from '../../core/api.models';
import { addDays, formatDate, formatDateLong, todayIso } from '../../core/date.util';
import { inputValue } from '../../core/dom.util';
import { EvaluationsApi } from '../../core/evaluations.api';
import { MeasurementsApi } from '../../core/measurements.api';
import { PlanStateService } from '../../core/plan-state.service';
import { ProfileApi } from '../../core/profile.api';
import { DeltaList } from '../../shared/delta-list';

type View = 'fortnight' | 'weeks' | 'custom';

/** Strict (exclusive) bounds: the backend rejects the exact endpoints. */
function exclusiveRange(min: number, max: number): ValidatorFn {
  return (control: AbstractControl): ValidationErrors | null => {
    const value = control.value;
    if (value === null || value === '') {
      return null; // Validators.required owns the empty case.
    }
    const number = Number(value);
    return Number.isFinite(number) && number > min && number < max
      ? null
      : { exclusiveRange: true };
  };
}

function nullableNumber(value: number | string | null): number | null {
  if (value === null || value === '') {
    return null;
  }
  const number = Number(value);
  return Number.isFinite(number) ? number : null;
}

@Component({
  selector: 'app-analytics',
  imports: [DeltaList, ReactiveFormsModule],
  templateUrl: './analytics.html',
  styleUrl: './analytics.css',
})
export class AnalyticsPage implements OnInit {
  private readonly analytics = inject(AnalyticsApi);
  private readonly profileApi = inject(ProfileApi);
  private readonly measurementsApi = inject(MeasurementsApi);
  private readonly evaluationsApi = inject(EvaluationsApi);
  private readonly planState = inject(PlanStateService);
  private readonly fb = inject(FormBuilder);

  readonly today = todayIso();
  readonly views: readonly { id: View; label: string }[] = [
    { id: 'fortnight', label: '14 Días' },
    { id: 'weeks', label: 'Ant. vs Actual' },
    { id: 'custom', label: 'Sem. X vs Actual' },
  ];

  readonly view = signal<View>('fortnight');

  readonly data = signal<FourteenDays | null>(null);
  readonly comparison = signal<WeekComparison | null>(null);
  readonly checkIns = signal<CheckIn[]>([]);

  readonly loading = signal(true);
  readonly loadingComparison = signal(false);
  readonly error = signal<string | null>(null);

  readonly baseStart = signal(addDays(this.today, -13));
  readonly currentStart = addDays(this.today, -6);

  readonly weight = signal('');
  readonly waist = signal('');
  readonly note = signal('');
  readonly saving = signal(false);
  readonly result = signal<CheckInResult | null>(null);

  readonly targetKcal = signal<number | null>(null);

  // ---- body measurements (RN-002) ----
  readonly latestMeasurement = signal<BodyMeasurement | null>(null);
  readonly measurements = signal<BodyMeasurement[]>([]);
  readonly savingMeasurement = signal(false);
  readonly measurementSubmitted = signal(false);
  readonly sources = MEASUREMENT_SOURCES;
  readonly sourceLabels = MEASUREMENT_SOURCE_LABELS;

  readonly measurementForm = this.fb.group({
    measuredOn: [this.today, Validators.required],
    weightKg: [null as number | null, [Validators.required, exclusiveRange(20, 400)]],
    waistCm: [null as number | null, [exclusiveRange(30, 300)]],
    hipCm: [null as number | null, [exclusiveRange(30, 300)]],
    bodyFatPct: [null as number | null, [Validators.min(2), Validators.max(70)]],
    note: ['', Validators.maxLength(500)],
    source: ['MANUAL' as MeasurementSource],
  });

  // ---- fortnightly evaluations ----
  readonly evaluations = signal<Evaluation[]>([]);
  readonly running = signal(false);
  readonly deciding = signal<number | null>(null);
  readonly decisionSuccess = signal<string | null>(null);
  readonly statusLabels = EVALUATION_STATUS_LABELS;

  readonly kpis = computed(() => {
    const stats = this.data()?.summary;
    if (!stats) {
      return null;
    }
    return [
      { label: 'Margen verde', value: `${stats.greenDaysPct}%`, hint: `${stats.greenDaysCount}/${stats.totalDays} días` },
      { label: 'Limpieza', value: `${stats.avgCleanEatingPct}%`, hint: 'promedio' },
      { label: 'Kcal / día', value: `${stats.avgKcal}`, hint: `${stats.loggedDays} días registrados` },
      { label: 'Proteína / día', value: `${stats.avgProtein} g`, hint: 'promedio' },
    ];
  });

  readonly chartMax = computed(() => {
    const data = this.data();
    const target = this.targetKcal() ?? 0;
    if (!data) {
      return Math.max(target, 1) * 1.12;
    }
    const maxKcal = Math.max(...data.points.map((point) => point.kcal), 0);
    return Math.max(maxKcal, target, 1) * 1.12;
  });

  readonly targetLine = computed(() => {
    const target = this.targetKcal();
    if (!target) {
      return null;
    }
    return Math.min(100, (target / this.chartMax()) * 100);
  });

  ngOnInit(): void {
    this.load();
    this.profileApi.get().subscribe({
      next: (profile) => this.targetKcal.set(profile.targets.targetKcal),
      error: () => this.targetKcal.set(null),
    });
    this.loadMeasurements();
    this.loadEvaluations();
  }

  // ---------- data ----------

  load(): void {
    this.loading.set(true);
    this.analytics.fourteenDays(this.today).subscribe({
      next: (data) => {
        this.data.set(data);
        this.loading.set(false);
      },
      error: (error: unknown) => {
        this.loading.set(false);
        this.error.set(apiMessage(error, 'No pudimos cargar tus métricas.'));
      },
    });
    this.loadCheckIns();
  }

  loadCheckIns(): void {
    this.analytics.checkIns().subscribe({
      next: (items) => this.checkIns.set([...items].reverse()),
      error: () => this.checkIns.set([]),
    });
  }

  setView(view: View): void {
    this.view.set(view);
    if (view === 'custom' && !this.comparison()) {
      this.loadComparison();
    }
  }

  onBaseStart(event: Event): void {
    const value = inputValue(event);
    if (!value) {
      return;
    }
    this.baseStart.set(value);
    this.loadComparison();
  }

  loadComparison(): void {
    this.loadingComparison.set(true);
    this.analytics.compareWeeks(this.baseStart(), this.currentStart).subscribe({
      next: (comparison) => {
        this.comparison.set(comparison);
        this.loadingComparison.set(false);
      },
      error: (error: unknown) => {
        this.loadingComparison.set(false);
        this.error.set(apiMessage(error, 'No pudimos comparar esas semanas.'));
      },
    });
  }

  // ---------- check-in ----------

  submitCheckIn(): void {
    const weight = Number(this.weight().replace(',', '.'));
    const waistRaw = this.waist().trim();
    const waist = waistRaw === '' ? null : Number(waistRaw.replace(',', '.'));

    if (!Number.isFinite(weight) || weight < 30 || weight > 300) {
      this.error.set('El peso debe estar entre 30 y 300 kg.');
      return;
    }
    if (waist !== null && (!Number.isFinite(waist) || waist < 30 || waist > 250)) {
      this.error.set('La cintura debe estar entre 30 y 250 cm.');
      return;
    }

    this.saving.set(true);
    this.error.set(null);
    this.result.set(null);

    this.analytics
      .createCheckIn({
        checkinDate: this.today,
        weightKg: weight,
        waistCm: waist,
        note: this.note().trim() || null,
      })
      .subscribe({
        next: (result) => {
          this.saving.set(false);
          this.result.set(result);
          this.weight.set('');
          this.waist.set('');
          this.note.set('');
          this.load();
        },
        error: (error: unknown) => {
          this.saving.set(false);
          this.error.set(apiMessage(error, 'No pudimos guardar tu marca.'));
        },
      });
  }

  /** Backend-provided suggestion, shown as information only — never applied here. */
  suggestedDeficitLabel(pct: number | null): string {
    return pct === null ? '' : `${Math.round(pct * 100)}%`;
  }

  // ---------- body measurements (RN-002) ----------

  loadMeasurements(): void {
    this.measurementsApi.getLatestMeasurement().subscribe({
      next: (measurement) => this.latestMeasurement.set(measurement),
      error: (error: unknown) =>
        this.error.set(apiMessage(error, 'No pudimos cargar tu última medición.')),
    });
    this.measurementsApi.getMeasurements().subscribe({
      next: (items) =>
        this.measurements.set(
          [...items].sort((a, b) => a.measuredOn.localeCompare(b.measuredOn)),
        ),
      error: (error: unknown) =>
        this.error.set(apiMessage(error, 'No pudimos cargar tu historial de mediciones.')),
    });
  }

  submitMeasurement(): void {
    this.measurementSubmitted.set(true);
    if (this.measurementForm.invalid) {
      return;
    }

    const value = this.measurementForm.getRawValue();
    const payload: RecordBodyMeasurementRequest = {
      measuredOn: value.measuredOn,
      weightKg: Number(value.weightKg),
      waistCm: nullableNumber(value.waistCm),
      hipCm: nullableNumber(value.hipCm),
      bodyFatPct: nullableNumber(value.bodyFatPct),
      note: value.note?.trim() || null,
      source: value.source ?? 'MANUAL',
    };

    this.savingMeasurement.set(true);
    this.error.set(null);
    this.measurementsApi.recordMeasurement(payload).subscribe({
      next: () => {
        this.savingMeasurement.set(false);
        this.measurementSubmitted.set(false);
        this.measurementForm.reset({
          measuredOn: this.today,
          weightKg: null,
          waistCm: null,
          hipCm: null,
          bodyFatPct: null,
          note: '',
          source: 'MANUAL',
        });
        this.loadMeasurements();
      },
      error: (error: unknown) => {
        this.savingMeasurement.set(false);
        this.error.set(apiMessage(error, 'No pudimos guardar tu medición.'));
      },
    });
  }

  // ---------- evaluations ----------

  loadEvaluations(): void {
    this.evaluationsApi.getEvaluations().subscribe({
      next: (items) => this.evaluations.set(items),
      error: (error: unknown) =>
        this.error.set(apiMessage(error, 'No pudimos cargar las revisiones.')),
    });
  }

  runEvaluation(): void {
    this.running.set(true);
    this.error.set(null);
    this.decisionSuccess.set(null);
    this.evaluationsApi.runEvaluation().subscribe({
      next: (evaluation) => {
        this.running.set(false);
        this.evaluations.set([evaluation, ...this.evaluations()]);
      },
      error: (error: unknown) => {
        this.running.set(false);
        this.error.set(apiMessage(error, 'No pudimos ejecutar la revisión de 14 días.'));
      },
    });
  }

  decide(id: number, decision: EvaluationDecision): void {
    this.deciding.set(id);
    this.error.set(null);
    this.decisionSuccess.set(null);
    this.evaluationsApi.decideEvaluation(id, { decision }).subscribe({
      next: (updated) => {
        this.evaluations.set(this.evaluations().map((item) => (item.id === id ? updated : item)));
        this.deciding.set(null);
        if (decision === 'ACCEPTED') {
          this.planState.refresh().subscribe({
            next: () => {
              const version = this.planState.activePlan()?.version;
              this.decisionSuccess.set(
                version === null || version === undefined
                  ? 'Ajuste aceptado. El plan activo ya quedó actualizado.'
                  : `Ajuste aceptado. Nueva versión activa del plan: v${version}.`,
              );
            },
            error: (error: unknown) => {
              this.error.set(
                apiMessage(error, 'El ajuste se aceptó, pero no pudimos actualizar el plan.'),
              );
            },
          });
        }
      },
      error: (error: unknown) => {
        this.deciding.set(null);
        this.error.set(apiMessage(error, 'No pudimos registrar tu decisión.'));
      },
    });
  }

  // ---------- chart helpers ----------

  barPercent(point: DailyPoint): number {
    const max = this.chartMax();
    if (max <= 0) {
      return 0;
    }
    return Math.max(2, Math.min(100, (point.kcal / max) * 100));
  }

  barClass(point: DailyPoint): string {
    if (point.kcal === 0) {
      return 'bar bar--empty';
    }
    return point.inGreenMargin ? 'bar bar--green' : 'bar bar--amber';
  }

  readonly formatDate = formatDate;
  readonly formatDateLong = formatDateLong;
}
