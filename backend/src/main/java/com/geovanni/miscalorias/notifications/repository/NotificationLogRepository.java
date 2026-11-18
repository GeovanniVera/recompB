package com.geovanni.miscalorias.notifications.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.geovanni.miscalorias.notifications.domain.NotificationLog;
import com.geovanni.miscalorias.notifications.domain.NotificationStatus;

public interface NotificationLogRepository extends JpaRepository<NotificationLog, Long> {

    boolean existsByDedupeKeyAndStatus(String dedupeKey, NotificationStatus status);

    Optional<NotificationLog> findByDedupeKey(String dedupeKey);
}
