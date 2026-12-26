package com.dropzone.messaging.repository;

import com.dropzone.messaging.entity.OutboxEvent;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Transactional(propagation = Propagation.MANDATORY)
    @Query("select e from OutboxEvent e where e.id = :id")
    Optional<OutboxEvent> lockById(UUID id);

    @Transactional(propagation = Propagation.MANDATORY)
    @Query(value = """
            SELECT * FROM event_outbox
            WHERE (state = 'PENDING' AND available_at <= :now)
               OR (state = 'CLAIMED' AND lease_until <= :now)
            ORDER BY available_at, id LIMIT :batchSize FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<OutboxEvent> lockDue(Instant now, int batchSize);

    Optional<OutboxEvent> findByRoomId(UUID roomId);
}
