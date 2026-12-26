package com.dropzone.file.repository;

import com.dropzone.file.entity.StorageReservation;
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

public interface StorageReservationRepository extends JpaRepository<StorageReservation, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Transactional(propagation = Propagation.MANDATORY)
    Optional<StorageReservation> findByRoomIdAndFileId(UUID roomId, UUID fileId);

    @Query("""
            select r from StorageReservation r where r.state = 'HELD' and r.deadline <= :now
            order by r.deadline, r.id
            """)
    List<StorageReservation> staleHolds(Instant now, Pageable page);
}
