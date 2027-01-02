package com.dropzone.chat.service;

import com.dropzone.chat.dto.MessageRow;
import com.dropzone.chat.dto.ChatApi.*;
import com.dropzone.room.dto.RoomApi.Member;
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
    public MemberScope authorize(UUID roomId, UUID session) {
        var actor = access.lockCurrent(roomId, session);
        return new MemberScope(roomId, session, actor.member().getId());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void check(MemberScope scope) {
        access.lockMember(scope).checkedTime();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public History page(UUID roomId, UUID session, long after, Long through, int limit) {
        var actor = access.lockCurrent(roomId, session);
        long ceiling = through == null ? actor.room().getLastSeq() : through;
        var rows = readPage(actor, after, ceiling, limit);
        var items = rows.stream().map(MessageTransactions::view).toList();
        actor.checkedTime();
        return new History(items, Long.toString(ceiling),
                !rows.isEmpty() && rows.getLast().seq() < ceiling);
    }

    private static ChatMessage view(MessageRow row) {
        Member author = new Member(row.membershipId(), row.displayName(), row.joinedAt(), row.owner());
        return new ChatMessage(row.messageId(), row.clientMessageId(), row.roomId(),
                Long.toString(row.seq()), author, row.text(), row.createdAt());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<MessageRow> history(MemberScope scope, long after, long through, int limit) {
        return readPage(access.lockMember(scope), after, through, limit);
    }

    private List<MessageRow> readPage(RoomAccess.LockedMember actor, long after, long through, int limit) {
        if (after < 0 || through < after || through > actor.room().getLastSeq() || limit < 1 || limit > 100) {
            throw new IllegalArgumentException("Invalid history page");
        }
        List<MessageRow> page = messages.history(actor.room().getId(), after, through, PageRequest.of(0, limit));
        actor.checkedTime();
        return page;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public UUID append(MemberScope scope, UUID clientMessageId, String text) {
        return store(scope, clientMessageId, text).message().messageId();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Stored store(MemberScope scope, UUID clientMessageId, String text) {
        RoomAccess.LockedMember actor = access.lockMember(scope);
        Message existing = messages.findBySenderIdAndClientMessageId(scope.membershipId(), clientMessageId)
                .orElse(null);
        if (existing != null) {
            if (!existing.getBody().equals(text)) {
                throw new IllegalArgumentException("Client message ID conflict");
            }
            return result(existing, actor, false);
        }
        Message message = new Message(actor.member(), clientMessageId, actor.room().nextSequence(),
                text, actor.checkedTime());
        return result(messages.save(message), actor, true);
    }

    private Stored result(Message message, RoomAccess.LockedMember actor, boolean created) {
        var sender = actor.member();
        var author = new Member(sender.getId(), sender.getDisplayName(), sender.getJoinedAt(), sender.isCreator());
        actor.checkedTime();
        return new Stored(new ChatMessage(message.getId(), message.getClientMessageId(), message.getRoomId(),
                Long.toString(message.getSeq()), author, message.getBody(), message.getCreatedAt()), created);
    }
}
