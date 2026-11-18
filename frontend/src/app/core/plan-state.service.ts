import { HttpErrorResponse } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import {
  Observable,
  catchError,
  defer,
  finalize,
  forkJoin,
  map,
  of,
  shareReplay,
  tap,
  throwError,
} from 'rxjs';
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

  /**
   * A 404 means "resource does not exist" and is mapped to null. Every other
   * failure — network errors (status 0), 5xx and 4xx alike — must propagate so
   * callers can react instead of silently treating a transient outage as "no data".
   */
  private nullOnNotFound<T>(source: Observable<T>): Observable<T | null> {
    return source.pipe(
      catchError((error: unknown) =>
        error instanceof HttpErrorResponse && error.status === 404
          ? of(null)
          : throwError(() => error),
      ),
    );
  }

  /** Shared, lazily created load. No HTTP happens until something subscribes. */
  ensureLoaded(): Observable<void> {
    if (this.loaded$ === null) {
      this.loaded$ = defer(() => {
        this.loading.set(true);
        this.error.set(null);
        return forkJoin({
          profile: this.nullOnNotFound(this.profileApi.get()),
          activity: this.nullOnNotFound(this.profileApi.getActivity()),
          activePlan: this.nullOnNotFound(this.planApi.getActivePlan()),
        });
      }).pipe(
        tap(({ profile, activity, activePlan }) => {
          this.profile.set(profile);
          this.activity.set(activity);
          this.activePlan.set(activePlan);
        }),
        catchError((error: unknown) => {
          this.error.set(apiMessage(error, 'No pudimos cargar tu información.'));
          // A failed load must not be cached: the next ensureLoaded() re-issues HTTP.
          this.loaded$ = null;
          return throwError(() => error);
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
