package com.dropzone.membership.entity;

import com.dropzone.common.entity.IdentifiedEntity;
import com.dropzone.session.entity.AnonymousSession;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "memberships")
public class Membership extends IdentifiedEntity {
    public enum State { ACTIVE, LEFT }

    private UUID roomId;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id")
    private AnonymousSession session;
    private String displayName;
    private Instant joinedAt;
    private Instant leftAt;
    @Column(updatable = false)
    private boolean creator;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private State state;

    protected Membership() {
    }

    public Membership(UUID roomId, AnonymousSession session, String displayName, Instant joinedAt) {
        this(roomId, session, displayName, joinedAt, false);
    }

    public Membership(UUID roomId, AnonymousSession session, String displayName, Instant joinedAt, boolean creator) {
        this.creator = creator;
        this.roomId = roomId;
        this.session = session;
        this.displayName = displayName;
        this.joinedAt = joinedAt;
        state = State.ACTIVE;
    }

    public void leave(Instant now) {
        if (state == State.ACTIVE) {
            state = State.LEFT;
            leftAt = now;
        }
    }

    public boolean isCreator() {
        return creator;
    }

    public UUID getRoomId() {
        return roomId;
    }

    public AnonymousSession getSession() {
        return session;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Instant getJoinedAt() {
        return joinedAt;
    }

    public Instant getLeftAt() {
        return leftAt;
    }

    public State getState() {
        return state;
    }
}
