package com.dropzone.room.service;

import com.dropzone.common.DomainFailure;
import com.dropzone.membership.dto.MemberScope;
import com.dropzone.chat.socket.ChatConnections;
import com.dropzone.membership.entity.Membership;
import com.dropzone.membership.repository.MembershipRepository;
import com.dropzone.messaging.entity.OutboxEvent;
import com.dropzone.messaging.repository.OutboxEventRepository;
import com.dropzone.room.dto.RoomApi.Member;
import com.dropzone.room.dto.RoomApi.Participants;
import com.dropzone.room.dto.RoomApi.RoomView;
import com.dropzone.room.entity.Room;
import com.dropzone.room.service.RoomAccess.LockedMember;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class RoomService {
    private final ChatConnections connections;
    private final RoomTransactions transactions;
    private final RoomAccess access;
    private final MembershipRepository memberships;
    private final OutboxEventRepository outbox;

    public RoomService(RoomTransactions transactions, RoomAccess access,
                       MembershipRepository memberships, OutboxEventRepository outbox, ChatConnections connections) {
        this.connections = connections;
        this.transactions = transactions;
        this.access = access;
        this.memberships = memberships;
        this.outbox = outbox;
    }

    RoomView create(UUID sessionId, int minutes, String code, String name) {
        return view(access.lockMember(transactions.insertWithCreator(code, minutes, sessionId, name)));
    }

    RoomView join(UUID sessionId, String code, String name) {
        return view(access.lockMember(transactions.admitByCode(code, sessionId, name)));
    }

    public RoomView info(UUID roomId, UUID sessionId) {
        return view(access.lockCurrent(roomId, sessionId));
    }

    public Participants participants(UUID roomId, UUID sessionId) {
        LockedMember actor = access.lockCurrent(roomId, sessionId);
        Instant snapshot = actor.checkedTime();
        var items = memberships.participants(roomId, snapshot).stream().map(RoomService::member).toList();
        actor.checkedTime();
        var online = items.stream().map(Member::membershipId).filter(connections::online).toList();
        return new Participants(items, snapshot, online);
    }

    public void leave(UUID roomId, UUID sessionId) {
        LockedMember actor = access.lockCurrent(roomId, sessionId);
        transactions.leave(new MemberScope(roomId, sessionId, actor.member().getId()));
    }

    public void close(UUID roomId, UUID sessionId) {
        LockedMember actor = access.lockCurrent(roomId, sessionId);
        if (!actor.member().isCreator()) {
            throw new DomainFailure(DomainFailure.Reason.FORBIDDEN);
        }
        Instant now = actor.checkedTime();
        actor.room().closeEarly(now);
        outbox.save(new OutboxEvent(roomId, now));
    }

    private static Member member(Membership membership) {
        return new Member(membership.getId(), membership.getDisplayName(), membership.getJoinedAt(),
                membership.isCreator());
    }

    private static RoomView view(LockedMember actor) {
        Room room = actor.room();
        return new RoomView(room.getId(), room.getCode(), member(actor.member()), room.getCreatedAt(),
                room.getExpiresAt(), actor.checkedTime(), Long.toString(room.getLastSeq()),
                room.getUsedBytes(), room.getReservedBytes());
    }
}
