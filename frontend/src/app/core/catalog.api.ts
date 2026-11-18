import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  CreateFoodItem,
  CreateFoodItemRequest,
  CreateFoodUnitRequest,
  FoodItem,
  FoodUnit,
  QuickPlate,
  RecipeSummary,
} from './api.models';

@Injectable({ providedIn: 'root' })
export class CatalogApi {
  private readonly http = inject(HttpClient);

  searchFoods(query: string): Observable<FoodItem[]> {
    const params = query.trim() ? new HttpParams().set('q', query.trim()) : undefined;
    return this.http.get<FoodItem[]>('/api/foods', { params });
  }

  createFood(body: CreateFoodItem): Observable<FoodItem> {
    return this.http.post<FoodItem>('/api/foods', body);
  }

  updateFood(id: number, payload: CreateFoodItemRequest): Observable<FoodItem> {
    return this.http.put<FoodItem>(`/api/foods/${id}`, payload);
  }

  deleteFood(id: number): Observable<void> {
    return this.http.delete<void>(`/api/foods/${id}`);
  }

  getFoodUnits(foodId: number): Observable<FoodUnit[]> {
    return this.http.get<FoodUnit[]>(`/api/foods/${foodId}/units`);
  }

  addFoodUnit(foodId: number, payload: CreateFoodUnitRequest): Observable<FoodUnit> {
    return this.http.post<FoodUnit>(`/api/foods/${foodId}/units`, payload);
  }

  quickPlates(): Observable<QuickPlate[]> {
    return this.http.get<QuickPlate[]>('/api/quick-plates');
  }

  getRecipes(): Observable<RecipeSummary[]> {
    return this.http.get<RecipeSummary[]>('/api/recipes');
  }
}
