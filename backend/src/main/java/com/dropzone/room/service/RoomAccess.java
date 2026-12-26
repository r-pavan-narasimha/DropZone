package com.dropzone.room.service;

import com.dropzone.membership.dto.MemberScope;
import com.dropzone.membership.entity.Membership;
import com.dropzone.membership.repository.MembershipRepository;
import com.dropzone.room.entity.Room;
import com.dropzone.room.repository.RoomRepository;
import com.dropzone.session.entity.AnonymousSession;
import com.dropzone.session.repository.AnonymousSessionRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Component
@Transactional(propagation = Propagation.MANDATORY)
public class RoomAccess {
    private final RoomRepository rooms;
    private final AnonymousSessionRepository sessions;
    private final MembershipRepository memberships;

    public RoomAccess(RoomRepository rooms, AnonymousSessionRepository sessions, MembershipRepository memberships) {
        this.rooms = rooms;
        this.sessions = sessions;
        this.memberships = memberships;
    }

    public Room lockRoom(UUID id) {
        return rooms.lockById(id).orElseThrow();
    }

    AnonymousSession lockSession(UUID id) {
        return sessions.lockById(id).orElseThrow();
    }

    public LockedMember lockMember(MemberScope scope) {
        Room room = lockRoom(scope.roomId());
        AnonymousSession session = lockSession(scope.sessionId());
        Membership member = memberships.findActive(room.getId(), session.getId()).orElseThrow();
        if (!member.getId().equals(scope.membershipId())) {
            throw new IllegalStateException("Stale membership");
        }
        LockedMember locked = new LockedMember(room, session, member);
        locked.checkedTime();
        return locked;
    }

    public static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    /** Managed references for use only inside the caller's transaction. */
    public record LockedMember(Room room, AnonymousSession session, Membership member) {
        public Instant checkedTime() {
            Instant time = now();
            room.requireActive(time);
            session.requireValid(time);
            return time;
        }
    }
}
