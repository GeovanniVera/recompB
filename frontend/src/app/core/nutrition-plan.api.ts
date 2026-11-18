import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import {
  ConfirmPlanRequest,
  CreatePlanProposalRequest,
  NutritionPlan,
  NutritionPlanProposal,
} from './api.models';

@Injectable({ providedIn: 'root' })
export class NutritionPlanApi {
  private readonly http = inject(HttpClient);

  createProposal(payload: CreatePlanProposalRequest): Observable<NutritionPlanProposal> {
    return this.http.post<NutritionPlanProposal>('/api/nutrition-plans/proposals', payload);
  }

  confirmProposal(id: number, changeReason?: string): Observable<NutritionPlan> {
    const body: ConfirmPlanRequest | undefined = changeReason ? { changeReason } : undefined;
    return this.http.post<NutritionPlan>(`/api/nutrition-plans/${id}/confirm`, body);
  }

  rejectProposal(id: number): Observable<void> {
    return this.http.post(`/api/nutrition-plans/${id}/reject`, undefined).pipe(map(() => undefined));
  }

  getActivePlan(): Observable<NutritionPlan> {
    return this.http.get<NutritionPlan>('/api/nutrition-plans/active');
  }

  getHistory(): Observable<NutritionPlan[]> {
    return this.http.get<NutritionPlan[]>('/api/nutrition-plans/history');
  }

  getById(id: number): Observable<NutritionPlan> {
    return this.http.get<NutritionPlan>(`/api/nutrition-plans/${id}`);
  }
}
