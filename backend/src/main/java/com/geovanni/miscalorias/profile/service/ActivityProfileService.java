package com.geovanni.miscalorias.profile.service;

import java.time.LocalDate;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.geovanni.miscalorias.auth.domain.AppUser;
import com.geovanni.miscalorias.auth.repository.AppUserRepository;
import com.geovanni.miscalorias.config.AppTimeProperties;
import com.geovanni.miscalorias.profile.domain.ActivityProfile;
import com.geovanni.miscalorias.profile.repository.ActivityProfileRepository;
import com.geovanni.miscalorias.profile.web.dto.ActivityProfileRequest;
import com.geovanni.miscalorias.profile.web.dto.ActivityProfileResponse;
import com.geovanni.miscalorias.shared.web.ResourceNotFoundException;

/**
 * Reads and versioned writes for the activity profile. History is never
 * overwritten: an update closes the current row and appends a new one.
 */
@Service
public class ActivityProfileService {

    private final ActivityProfileRepository activityProfileRepository;
    private final AppUserRepository appUserRepository;
    private final AppTimeProperties timeProperties;

    public ActivityProfileService(ActivityProfileRepository activityProfileRepository,
            AppUserRepository appUserRepository, AppTimeProperties timeProperties) {
        this.activityProfileRepository = activityProfileRepository;
        this.appUserRepository = appUserRepository;
        this.timeProperties = timeProperties;
    }

    @Transactional(readOnly = true)
    public ActivityProfileResponse getCurrent(Long userId) {
        return ActivityProfileResponse.of(requireCurrent(userId));
    }

    @Transactional
    public ActivityProfileResponse update(Long userId, ActivityProfileRequest request) {
        LocalDate today = LocalDate.now(timeProperties.zoneId());

        activityProfileRepository.findFirstByUserIdAndValidToIsNullOrderByValidFromDesc(userId)
                .ifPresent(current -> {
                    current.setValidTo(today);
                    activityProfileRepository.saveAndFlush(current);
                });

        AppUser user = appUserRepository.getReferenceById(userId);
        ActivityProfile created = activityProfileRepository.saveAndFlush(new ActivityProfile(
                user,
                request.dailyActivityLevel(),
                request.trainingDaysPerWeek(),
                request.trainingMinutes(),
                request.trainingIntensity(),
                request.trainingType(),
                today));

        return ActivityProfileResponse.of(created);
    }

    private ActivityProfile requireCurrent(Long userId) {
        return activityProfileRepository.findFirstByUserIdAndValidToIsNullOrderByValidFromDesc(userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No hay perfil de actividad para el usuario %d".formatted(userId)));
    }
}
