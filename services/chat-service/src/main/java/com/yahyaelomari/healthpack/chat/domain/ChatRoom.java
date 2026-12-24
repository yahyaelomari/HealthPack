package com.yahyaelomari.healthpack.chat.domain;

import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * Where a patient writes with one practitioner, or with the assistant. Whoever changes a room holds its row first, so
 * its messages are saved one after another and nothing here needs a version.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "chat_room")
public class ChatRoom {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false)
    private RoomType type;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    /** Null in the room of the assistant. */
    @Column(name = "practitioner_id", updatable = false)
    private UUID practitionerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private RoomStatus status;

    /** The last message, or the moment the room was opened. */
    @Column(name = "last_activity_at", nullable = false)
    private Instant lastActivityAt;

    @Column(name = "patient_read_at", nullable = false)
    private Instant patientReadAt;

    @Column(name = "practitioner_read_at", nullable = false)
    private Instant practitionerReadAt;

    @Column(name = "question_id")
    private UUID questionId;

    @Column(name = "answer_due_at")
    private Instant answerDueAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    private ChatRoom(RoomType type, UUID patientId, UUID practitionerId, Instant now) {
        this.type = type;
        this.patientId = patientId;
        this.practitionerId = practitionerId;
        this.status = RoomStatus.OPEN;
        // PostgreSQL keeps microseconds, so the answer now and the answer later are the same
        this.lastActivityAt = now.truncatedTo(ChronoUnit.MICROS);
        this.patientReadAt = lastActivityAt;
        this.practitionerReadAt = lastActivityAt;
    }

    public static ChatRoom between(UUID patientId, UUID practitionerId, Instant now) {
        return new ChatRoom(RoomType.CARE, patientId, practitionerId, now);
    }

    public static ChatRoom withAssistant(UUID patientId, Instant now) {
        return new ChatRoom(RoomType.ASSISTANT, patientId, null, now);
    }

    /** The side that a message of this sender is for. */
    public Side readerOf(Side sender) {
        if (sender != Side.PATIENT) {
            return Side.PATIENT;
        }
        return type == RoomType.CARE ? Side.PRACTITIONER : Side.ASSISTANT;
    }

    /**
     * Makes room for a new message.
     *
     * @return its time, later than that of every message before it, even when the clocks of two servers differ
     */
    public Instant addMessage(Instant now) {
        if (status == RoomStatus.CLOSED) {
            throw new StatusConflictException("This chat is closed and takes no more messages");
        }
        Instant time = now.truncatedTo(ChronoUnit.MICROS);
        lastActivityAt = time.isAfter(lastActivityAt) ? time : lastActivityAt.plus(1, ChronoUnit.MICROS);
        return lastActivityAt;
    }

    /** Whether the one it was written to has read it. The assistant reads everything at once. */
    public boolean isRead(Side sender, Instant sentAt) {
        Side reader = readerOf(sender);
        return reader == Side.ASSISTANT || !sentAt.isAfter(readUntil(reader));
    }

    /** @return false when this side had already read that far */
    public boolean markRead(Side reader, Instant until) {
        if (!until.isAfter(readUntil(reader))) {
            return false;
        }
        if (reader == Side.PATIENT) {
            patientReadAt = until;
        } else {
            practitionerReadAt = until;
        }
        return true;
    }

    public Instant readUntil(Side reader) {
        return reader == Side.PATIENT ? patientReadAt : practitionerReadAt;
    }

    public void close() {
        if (status == RoomStatus.CLOSED) {
            throw new StatusConflictException("This chat is already closed");
        }
        status = RoomStatus.CLOSED;
    }

    /** @return false when it was open */
    public boolean reopen() {
        if (status == RoomStatus.OPEN) {
            return false;
        }
        status = RoomStatus.OPEN;
        return true;
    }

    /** Whether the assistant is still working on a question. One that takes too long counts as given up. */
    public boolean isAnswering(Instant now) {
        return questionId != null && now.isBefore(answerDueAt);
    }

    public void startAnswer(UUID question, Instant dueAt) {
        questionId = question;
        answerDueAt = dueAt.truncatedTo(ChronoUnit.MICROS);
    }

    /** @return false when the question was given up and another one took its place, so nobody waits for this answer */
    public boolean endAnswer(UUID question) {
        if (!question.equals(questionId)) {
            return false;
        }
        questionId = null;
        answerDueAt = null;
        return true;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || (other instanceof ChatRoom room && id != null && id.equals(room.id));
    }

    @Override
    public int hashCode() {
        return ChatRoom.class.hashCode();
    }

    @Override
    public String toString() {
        return "ChatRoom{id=" + id + ", type=" + type + ", status=" + status + "}";
    }
}
