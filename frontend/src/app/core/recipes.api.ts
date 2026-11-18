import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  CreateRecipeRequest,
  RecipeDetailResponse,
  RecipeResponse,
  UpdateRecipeRequest,
} from './api.models';

@Injectable({ providedIn: 'root' })
export class RecipesApi {
  private readonly http = inject(HttpClient);

  getRecipes(): Observable<RecipeResponse[]> {
    return this.http.get<RecipeResponse[]>('/api/recipes');
  }

  getRecipe(id: number): Observable<RecipeDetailResponse> {
    return this.http.get<RecipeDetailResponse>(`/api/recipes/${id}`);
  }

  createRecipe(payload: CreateRecipeRequest): Observable<RecipeDetailResponse> {
    return this.http.post<RecipeDetailResponse>('/api/recipes', payload);
  }

  updateRecipe(id: number, payload: UpdateRecipeRequest): Observable<RecipeDetailResponse> {
    return this.http.put<RecipeDetailResponse>(`/api/recipes/${id}`, payload);
  }

  /** Soft-delete (archive). The backend answers 204 with no body. */
  deleteRecipe(id: number): Observable<void> {
    return this.http.delete<void>(`/api/recipes/${id}`);
  }
}
