package com.geovanni.miscalorias.analytics.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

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

/** A single daily body measurement, consolidated per user and date. */
@Entity
@Table(name = "body_measurements")
public class BodyMeasurement {

    private static final BigDecimal MIN_WEIGHT = new BigDecimal("20");
    private static final BigDecimal MAX_WEIGHT = new BigDecimal("400");
    private static final BigDecimal MIN_DIMENSION = new BigDecimal("30");
    private static final BigDecimal MAX_DIMENSION = new BigDecimal("300");
    private static final BigDecimal MIN_BODY_FAT = new BigDecimal("2");
    private static final BigDecimal MAX_BODY_FAT = new BigDecimal("70");
    private static final int MAX_NOTE_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Column(name = "measured_on", nullable = false)
    private LocalDate measuredOn;

    @Column(name = "weight_kg", nullable = false, precision = 5, scale = 2)
    private BigDecimal weightKg;

    @Column(name = "waist_cm", precision = 5, scale = 2)
    private BigDecimal waistCm;

    @Column(name = "hip_cm", precision = 5, scale = 2)
    private BigDecimal hipCm;

    @Column(name = "body_fat_pct", precision = 4, scale = 2)
    private BigDecimal bodyFatPct;

    @Column(length = 500)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MeasurementSource source;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected BodyMeasurement() {
    }

    public BodyMeasurement(AppUser user, LocalDate measuredOn, BigDecimal weightKg, BigDecimal waistCm,
            BigDecimal hipCm, BigDecimal bodyFatPct, String note, MeasurementSource source) {
        this.user = Objects.requireNonNull(user, "user must not be null");
        this.measuredOn = Objects.requireNonNull(measuredOn, "measuredOn must not be null");
        updateValues(weightKg, waistCm, hipCm, bodyFatPct, note, source);
    }

    /**
     * Replaces the measurement values, note and source only. Identity fields
     * ({@code id}, {@code user}, {@code measuredOn}, {@code createdAt}) are never
     * touched, so consolidating a date cannot move a record in time.
     */
    public void updateValues(BigDecimal weightKg, BigDecimal waistCm, BigDecimal hipCm,
            BigDecimal bodyFatPct, String note, MeasurementSource source) {
        if (weightKg == null) {
            throw new IllegalArgumentException("weightKg is required");
        }
        if (weightKg.compareTo(MIN_WEIGHT) <= 0 || weightKg.compareTo(MAX_WEIGHT) >= 0) {
            throw new IllegalArgumentException("weightKg must be greater than 20 and less than 400");
        }
        validateDimension(waistCm, "waistCm");
        validateDimension(hipCm, "hipCm");
        if (bodyFatPct != null
                && (bodyFatPct.compareTo(MIN_BODY_FAT) < 0 || bodyFatPct.compareTo(MAX_BODY_FAT) > 0)) {
            throw new IllegalArgumentException("bodyFatPct must be between 2 and 70 when provided");
        }
        if (note != null && note.length() > MAX_NOTE_LENGTH) {
            throw new IllegalArgumentException("note must not exceed 500 characters");
        }
        this.source = Objects.requireNonNull(source, "source must not be null");

        this.weightKg = weightKg;
        this.waistCm = waistCm;
        this.hipCm = hipCm;
        this.bodyFatPct = bodyFatPct;
        this.note = note;
    }

    private static void validateDimension(BigDecimal value, String field) {
        if (value == null) {
            return;
        }
        if (value.compareTo(MIN_DIMENSION) <= 0 || value.compareTo(MAX_DIMENSION) >= 0) {
            throw new IllegalArgumentException(
                    field + " must be greater than 30 and less than 300 when provided");
        }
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

    public LocalDate getMeasuredOn() {
        return measuredOn;
    }

    public BigDecimal getWeightKg() {
        return weightKg;
    }

    public BigDecimal getWaistCm() {
        return waistCm;
    }

    public BigDecimal getHipCm() {
        return hipCm;
    }

    public BigDecimal getBodyFatPct() {
        return bodyFatPct;
    }

    public String getNote() {
        return note;
    }

    public MeasurementSource getSource() {
        return source;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
