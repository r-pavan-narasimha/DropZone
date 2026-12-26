package com.dropzone.chat.service;

import com.dropzone.chat.dto.MessageRow;
import com.dropzone.chat.entity.Message;
import com.dropzone.chat.repository.MessageRepository;
import com.dropzone.membership.dto.MemberScope;
import com.dropzone.room.service.RoomAccess;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class MessageTransactions {
    private final RoomAccess access;
    private final MessageRepository messages;

    public MessageTransactions(RoomAccess access, MessageRepository messages) {
        this.access = access;
        this.messages = messages;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<MessageRow> history(MemberScope scope, long after, long through, int limit) {
        RoomAccess.LockedMember actor = access.lockMember(scope);
        if (after < 0 || through < after || through > actor.room().getLastSeq() || limit < 1 || limit > 100) {
            throw new IllegalArgumentException("Invalid history page");
        }
        List<MessageRow> page = messages.history(scope.roomId(), after, through, PageRequest.of(0, limit));
        actor.checkedTime();
        return page;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public UUID append(MemberScope scope, UUID clientMessageId, String text) {
        RoomAccess.LockedMember actor = access.lockMember(scope);
        Message existing = messages.findBySenderIdAndClientMessageId(scope.membershipId(), clientMessageId)
                .orElse(null);
        if (existing != null) {
            if (!existing.getBody().equals(text)) {
                throw new IllegalArgumentException("Client message ID conflict");
            }
            return existing.getId();
        }
        Message message = new Message(actor.member(), clientMessageId, actor.room().nextSequence(),
                text, actor.checkedTime());
        return messages.save(message).getId();
    }
}
