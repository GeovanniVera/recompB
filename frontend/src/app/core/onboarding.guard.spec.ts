import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import {
  ActivatedRouteSnapshot,
  CanActivateFn,
  Router,
  RouterStateSnapshot,
  UrlTree,
  provideRouter,
} from '@angular/router';
import { Observable, of } from 'rxjs';
import { onboardingCompleteGuard, onboardingGuard } from './onboarding.guard';
import { PlanStateService } from './plan-state.service';

describe('onboarding guards', () => {
  const needsOnboarding = signal(false);
  const route = {} as ActivatedRouteSnapshot;
  const routerState = {} as RouterStateSnapshot;
  let router: Router;

  beforeEach(async () => {
    needsOnboarding.set(false);
    await TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        {
          provide: PlanStateService,
          useValue: {
            ensureLoaded: () => of(undefined),
            needsOnboarding,
          },
        },
      ],
    }).compileComponents();
    router = TestBed.inject(Router);
  });

  function run(guard: CanActivateFn): boolean | UrlTree | undefined {
    let result: boolean | UrlTree | undefined;
    const result$ = TestBed.runInInjectionContext(
      () => guard(route, routerState),
    ) as Observable<boolean | UrlTree>;
    result$.subscribe((value) => (result = value));
    return result;
  }

  it('redirige a /onboarding cuando todavía falta el alta', () => {
    needsOnboarding.set(true);

    const result = run(onboardingGuard);

    expect(result).toBeInstanceOf(UrlTree);
    expect(router.serializeUrl(result as UrlTree)).toBe('/onboarding');
  });

  it('permite el paso cuando el alta está completa', () => {
    expect(run(onboardingGuard)).toBe(true);
  });

  it('onboardingCompleteGuard redirige a /today cuando el alta está completa', () => {
    const result = run(onboardingCompleteGuard);

    expect(result).toBeInstanceOf(UrlTree);
    expect(router.serializeUrl(result as UrlTree)).toBe('/today');
  });

  it('onboardingCompleteGuard deja pasar a quien todavía necesita alta', () => {
    needsOnboarding.set(true);

    expect(run(onboardingCompleteGuard)).toBe(true);
  });
});
