import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  ActivityProfile,
  Profile,
  UpdateActivityProfileRequest,
  UpdateProfileRequest,
} from './api.models';

@Injectable({ providedIn: 'root' })
export class ProfileApi {
  private readonly http = inject(HttpClient);

  get(): Observable<Profile> {
    return this.http.get<Profile>('/api/profile');
  }

  update(body: UpdateProfileRequest): Observable<Profile> {
    return this.http.put<Profile>('/api/profile', body);
  }

  getActivity(): Observable<ActivityProfile> {
    return this.http.get<ActivityProfile>('/api/activity-profile');
  }

  updateActivity(payload: UpdateActivityProfileRequest): Observable<ActivityProfile> {
    return this.http.put<ActivityProfile>('/api/activity-profile', payload);
  }
}
