package com.geovanni.miscalorias.profile.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class UserProfileTest {

    private static final LocalDate REFERENCE = LocalDate.of(2026, 11, 17);

    private UserProfile profile(Integer legacyAge) {
        return new UserProfile(null, Sex.MALE, legacyAge == null ? 25 : legacyAge,
                null, null, 0, null, null, null, null);
    }

    @Test
    void calculatesAgeFromBirthDate() {
        UserProfile profile = profile(null);
        profile.setBirthDate(LocalDate.of(2000, 5, 10), REFERENCE);

        assertThat(profile.calculateAge(REFERENCE)).isEqualTo(26);
    }

    @Test
    void fallsBackToLegacyAgeWhenBirthDateIsMissing() {
        assertThat(profile(41).calculateAge(REFERENCE)).isEqualTo(41);
    }

    @Test
    void rejectsProfilesYoungerThanEighteen() {
        UserProfile profile = profile(null);

        assertThatThrownBy(() -> profile.setBirthDate(LocalDate.of(2010, 1, 1), REFERENCE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("al menos 18");
    }

    @Test
    void acceptsExactlyEighteenYears() {
        UserProfile profile = profile(null);
        profile.setBirthDate(LocalDate.of(2008, 11, 17), REFERENCE);

        assertThat(profile.calculateAge(REFERENCE)).isEqualTo(18);
    }

    @Test
    void rejectsFutureBirthDates() {
        UserProfile profile = profile(null);

        assertThatThrownBy(() -> profile.setBirthDate(REFERENCE.plusDays(1), REFERENCE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("futuro");
    }
}
