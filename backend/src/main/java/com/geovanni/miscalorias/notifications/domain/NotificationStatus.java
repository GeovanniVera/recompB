package com.geovanni.miscalorias.notifications.domain;

/** Lifecycle of a single outbound notification attempt. */
public enum NotificationStatus {
    PENDING,
    SENT,
    FAILED,
    SKIPPED
}
