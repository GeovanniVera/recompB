package com.geovanni.miscalorias.profile.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.geovanni.miscalorias.profile.domain.ActivityProfile;

public interface ActivityProfileRepository extends JpaRepository<ActivityProfile, Long> {

    /** Current row for a user: the only one with {@code valid_to IS NULL}. */
    Optional<ActivityProfile> findFirstByUserIdAndValidToIsNullOrderByValidFromDesc(Long userId);

    /** Full history, newest first. */
    List<ActivityProfile> findByUserIdOrderByValidFromDescIdDesc(Long userId);
}
