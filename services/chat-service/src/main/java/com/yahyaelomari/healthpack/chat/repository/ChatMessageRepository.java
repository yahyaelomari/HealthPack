package com.yahyaelomari.healthpack.chat.repository;

import com.yahyaelomari.healthpack.chat.domain.ChatMessage;
import com.yahyaelomari.healthpack.chat.domain.Side;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, UUID> {

    Optional<ChatMessage> findByRoomIdAndClientId(UUID roomId, UUID clientId);

    Optional<ChatMessage> findByIdAndRoomId(UUID id, UUID roomId);

    /** The newest first. */
    List<ChatMessage> findByRoomIdOrderBySentAtDesc(UUID roomId, Limit limit);

    /** The newest first. No two messages of a room have the same time, so none is left out or shown twice. */
    List<ChatMessage> findByRoomIdAndSentAtBeforeOrderBySentAtDesc(UUID roomId, Instant before, Limit limit);

    /** The first one that the reader has not seen. */
    Optional<ChatMessage> findFirstByRoomIdAndSenderNotAndSentAtAfterOrderBySentAt(
            UUID roomId, Side reader, Instant readUntil);

    /** Rooms without an unread message are left out. The IDs are those of the reader, and may be null. */
    @Query("""
            SELECT new com.yahyaelomari.healthpack.chat.repository.UnreadCount(m.roomId, count(m))
            FROM ChatMessage m JOIN ChatRoom r ON r.id = m.roomId
            WHERE m.roomId IN :roomIds
              AND ((r.patientId = :patientId AND m.sender <> Side.PATIENT AND m.sentAt > r.patientReadAt)
                OR (r.practitionerId = :practitionerId AND m.sender <> Side.PRACTITIONER
                    AND m.sentAt > r.practitionerReadAt))
            GROUP BY m.roomId""")
    List<UnreadCount> countUnread(Collection<UUID> roomIds, UUID patientId, UUID practitionerId);
}
