package com.geovanni.miscalorias.profile.web.dto;

import java.time.Instant;
import java.time.LocalDate;

import com.geovanni.miscalorias.profile.domain.ActivityProfile;
import com.geovanni.miscalorias.profile.domain.DailyActivityLevel;
import com.geovanni.miscalorias.profile.domain.TrainingIntensity;
import com.geovanni.miscalorias.profile.domain.TrainingType;

public record ActivityProfileResponse(
        Long id,
        Long userId,
        DailyActivityLevel dailyActivityLevel,
        int trainingDaysPerWeek,
        int trainingMinutes,
        TrainingIntensity trainingIntensity,
        TrainingType trainingType,
        LocalDate validFrom,
        LocalDate validTo,
        boolean current,
        Instant createdAt) {

    public static ActivityProfileResponse of(ActivityProfile profile) {
        return new ActivityProfileResponse(
                profile.getId(),
                profile.getUser().getId(),
                profile.getDailyActivityLevel(),
                profile.getTrainingDaysPerWeek(),
                profile.getTrainingMinutes(),
                profile.getTrainingIntensity(),
                profile.getTrainingType(),
                profile.getValidFrom(),
                profile.getValidTo(),
                profile.isCurrent(),
                profile.getCreatedAt());
    }
}
