package com.yahyaelomari.healthpack.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.UpdateTimestamp;

/** What someone wants to receive, and when they want to be left alone. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "notification_preference")
public class NotificationPreference {

    @Id
    @Column(name = "recipient_id", nullable = false, updatable = false)
    private UUID recipientId;

    @Column(name = "email_enabled", nullable = false)
    private boolean emailEnabled;

    @Column(name = "sms_enabled", nullable = false)
    private boolean smsEnabled;

    /** Both are null for someone without quiet hours. */
    @Column(name = "quiet_start")
    private LocalTime quietStart;

    @Column(name = "quiet_end")
    private LocalTime quietEnd;

    @Column(name = "time_zone", nullable = false, length = 64)
    private ZoneId timeZone;

    @Version
    @Column(name = "version", nullable = false)
    private Long version; // null until it is stored, which is how Spring Data tells a new row from a changed one

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public NotificationPreference(
            UUID recipientId,
            boolean emailEnabled,
            boolean smsEnabled,
            LocalTime quietStart,
            LocalTime quietEnd,
            ZoneId timeZone) {
        this.recipientId = Objects.requireNonNull(recipientId, "recipientId is required");
        set(emailEnabled, smsEnabled, quietStart, quietEnd, timeZone);
    }

    public void change(
            boolean emailEnabled, boolean smsEnabled, LocalTime quietStart, LocalTime quietEnd, ZoneId timeZone) {
        set(emailEnabled, smsEnabled, quietStart, quietEnd, timeZone);
    }

    private void set(
            boolean emailEnabled, boolean smsEnabled, LocalTime quietStart, LocalTime quietEnd, ZoneId timeZone) {
        if ((quietStart == null) != (quietEnd == null)) {
            throw new IllegalArgumentException("quiet hours need a start and an end");
        }
        this.emailEnabled = emailEnabled;
        this.smsEnabled = smsEnabled;
        this.quietStart = quietStart;
        this.quietEnd = quietEnd;
        this.timeZone = Objects.requireNonNull(timeZone, "timeZone is required");
    }

    /** Now, or the end of the quiet hours when it is quiet. They may run past midnight. */
    public Instant earliestSend(Instant now) {
        if (quietStart == null || quietStart.equals(quietEnd)) {
            return now;
        }
        ZonedDateTime here = now.atZone(timeZone);
        LocalTime time = here.toLocalTime();
        boolean started = !time.isBefore(quietStart);
        boolean ended = !time.isBefore(quietEnd);
        boolean overnight = quietStart.isAfter(quietEnd);
        boolean quiet = overnight ? started || !ended : started && !ended;
        if (!quiet) {
            return now;
        }
        LocalDate lastDay = overnight && started ? here.toLocalDate().plusDays(1) : here.toLocalDate();
        return lastDay.atTime(quietEnd).atZone(timeZone).toInstant();
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof NotificationPreference other && recipientId.equals(other.recipientId));
    }

    @Override
    public int hashCode() {
        return recipientId.hashCode();
    }

    @Override
    public String toString() {
        return "NotificationPreference{recipientId=" + recipientId + "}";
    }
}
