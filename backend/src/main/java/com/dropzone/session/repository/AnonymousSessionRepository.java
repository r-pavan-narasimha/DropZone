package com.dropzone.session.repository;

import com.dropzone.session.entity.AnonymousSession;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

public interface AnonymousSessionRepository extends JpaRepository<AnonymousSession, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Transactional(propagation = Propagation.MANDATORY)
    @Query("select e from AnonymousSession e where e.id = :id")
    Optional<AnonymousSession> lockById(UUID id);

    Optional<AnonymousSession> findByTokenHashAndExpiresAtAfter(byte[] tokenHash, Instant now);
}
