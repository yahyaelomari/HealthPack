package com.yahyaelomari.healthpack.chat.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** What somebody wrote. It never changes: whether it was read is kept in the room. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "chat_message")
public class ChatMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "room_id", nullable = false, updatable = false)
    private UUID roomId;

    @Enumerated(EnumType.STRING)
    @Column(name = "sender", nullable = false, updatable = false)
    private Side sender;

    @Column(name = "body", nullable = false, updatable = false)
    private String body;

    /** Chosen by the app of whoever wrote it. The assistant has none. */
    @Column(name = "client_id", updatable = false)
    private UUID clientId;

    /** Only for an answer of the assistant. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "citations", updatable = false)
    private List<Citation> citations;

    @Column(name = "sent_at", nullable = false, updatable = false)
    private Instant sentAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Builder
    public ChatMessage(UUID roomId, Side sender, String body, UUID clientId, List<Citation> citations, Instant sentAt) {
        this.roomId = roomId;
        this.sender = sender;
        this.body = body;
        this.clientId = clientId;
        this.citations = citations;
        this.sentAt = sentAt;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || (other instanceof ChatMessage message && id != null && id.equals(message.id));
    }

    @Override
    public int hashCode() {
        return ChatMessage.class.hashCode();
    }

    @Override
    public String toString() {
        return "ChatMessage{id=" + id + ", sender=" + sender + "}";
    }
}
