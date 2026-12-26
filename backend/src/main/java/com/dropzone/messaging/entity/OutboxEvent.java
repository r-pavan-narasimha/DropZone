package com.dropzone.messaging.entity;

import com.dropzone.common.entity.IdentifiedEntity;
import com.dropzone.messaging.dto.ExpiryPayload;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "event_outbox")
public class OutboxEvent extends IdentifiedEntity {
    public enum State { PENDING, CLAIMED, PUBLISHED }

    private UUID roomId;
    private String eventType;
    private Instant occurredAt;
    private Instant availableAt;
    private int attempts;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private State state;
    private UUID leaseOwner;
    private Instant leaseUntil;
    private Instant publishedAt;

    protected OutboxEvent() {
    }

    public OutboxEvent(UUID roomId, Instant occurredAt) {
        this.roomId = roomId;
        eventType = "room.expired.v1";
        this.occurredAt = occurredAt;
        availableAt = occurredAt;
        state = State.PENDING;
    }

    public ExpiryPayload payload() {
        return new ExpiryPayload(getId(), eventType, roomId, occurredAt);
    }

    public void claim(UUID owner, Instant now, Instant until) {
        if (owner == null || !until.isAfter(now) || now.isBefore(availableAt)
                || state == State.PUBLISHED || (leaseUntil != null && now.isBefore(leaseUntil))) {
            throw new IllegalStateException("Event unavailable");
        }
        state = State.CLAIMED;
        leaseOwner = owner;
        leaseUntil = until;
        attempts++;
    }

    public void retry(UUID owner, Instant now, Instant nextAttempt) {
        if (nextAttempt.isBefore(now)) {
            throw new IllegalArgumentException("Retry time is in the past");
        }
        clearLease(owner, now);
        availableAt = nextAttempt;
        state = State.PENDING;
    }

    public void published(UUID owner, Instant now) {
        clearLease(owner, now);
        publishedAt = now;
        state = State.PUBLISHED;
    }

    private void clearLease(UUID owner, Instant now) {
        if (state != State.CLAIMED || !leaseOwner.equals(owner) || !now.isBefore(leaseUntil)) {
            throw new IllegalStateException("Stale publication lease");
        }
        leaseOwner = null;
        leaseUntil = null;
    }

    public UUID getRoomId() {
        return roomId;
    }

    public String getEventType() {
        return eventType;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public Instant getAvailableAt() {
        return availableAt;
    }

    public int getAttempts() {
        return attempts;
    }

    public State getState() {
        return state;
    }

    public UUID getLeaseOwner() {
        return leaseOwner;
    }

    public Instant getLeaseUntil() {
        return leaseUntil;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }
}
