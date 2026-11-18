package com.geovanni.miscalorias.notifications.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.geovanni.miscalorias.auth.domain.AppUser;
import com.geovanni.miscalorias.auth.repository.AppUserRepository;
import com.geovanni.miscalorias.notifications.domain.NotificationLog;
import com.geovanni.miscalorias.notifications.domain.NotificationStatus;
import com.geovanni.miscalorias.notifications.repository.NotificationLogRepository;
import com.geovanni.miscalorias.shared.web.ResourceNotFoundException;
import com.geovanni.miscalorias.telegram.TelegramClient;

/**
 * Records and delivers a notification with a durable trace. The unique
 * dedupe_key guarantees at most one SENT row per logical notification, so a
 * repeated sweep never resends a message it already delivered.
 */
@Service
public class NotificationLogService {

    private final NotificationLogRepository repository;
    private final AppUserRepository appUserRepository;
    private final TelegramClient telegramClient;
    private final Clock clock;

    public NotificationLogService(NotificationLogRepository repository,
            AppUserRepository appUserRepository, TelegramClient telegramClient, Clock clock) {
        this.repository = repository;
        this.appUserRepository = appUserRepository;
        this.telegramClient = telegramClient;
        this.clock = clock;
    }

    /**
     * Sends the message once per dedupe key and stores the result. A user with
     * no linked Telegram chat produces a SKIPPED row without any invented id.
     */
    @Transactional
    public NotificationLog recordAndSend(Long userId, String notificationType, String dedupeKey, String message) {
        if (repository.existsByDedupeKeyAndStatus(dedupeKey, NotificationStatus.SENT)) {
            return repository.findByDedupeKey(dedupeKey).orElse(null);
        }

        AppUser user = appUserRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No existe el usuario %d".formatted(userId)));

        if (user.getTelegramChatId() == null) {
            NotificationLog skipped = new NotificationLog(
                    user, notificationType, dedupeKey, NotificationStatus.SKIPPED, null);
            return repository.saveAndFlush(skipped);
        }

        NotificationLog log;
        try {
            log = repository.saveAndFlush(new NotificationLog(
                    user, notificationType, dedupeKey, NotificationStatus.PENDING, null));
        } catch (DataIntegrityViolationException ex) {
            // Another transaction won the race for this dedupe key.
            NotificationLog existing = repository.findByDedupeKey(dedupeKey).orElse(null);
            if (existing != null) {
                return existing;
            }
            throw ex;
        }

        try {
            telegramClient.sendMessage(user.getTelegramChatId(), message);
            log.markSent(Instant.now(clock));
        } catch (RuntimeException ex) {
            log.markFailed(ex.getMessage());
        }
        return repository.saveAndFlush(log);
    }
}
