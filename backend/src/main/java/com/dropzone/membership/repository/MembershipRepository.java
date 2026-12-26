package com.dropzone.membership.repository;

import com.dropzone.membership.entity.Membership;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MembershipRepository extends JpaRepository<Membership, UUID> {
    @Query("select m from Membership m where m.roomId = :roomId and m.session.id = :sessionId and m.state = 'ACTIVE'")
    Optional<Membership> findActive(UUID roomId, UUID sessionId);

    @Query("select count(m) from Membership m where m.roomId = :roomId and m.state = 'ACTIVE'")
    long countActive(UUID roomId);

    @Query("""
            select m from Membership m where m.roomId = :roomId and m.state = 'ACTIVE'
            and m.session.expiresAt <= :now
            """)
    List<Membership> expiredSeats(UUID roomId, Instant now);

    @Query("""
            select m from Membership m where m.roomId = :roomId and m.state = 'ACTIVE'
            and m.session.expiresAt > :now order by m.creator desc, m.joinedAt, m.id
            """)
    List<Membership> participants(UUID roomId, Instant now);
}
