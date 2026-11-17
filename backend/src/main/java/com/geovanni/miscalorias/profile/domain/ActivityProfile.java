package com.geovanni.miscalorias.profile.domain;

import java.time.Instant;
import java.time.LocalDate;

import com.geovanni.miscalorias.auth.domain.AppUser;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/**
 * Versioned activity description. The current row has {@code validTo == null};
 * updating activity closes the previous row instead of overwriting it.
 */
@Entity
@Table(name = "activity_profiles")
public class ActivityProfile {

    private static final int MAX_TRAINING_DAYS = 7;
    private static final int MAX_TRAINING_MINUTES = 600;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Enumerated(EnumType.STRING)
    @Column(name = "daily_activity_level", nullable = false, length = 30)
    private DailyActivityLevel dailyActivityLevel;

    @Column(name = "training_days_per_week", nullable = false)
    private int trainingDaysPerWeek;

    @Column(name = "training_minutes", nullable = false)
    private int trainingMinutes;

    @Enumerated(EnumType.STRING)
    @Column(name = "training_intensity", nullable = false, length = 30)
    private TrainingIntensity trainingIntensity;

    @Enumerated(EnumType.STRING)
    @Column(name = "training_type", nullable = false, length = 30)
    private TrainingType trainingType;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ActivityProfile() {
    }

    public ActivityProfile(AppUser user, DailyActivityLevel dailyActivityLevel, int trainingDaysPerWeek,
            int trainingMinutes, TrainingIntensity trainingIntensity, TrainingType trainingType,
            LocalDate validFrom) {
        if (dailyActivityLevel == null || trainingIntensity == null || trainingType == null) {
            throw new IllegalArgumentException("El nivel de actividad, la intensidad y el tipo son obligatorios");
        }
        if (validFrom == null) {
            throw new IllegalArgumentException("La fecha de vigencia es obligatoria");
        }
        if (trainingDaysPerWeek < 0 || trainingDaysPerWeek > MAX_TRAINING_DAYS) {
            throw new IllegalArgumentException("Los días de entrenamiento deben estar entre 0 y 7");
        }
        if (trainingMinutes < 0 || trainingMinutes > MAX_TRAINING_MINUTES) {
            throw new IllegalArgumentException("Los minutos de entrenamiento deben estar entre 0 y 600");
        }
        this.user = user;
        this.dailyActivityLevel = dailyActivityLevel;
        this.trainingDaysPerWeek = trainingDaysPerWeek;
        this.trainingMinutes = trainingMinutes;
        this.trainingIntensity = trainingIntensity;
        this.trainingType = trainingType;
        this.validFrom = validFrom;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public AppUser getUser() {
        return user;
    }

    public DailyActivityLevel getDailyActivityLevel() {
        return dailyActivityLevel;
    }

    public int getTrainingDaysPerWeek() {
        return trainingDaysPerWeek;
    }

    public int getTrainingMinutes() {
        return trainingMinutes;
    }

    public TrainingIntensity getTrainingIntensity() {
        return trainingIntensity;
    }

    public TrainingType getTrainingType() {
        return trainingType;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidTo() {
        return validTo;
    }

    public void setValidTo(LocalDate validTo) {
        if (validTo != null && validTo.isBefore(validFrom)) {
            throw new IllegalArgumentException("El fin de vigencia no puede ser anterior al inicio");
        }
        this.validTo = validTo;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public boolean isCurrent() {
        return validTo == null;
    }
}
