package com.geovanni.miscalorias.analytics.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.geovanni.miscalorias.analytics.domain.BodyMeasurement;
import com.geovanni.miscalorias.analytics.domain.MeasurementSource;
import com.geovanni.miscalorias.analytics.repository.BodyMeasurementRepository;
import com.geovanni.miscalorias.analytics.web.dto.BodyMeasurementResponse;
import com.geovanni.miscalorias.analytics.web.dto.RecordBodyMeasurementRequest;
import com.geovanni.miscalorias.auth.domain.AppUser;
import com.geovanni.miscalorias.auth.repository.AppUserRepository;
import com.geovanni.miscalorias.config.AppTimeProperties;
import com.geovanni.miscalorias.profile.repository.UserProfileRepository;
import com.geovanni.miscalorias.shared.web.ResourceNotFoundException;

/**
 * Owns the daily body-measurement history and keeps the legacy profile weight
 * aligned with the latest measurement, not with the most recently saved row.
 */
@Service
public class BodyMeasurementService {

    private static final BigDecimal MIN_WEIGHT = new BigDecimal("20");
    private static final BigDecimal MAX_WEIGHT = new BigDecimal("400");
    private static final BigDecimal MIN_DIMENSION = new BigDecimal("30");
    private static final BigDecimal MAX_DIMENSION = new BigDecimal("300");
    private static final BigDecimal MIN_BODY_FAT = new BigDecimal("2");
    private static final BigDecimal MAX_BODY_FAT = new BigDecimal("70");
    private static final int MAX_NOTE_LENGTH = 500;

    private final BodyMeasurementRepository measurementRepository;
    private final AppUserRepository userRepository;
    private final UserProfileRepository profileRepository;
    private final AppTimeProperties timeProperties;

    public BodyMeasurementService(BodyMeasurementRepository measurementRepository,
            AppUserRepository userRepository, UserProfileRepository profileRepository,
            AppTimeProperties timeProperties) {
        this.measurementRepository = measurementRepository;
        this.userRepository = userRepository;
        this.profileRepository = profileRepository;
        this.timeProperties = timeProperties;
    }

    /** Records a measurement, consolidating an existing row for the same date. */
    @Transactional
    public BodyMeasurementResponse recordMeasurement(Long userId, RecordBodyMeasurementRequest request) {
        LocalDate today = LocalDate.now(timeProperties.zoneId());
        LocalDate measuredOn = request.measuredOn() != null ? request.measuredOn() : today;
        if (measuredOn.isAfter(today)) {
            throw new IllegalArgumentException("measuredOn cannot be in the future");
        }
        validate(request);

        MeasurementSource source = request.source() == MeasurementSource.DEVICE
                ? MeasurementSource.DEVICE : MeasurementSource.MANUAL;

        Optional<BodyMeasurement> existing = measurementRepository.findByUserIdAndMeasuredOn(userId, measuredOn);
        BodyMeasurement saved;
        if (existing.isPresent()) {
            BodyMeasurement measurement = existing.get();
            measurement.updateValues(request.weightKg(), request.waistCm(), request.hipCm(),
                    request.bodyFatPct(), request.note(), source);
            saved = measurementRepository.saveAndFlush(measurement);
        } else {
            AppUser user = userRepository.getReferenceById(userId);
            BodyMeasurement measurement = new BodyMeasurement(user, measuredOn, request.weightKg(),
                    request.waistCm(), request.hipCm(), request.bodyFatPct(), request.note(), source);
            saved = measurementRepository.saveAndFlush(measurement);
        }

        syncCurrentWeightFromLatest(userId);
        return BodyMeasurementResponse.of(saved);
    }

    @Transactional(readOnly = true)
    public BodyMeasurementResponse getLatestMeasurement(Long userId) {
        return measurementRepository.findTopByUserIdOrderByMeasuredOnDescIdDesc(userId)
                .map(BodyMeasurementResponse::of)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No body measurement found for user " + userId));
    }

    @Transactional(readOnly = true)
    public List<BodyMeasurementResponse> getMeasurementHistory(Long userId, LocalDate from, LocalDate to) {
        List<BodyMeasurement> measurements = from != null && to != null
                ? measurementRepository.findByUserIdAndMeasuredOnBetweenOrderByMeasuredOnAsc(userId, from, to)
                : measurementRepository.findByUserIdOrderByMeasuredOnDesc(userId);
        return measurements.stream().map(BodyMeasurementResponse::of).toList();
    }

    /** Latest measured weight for compatibility callers, or {@code null} when none exists. */
    @Transactional(readOnly = true)
    public BigDecimal currentWeightKg(Long userId) {
        return measurementRepository.findTopByUserIdOrderByMeasuredOnDescIdDesc(userId)
                .map(BodyMeasurement::getWeightKg)
                .orElse(null);
    }

    /**
     * RN-002: the profile weight always follows the newest measurement by date.
     * A backdated record must never overwrite a newer one.
     */
    private void syncCurrentWeightFromLatest(Long userId) {
        Optional<BodyMeasurement> latest = measurementRepository.findTopByUserIdOrderByMeasuredOnDescIdDesc(userId);
        if (latest.isEmpty()) {
            return;
        }
        profileRepository.findByUserId(userId).ifPresent(profile -> {
            profile.setCurrentWeightKg(latest.get().getWeightKg());
            profileRepository.saveAndFlush(profile);
        });
    }

    private static void validate(RecordBodyMeasurementRequest request) {
        BigDecimal weight = request.weightKg();
        if (weight == null) {
            throw new IllegalArgumentException("weightKg is required");
        }
        if (weight.compareTo(MIN_WEIGHT) <= 0 || weight.compareTo(MAX_WEIGHT) >= 0) {
            throw new IllegalArgumentException("weightKg must be greater than 20 and less than 400");
        }
        validateDimension(request.waistCm(), "waistCm");
        validateDimension(request.hipCm(), "hipCm");
        BigDecimal bodyFat = request.bodyFatPct();
        if (bodyFat != null
                && (bodyFat.compareTo(MIN_BODY_FAT) < 0 || bodyFat.compareTo(MAX_BODY_FAT) > 0)) {
            throw new IllegalArgumentException("bodyFatPct must be between 2 and 70 when provided");
        }
        if (request.note() != null && request.note().length() > MAX_NOTE_LENGTH) {
            throw new IllegalArgumentException("note must not exceed 500 characters");
        }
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
}
