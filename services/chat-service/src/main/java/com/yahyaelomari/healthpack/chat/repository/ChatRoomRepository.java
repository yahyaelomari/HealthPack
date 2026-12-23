package com.yahyaelomari.healthpack.chat.repository;

import com.yahyaelomari.healthpack.chat.domain.ChatRoom;
import com.yahyaelomari.healthpack.chat.domain.RoomStatus;
import com.yahyaelomari.healthpack.chat.domain.RoomType;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ChatRoomRepository extends JpaRepository<ChatRoom, UUID> {

    /** The room, which nobody else can change before this transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ChatRoom> findAndHoldById(UUID id);

    Optional<ChatRoom> findByPatientIdAndPractitionerId(UUID patientId, UUID practitionerId);

    Optional<ChatRoom> findByPatientIdAndType(UUID patientId, RoomType type);

    /**
     * The rooms of one person, the last message first. Written by hand, because in a derived query a null means "is
     * null" and would find the rooms of every assistant. Here a null finds nothing.
     */
    @Query("""
            SELECT r FROM ChatRoom r WHERE r.patientId = :patientId OR r.practitionerId = :practitionerId
            ORDER BY r.lastActivityAt DESC, r.id DESC""")
    Page<ChatRoom> findOf(UUID patientId, UUID practitionerId, Pageable pageable);

    List<ChatRoom> findTop100ByPatientIdAndTypeAndStatusOrderByLastActivityAtDesc(
            UUID patientId, RoomType type, RoomStatus status);

    List<ChatRoom> findTop100ByPractitionerIdAndStatusOrderByLastActivityAtDesc(UUID practitionerId, RoomStatus status);
}
