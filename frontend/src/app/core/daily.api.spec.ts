import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { DailySummary } from './api.models';
import { DailyApi } from './daily.api';

const DATE = '2026-11-16';
const SUMMARY = { date: DATE } as DailySummary;

describe('DailyApi', () => {
  let api: DailyApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    api = TestBed.inject(DailyApi);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('getDay consulta el día por fecha', () => {
    let result: DailySummary | null = null;
    api.getDay(DATE).subscribe((value) => (result = value));

    const request = http.expectOne(`/api/daily-logs/${DATE}`);
    expect(request.request.method).toBe('GET');
    request.flush(SUMMARY);
    expect(result).toEqual(SUMMARY);
  });

  it('patchDay usa PATCH sobre el día', () => {
    api.patchDay(DATE, { addWaterMl: 250 }).subscribe();

    const request = http.expectOne(`/api/daily-logs/${DATE}`);
    expect(request.request.method).toBe('PATCH');
    expect(request.request.body).toEqual({ addWaterMl: 250 });
    request.flush(SUMMARY);
  });

  it('addEntry hace POST a /entries con sourceType, unidad, cantidad, comida y hora', () => {
    api
      .addEntry(DATE, {
        sourceType: 'FOOD',
        foodItemId: 7,
        unitId: 12,
        quantity: 2,
        mealType: 'LUNCH',
        loggedAt: '13:45:00',
      })
      .subscribe();

    const request = http.expectOne(
      (candidate) => candidate.url === `/api/daily-logs/${DATE}/entries`,
    );
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({
      sourceType: 'FOOD',
      foodItemId: 7,
      unitId: 12,
      quantity: 2,
      mealType: 'LUNCH',
      loggedAt: '13:45:00',
    });
    request.flush(SUMMARY);
  });

  it('updateEntry hace PUT a /entries/{id} solo con los campos editables', () => {
    api
      .updateEntry(DATE, 42, {
        mealType: 'DINNER',
        loggedAt: '20:15:00',
        quantity: 180,
      })
      .subscribe();

    const request = http.expectOne(
      (candidate) => candidate.url === `/api/daily-logs/${DATE}/entries/42`,
    );
    expect(request.request.method).toBe('PUT');
    expect(request.request.body).toEqual({
      mealType: 'DINNER',
      loggedAt: '20:15:00',
      quantity: 180,
    });
    request.flush(SUMMARY);
  });

  it('removeEntry hace DELETE sobre la entrada indicada', () => {
    api.removeEntry(DATE, 42).subscribe();

    const request = http.expectOne(
      (candidate) => candidate.url === `/api/daily-logs/${DATE}/entries/42`,
    );
    expect(request.request.method).toBe('DELETE');
    request.flush(SUMMARY);
  });
});
