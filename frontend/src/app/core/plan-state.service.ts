import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, catchError, defer, finalize, forkJoin, map, of, shareReplay, tap } from 'rxjs';
import { ActivityProfile, NutritionPlan, Profile } from './api.models';
import { apiMessage } from './api-error';
import { NutritionPlanApi } from './nutrition-plan.api';
import { ProfileApi } from './profile.api';

/** Holds the profile / activity / active-plan trio and drives the onboarding gates. */
@Injectable({ providedIn: 'root' })
export class PlanStateService {
  private readonly profileApi = inject(ProfileApi);
  private readonly planApi = inject(NutritionPlanApi);

  readonly profile = signal<Profile | null>(null);
  readonly activity = signal<ActivityProfile | null>(null);
  readonly activePlan = signal<NutritionPlan | null>(null);
  readonly loading = signal(false);
  readonly error = signal<string | null>(null);

  /** True while data is missing or the profile needs a birth date / no plan is active. */
  readonly needsOnboarding = computed(
    () =>
      this.profile()?.requiresBirthDateUpdate === true || this.activePlan()?.status !== 'ACTIVE',
  );

  private loaded$: Observable<void> | null = null;

  /** Shared, lazily created load. No HTTP happens until something subscribes. */
  ensureLoaded(): Observable<void> {
    if (this.loaded$ === null) {
      this.loaded$ = defer(() => {
        this.loading.set(true);
        this.error.set(null);
        return forkJoin({
          profile: this.profileApi.get().pipe(catchError(() => of(null))),
          activity: this.profileApi.getActivity().pipe(catchError(() => of(null))),
          activePlan: this.planApi.getActivePlan().pipe(catchError(() => of(null))),
        });
      }).pipe(
        tap(({ profile, activity, activePlan }) => {
          this.profile.set(profile);
          this.activity.set(activity);
          this.activePlan.set(activePlan);
        }),
        catchError((error: unknown) => {
          this.error.set(apiMessage(error, 'No pudimos cargar tu información.'));
          return of(null);
        }),
        map(() => undefined),
        finalize(() => this.loading.set(false)),
        shareReplay({ bufferSize: 1, refCount: false }),
      );
    }
    return this.loaded$;
  }

  /** Drops the cached load and performs a fresh one. */
  refresh(): Observable<void> {
    this.loaded$ = null;
    return this.ensureLoaded();
  }

  setProfile(profile: Profile): void {
    this.profile.set(profile);
  }

  setActivity(activity: ActivityProfile): void {
    this.activity.set(activity);
  }

  setActivePlan(plan: NutritionPlan | null): void {
    this.activePlan.set(plan);
  }
}
