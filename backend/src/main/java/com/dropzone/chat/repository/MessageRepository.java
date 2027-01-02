package com.dropzone.chat.repository;

import com.dropzone.chat.dto.MessageRow;
import com.dropzone.chat.entity.Message;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MessageRepository extends JpaRepository<Message, UUID> {
    Optional<Message> findBySenderIdAndClientMessageId(UUID membershipId, UUID clientMessageId);

    @Query("""
            select new com.dropzone.chat.dto.MessageRow(
                m.id, m.clientMessageId, m.roomId, m.seq, s.id, s.displayName, s.joinedAt, s.creator, m.body, m.createdAt)
            from Message m join m.sender s
            where m.roomId = :roomId and m.seq > :afterSeq and m.seq <= :throughSeq order by m.seq
            """)
    List<MessageRow> history(UUID roomId, long afterSeq, long throughSeq, Pageable page);
}
