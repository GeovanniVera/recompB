import { Routes } from '@angular/router';
import { authGuard, guestGuard } from './core/auth.guard';
import { onboardingCompleteGuard, onboardingGuard } from './core/onboarding.guard';

export const routes: Routes = [
  {
    path: 'login',
    canActivate: [guestGuard],
    loadComponent: () => import('./pages/login/login').then((m) => m.Login),
    title: 'Entrar | Recomp3B',
  },
  {
    path: 'onboarding',
    canActivate: [authGuard, onboardingCompleteGuard],
    loadComponent: () => import('./pages/onboarding/onboarding').then((m) => m.Onboarding),
    title: 'Tu plan | Recomp3B',
  },
  {
    path: 'today',
    canActivate: [authGuard, onboardingGuard],
    loadComponent: () => import('./pages/today/today').then((m) => m.TodayPage),
    title: 'Hoy | Recomp3B',
  },
  {
    path: 'analytics',
    canActivate: [authGuard, onboardingGuard],
    loadComponent: () => import('./pages/analytics/analytics').then((m) => m.AnalyticsPage),
    title: '14 Días | Recomp3B',
  },
  {
    path: 'plan',
    canActivate: [authGuard, onboardingGuard],
    loadComponent: () => import('./pages/plan/plan').then((m) => m.PlanPage),
    title: 'Mi Plan | Recomp3B',
  },
  {
    path: 'catalog',
    canActivate: [authGuard, onboardingGuard],
    loadComponent: () => import('./pages/catalog/catalog').then((m) => m.CatalogPage),
    title: 'Catálogo | Recomp3B',
  },
  {
    path: 'recipes',
    canActivate: [authGuard, onboardingGuard],
    loadComponent: () => import('./pages/recipes/recipes').then((m) => m.RecipesPage),
    title: 'Recetas | Recomp3B',
  },
  { path: '', pathMatch: 'full', redirectTo: 'today' },
  { path: 'dashboard', redirectTo: 'today', pathMatch: 'full' },
  { path: '**', redirectTo: 'today' },
];
