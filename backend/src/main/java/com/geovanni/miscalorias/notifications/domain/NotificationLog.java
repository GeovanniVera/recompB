package com.geovanni.miscalorias.notifications.domain;

import java.time.Instant;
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

/**
 * Audit record for one deduplicated outbound notification. The unique
 * dedupe_key is the concurrency guard that allows at most one SENT row per key.
 */
@Entity
@Table(name = "notification_log")
public class NotificationLog {

    private static final int ERROR_MESSAGE_MAX_LENGTH = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Column(name = "notification_type", nullable = false, length = 50)
    private String notificationType;

    @Column(name = "dedupe_key", nullable = false, length = 160)
    private String dedupeKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private NotificationStatus status;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected NotificationLog() {
    }

    public NotificationLog(AppUser user, String notificationType, String dedupeKey,
            NotificationStatus status, String errorMessage) {
        this.user = Objects.requireNonNull(user, "user must not be null");
        this.notificationType = Objects.requireNonNull(notificationType, "notificationType must not be null");
        this.dedupeKey = Objects.requireNonNull(dedupeKey, "dedupeKey must not be null");
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.errorMessage = errorMessage;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    /** Marks the delivery as completed at the given instant. */
    public void markSent(Instant instant) {
        this.status = NotificationStatus.SENT;
        this.sentAt = instant;
        this.errorMessage = null;
    }

    /** Marks the delivery as failed, keeping a bounded diagnostic message. */
    public void markFailed(String message) {
        this.status = NotificationStatus.FAILED;
        if (message != null && message.length() > ERROR_MESSAGE_MAX_LENGTH) {
            this.errorMessage = message.substring(0, ERROR_MESSAGE_MAX_LENGTH);
        } else {
            this.errorMessage = message;
        }
    }

    public Long getId() {
        return id;
    }

    public AppUser getUser() {
        return user;
    }

    public String getNotificationType() {
        return notificationType;
    }

    public String getDedupeKey() {
        return dedupeKey;
    }

    public NotificationStatus getStatus() {
        return status;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public Instant getSentAt() {
        return sentAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
