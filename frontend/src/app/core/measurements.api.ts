import { HttpClient, HttpErrorResponse, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, map, of, throwError } from 'rxjs';
import { BodyMeasurement, RecordBodyMeasurementRequest } from './api.models';

@Injectable({ providedIn: 'root' })
export class MeasurementsApi {
  private readonly http = inject(HttpClient);

  recordMeasurement(payload: RecordBodyMeasurementRequest): Observable<BodyMeasurement> {
    return this.http.post<BodyMeasurement>('/api/body-measurements', payload);
  }

  getMeasurements(from?: string, to?: string): Observable<BodyMeasurement[]> {
    let params = new HttpParams();
    if (from) {
      params = params.set('from', from);
    }
    if (to) {
      params = params.set('to', to);
    }
    return this.http.get<BodyMeasurement[]>('/api/body-measurements', { params });
  }

  /**
   * A 404 (or an empty JSON body) means "no measurement yet" and maps to null.
   * Any other failure propagates so callers can react to network/server errors.
   */
  getLatestMeasurement(): Observable<BodyMeasurement | null> {
    return this.http.get<BodyMeasurement | null>('/api/body-measurements/latest').pipe(
      map((body) => body ?? null),
      catchError((error: unknown) =>
        error instanceof HttpErrorResponse && error.status === 404
          ? of(null)
          : throwError(() => error),
      ),
    );
  }
}
