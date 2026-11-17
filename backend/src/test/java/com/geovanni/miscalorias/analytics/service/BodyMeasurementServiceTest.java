package com.geovanni.miscalorias.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.geovanni.miscalorias.analytics.domain.BodyMeasurement;
import com.geovanni.miscalorias.analytics.domain.MeasurementSource;
import com.geovanni.miscalorias.analytics.repository.BodyMeasurementRepository;
import com.geovanni.miscalorias.analytics.web.dto.BodyMeasurementResponse;
import com.geovanni.miscalorias.analytics.web.dto.RecordBodyMeasurementRequest;
import com.geovanni.miscalorias.auth.domain.AppUser;
import com.geovanni.miscalorias.auth.repository.AppUserRepository;
import com.geovanni.miscalorias.config.AppTimeProperties;
import com.geovanni.miscalorias.profile.domain.Sex;
import com.geovanni.miscalorias.profile.domain.UserProfile;
import com.geovanni.miscalorias.profile.repository.UserProfileRepository;

/** Unit tests backed by an in-memory repository so consolidation and RN-002 are real. */
@ExtendWith(MockitoExtension.class)
class BodyMeasurementServiceTest {

    private static final Long USER_ID = 1L;
    private static final ZoneId ZONE = ZoneId.of("America/Mexico_City");

    @Mock
    private BodyMeasurementRepository measurementRepository;
    @Mock
    private AppUserRepository userRepository;
    @Mock
    private UserProfileRepository profileRepository;

    private final List<BodyMeasurement> store = new ArrayList<>();
    private final AtomicLong ids = new AtomicLong(1);

    private BodyMeasurementService service;
    private UserProfile profile;

