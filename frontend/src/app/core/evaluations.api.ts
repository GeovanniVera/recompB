import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { DecideEvaluationRequest, Evaluation, RunEvaluationRequest } from './api.models';

@Injectable({ providedIn: 'root' })
export class EvaluationsApi {
  private readonly http = inject(HttpClient);

  /** The backend accepts an empty body; omitting it runs for the current day. */
  runEvaluation(evaluatedOn?: string): Observable<Evaluation> {
    const body: RunEvaluationRequest | undefined = evaluatedOn ? { evaluatedOn } : undefined;
    return this.http.post<Evaluation>('/api/evaluations', body);
  }

  getEvaluations(): Observable<Evaluation[]> {
    return this.http.get<Evaluation[]>('/api/evaluations');
  }

  decideEvaluation(id: number, payload: DecideEvaluationRequest): Observable<Evaluation> {
    return this.http.post<Evaluation>(`/api/evaluations/${id}/decision`, payload);
  }
}
