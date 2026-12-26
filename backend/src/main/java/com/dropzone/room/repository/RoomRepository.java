package com.dropzone.room.repository;

import com.dropzone.room.entity.Room;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

public interface RoomRepository extends JpaRepository<Room, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Transactional(propagation = Propagation.MANDATORY)
    @Query("select e from Room e where e.id = :id")
    Optional<Room> lockById(UUID id);

    @Query("select r.id from Room r where r.code = :code and r.state = 'ACTIVE' and r.expiresAt > :now")
    Optional<UUID> findActiveId(String code, Instant now);

    @Query("select r.id from Room r where r.state = 'ACTIVE' and r.expiresAt <= :now order by r.expiresAt, r.id")
    List<UUID> findDue(Instant now, Pageable page);
}
