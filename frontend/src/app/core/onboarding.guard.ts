import { inject } from '@angular/core';
import { CanActivateFn, Router, UrlTree } from '@angular/router';
import { Observable, map } from 'rxjs';
import { PlanStateService } from './plan-state.service';

/** Keeps protected pages away from users who still need onboarding. */
export const onboardingGuard: CanActivateFn = (): Observable<boolean | UrlTree> => {
  const state = inject(PlanStateService);
  const router = inject(Router);
  return state
    .ensureLoaded()
    .pipe(map(() => (state.needsOnboarding() ? router.createUrlTree(['/onboarding']) : true)));
};

/** Sends already-onboarded users away from the onboarding flow. */
export const onboardingCompleteGuard: CanActivateFn = (): Observable<boolean | UrlTree> => {
  const state = inject(PlanStateService);
  const router = inject(Router);
  return state
    .ensureLoaded()
    .pipe(map(() => (state.needsOnboarding() ? true : router.createUrlTree(['/today']))));
};
