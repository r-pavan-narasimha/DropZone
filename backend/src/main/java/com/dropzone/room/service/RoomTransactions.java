package com.dropzone.room.service;

import com.dropzone.common.DomainFailure;
import com.dropzone.membership.dto.MemberScope;
import com.dropzone.membership.dto.MembershipChange;
import org.springframework.context.ApplicationEventPublisher;
import com.dropzone.membership.entity.Membership;
import com.dropzone.membership.repository.MembershipRepository;
import com.dropzone.messaging.entity.OutboxEvent;
import com.dropzone.messaging.repository.OutboxEventRepository;
import com.dropzone.room.entity.Room;
import com.dropzone.room.repository.RoomRepository;
import com.dropzone.session.entity.AnonymousSession;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class RoomTransactions {
    private final RoomRepository rooms;
    private final MembershipRepository memberships;
    private final OutboxEventRepository outbox;
    private final RoomAccess access;
    private final ApplicationEventPublisher events;

    public RoomTransactions(RoomRepository rooms, MembershipRepository memberships,
                            OutboxEventRepository outbox, RoomAccess access, ApplicationEventPublisher events) {
        this.events = events;
        this.rooms = rooms;
        this.memberships = memberships;
        this.outbox = outbox;
        this.access = access;
    }

    public MemberScope insertWithCreator(String code, int minutes, UUID sessionId, String displayName) {
        Instant now = RoomAccess.now();
        Room room = rooms.saveAndFlush(new Room(code, now, now.plus(minutes, ChronoUnit.MINUTES)));
        return admit(room, sessionId, displayName, true);
    }

    public MemberScope admitByCode(String code, UUID sessionId, String displayName) {
        UUID roomId = rooms.findActiveId(code, RoomAccess.now()).orElseThrow();
        Room room = access.lockRoom(roomId);
        if (!room.getCode().equals(code)) {
            throw new DomainFailure(DomainFailure.Reason.MISSING);
        }
        return admit(room, sessionId, displayName, false);
    }

    private MemberScope admit(Room room, UUID sessionId, String displayName, boolean creator) {
        AnonymousSession session = access.lockSession(sessionId);
        Instant now = RoomAccess.now();
        session.requireValid(now);
        room.requireActive(now);
        for (Membership stale : memberships.expiredSeats(room.getId(), now)) {
            stale.leave(now);
        }
        Membership member = memberships.findActive(room.getId(), sessionId).orElse(null);
        if (member == null) {
            if (memberships.countActive(room.getId()) >= room.getParticipantCapacity()) {
                throw new DomainFailure(DomainFailure.Reason.FULL);
            }
            member = memberships.save(new Membership(room.getId(), session, displayName, now, creator));
            events.publishEvent(new MembershipChange(room.getId(), member.getId(), displayName, true));
        }
        Instant checked = RoomAccess.now();
        session.requireValid(checked);
        room.requireActive(checked);
        session.extendTo(checked.plus(24, ChronoUnit.HOURS));
        return new MemberScope(room.getId(), sessionId, member.getId());
    }

    public void leave(MemberScope scope) {
        RoomAccess.LockedMember actor = access.lockMember(scope);
        actor.member().leave(actor.checkedTime());
        events.publishEvent(new MembershipChange(scope.roomId(), scope.membershipId(),
                actor.member().getDisplayName(), false));
    }

    public boolean recordExpiry(UUID roomId) {
        Room room = access.lockRoom(roomId);
        Instant now = RoomAccess.now();
        if (!room.expireIfDue(now)) {
            return false;
        }
        outbox.save(new OutboxEvent(roomId, now));
        return true;
    }
}