    @BeforeEach
    void setUp() {
        AppUser user = new AppUser("measurement-test@example.com", "Measurement Test", null);
        ReflectionTestUtils.setField(user, "id", USER_ID);
        profile = new UserProfile(user, Sex.MALE, 25,
                new BigDecimal("170.00"), new BigDecimal("70.00"), 4,
                new BigDecimal("1.48"), new BigDecimal("0.12"),
                new BigDecimal("2.00"), new BigDecimal("0.80"));
        ReflectionTestUtils.setField(profile, "id", 10L);

        lenient().when(userRepository.getReferenceById(USER_ID)).thenReturn(user);
        lenient().when(profileRepository.findByUserId(USER_ID)).thenReturn(Optional.of(profile));
        lenient().when(profileRepository.saveAndFlush(any(UserProfile.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        lenient().when(measurementRepository.findByUserIdAndMeasuredOn(eq(USER_ID), any(LocalDate.class)))
                .thenAnswer(invocation -> {
                    LocalDate date = invocation.getArgument(1);
                    return store.stream()
                            .filter(measurement -> measurement.getMeasuredOn().equals(date))
                            .findFirst();
                });
        lenient().when(measurementRepository.saveAndFlush(any(BodyMeasurement.class)))
                .thenAnswer(invocation -> {
                    BodyMeasurement measurement = invocation.getArgument(0);
                    if (measurement.getId() == null) {
                        ReflectionTestUtils.setField(measurement, "id", ids.getAndIncrement());
                        store.add(measurement);
                    }
                    return measurement;
                });
        lenient().when(measurementRepository.findTopByUserIdOrderByMeasuredOnDescIdDesc(USER_ID))
                .thenAnswer(invocation -> store.stream()
                        .sorted(Comparator.comparing(BodyMeasurement::getMeasuredOn).reversed()
                                .thenComparing(BodyMeasurement::getId, Comparator.reverseOrder()))
                        .findFirst());
        lenient().when(measurementRepository.findByUserIdOrderByMeasuredOnDesc(USER_ID))
                .thenAnswer(invocation -> store.stream()
                        .sorted(Comparator.comparing(BodyMeasurement::getMeasuredOn).reversed()
                                .thenComparing(BodyMeasurement::getId, Comparator.reverseOrder()))
                        .toList());
        lenient().when(measurementRepository
                .findByUserIdAndMeasuredOnBetweenOrderByMeasuredOnAsc(eq(USER_ID), any(), any()))
                .thenAnswer(invocation -> {
                    LocalDate from = invocation.getArgument(1);
                    LocalDate to = invocation.getArgument(2);
                    return store.stream()
                            .filter(measurement -> !measurement.getMeasuredOn().isBefore(from)
                                    && !measurement.getMeasuredOn().isAfter(to))
                            .sorted(Comparator.comparing(BodyMeasurement::getMeasuredOn))
                            .toList();
                });

        service = new BodyMeasurementService(measurementRepository, userRepository, profileRepository,
                new AppTimeProperties("America/Mexico_City"));
    }

    private LocalDate today() {
        return LocalDate.now(ZONE);
    }

    private RecordBodyMeasurementRequest request(LocalDate date, String weight, String waist) {
        return new RecordBodyMeasurementRequest(date, new BigDecimal(weight),
                waist == null ? null : new BigDecimal(waist), null, null, null, null);
    }

    @Test
    void currentMeasurementUpdatesLatestAndProfileWeight() {
        service.recordMeasurement(USER_ID, request(today().minusDays(10), "72.00", "84.00"));

        BodyMeasurementResponse response = service.recordMeasurement(
                USER_ID, request(today(), "70.50", "82.00"));

        assertThat(response.measuredOn()).isEqualTo(today());
        assertThat(response.source()).isEqualTo(MeasurementSource.MANUAL);
        assertThat(service.getLatestMeasurement(USER_ID).id()).isEqualTo(response.id());
        assertThat(profile.getCurrentWeightKg()).isEqualByComparingTo("70.50");
    }

    @Test
    void backdatedMeasurementDoesNotOverrideNewerLatestOrProfileWeight() {
        BodyMeasurementResponse newer = service.recordMeasurement(
                USER_ID, request(today(), "70.00", "80.00"));

        BodyMeasurementResponse backdated = service.recordMeasurement(
                USER_ID, request(today().minusDays(5), "75.00", "88.00"));

        assertThat(backdated.measuredOn()).isEqualTo(today().minusDays(5));
        assertThat(store).hasSize(2);
        BodyMeasurementResponse latest = service.getLatestMeasurement(USER_ID);
        assertThat(latest.id()).isEqualTo(newer.id());
        assertThat(latest.weightKg()).isEqualByComparingTo("70.00");
        assertThat(profile.getCurrentWeightKg()).isEqualByComparingTo("70.00");
    }

    @Test
    void secondRecordOnSameDateConsolidatesIntoOneRow() {
        BodyMeasurementResponse first = service.recordMeasurement(
                USER_ID, request(today(), "70.00", "80.00"));

        BodyMeasurementResponse second = service.recordMeasurement(
                USER_ID, new RecordBodyMeasurementRequest(today(), new BigDecimal("69.20"),
                        new BigDecimal("79.50"), new BigDecimal("90.00"), new BigDecimal("18.50"),
                        "consolidated", MeasurementSource.DEVICE));

        assertThat(store).hasSize(1);
        assertThat(second.id()).isEqualTo(first.id());
        assertThat(second.weightKg()).isEqualByComparingTo("69.20");
        assertThat(second.waistCm()).isEqualByComparingTo("79.50");
        assertThat(second.hipCm()).isEqualByComparingTo("90.00");
        assertThat(second.bodyFatPct()).isEqualByComparingTo("18.50");
        assertThat(second.note()).isEqualTo("consolidated");
        assertThat(second.source()).isEqualTo(MeasurementSource.DEVICE);
        assertThat(profile.getCurrentWeightKg()).isEqualByComparingTo("69.20");
    }

    @Test
    void futureDateIsRejected() {
        assertThatThrownBy(() -> service.recordMeasurement(
                USER_ID, request(today().plusDays(1), "70.00", "80.00")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("future");
        assertThat(store).isEmpty();
    }

    @Test
    void weightOnlyRecordSucceedsWithNullOptionalFields() {
        BodyMeasurementResponse response = service.recordMeasurement(
                USER_ID, request(today().minusDays(2), "70.00", null));

        assertThat(response.waistCm()).isNull();
        assertThat(response.hipCm()).isNull();
        assertThat(response.bodyFatPct()).isNull();
        assertThat(response.note()).isNull();
        assertThat(store).hasSize(1);
        assertThat(profile.getCurrentWeightKg()).isEqualByComparingTo("70.00");
    }

    @Test
    void historyUsesRangeWhenBothBoundsArePresent() {
        service.recordMeasurement(USER_ID, request(today().minusDays(5), "72.00", null));
        service.recordMeasurement(USER_ID, request(today(), "70.00", null));

        List<BodyMeasurementResponse> ranged = service.getMeasurementHistory(
                USER_ID, today().minusDays(3), today());
        List<BodyMeasurementResponse> all = service.getMeasurementHistory(USER_ID, null, null);

        assertThat(ranged).extracting(BodyMeasurementResponse::measuredOn)
                .containsExactly(today());
        assertThat(all).extracting(BodyMeasurementResponse::measuredOn)
                .containsExactly(today(), today().minusDays(5));
    }

    @Test
    void currentWeightKgFollowsTheLatestMeasurement() {
        service.recordMeasurement(USER_ID, request(today().minusDays(3), "71.00", null));
        service.recordMeasurement(USER_ID, request(today(), "70.00", null));

        assertThat(service.currentWeightKg(USER_ID)).isEqualByComparingTo("70.00");
        store.clear();
        assertThat(service.currentWeightKg(USER_ID)).isNull();
    }
}
