package com.dropzone.room.entity;

import com.dropzone.common.DomainFailure;
import com.dropzone.common.entity.IdentifiedEntity;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "rooms")
public class Room extends IdentifiedEntity {
    public enum State { ACTIVE, EXPIRED, CLEANING }

    private String code;
    private Instant createdAt;
    private Instant expiresAt;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private State state;
    private long usedBytes;
    private long reservedBytes;
    private long storageLimit;
    private int participantCapacity;
    private long lastSeq;
    private UUID cleanupOwner;
    private Instant leaseUntil;
    private int cleanupAttempts;

    protected Room() {
    }

    public Room(String code, Instant createdAt, Instant expiresAt) {
        this(code, createdAt, expiresAt, 10, 100_000_000L);
    }

    public Room(String code, Instant createdAt, Instant expiresAt, int capacity, long storageLimit) {
        this.code = code;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.participantCapacity = capacity;
        this.storageLimit = storageLimit;
        state = State.ACTIVE;
    }

    public void requireActive(Instant now) {
        if (state != State.ACTIVE || now.isBefore(createdAt) || !now.isBefore(expiresAt)) {
            throw new DomainFailure(DomainFailure.Reason.EXPIRED);
        }
    }

    public long nextSequence() {
        return ++lastSeq;
    }

    public void reserve(long bytes) {
        if (bytes < 1 || bytes > 10_000_000L) {
            throw new IllegalArgumentException("Invalid file size");
        }
        if (bytes > storageLimit - usedBytes - reservedBytes) {
            throw new IllegalStateException("Storage limit reached");
        }
        reservedBytes += bytes;
    }

    public void release(long bytes) {
        if (bytes <= 0 || bytes > reservedBytes) {
            throw new IllegalStateException("Reservation accounting mismatch");
        }
        reservedBytes -= bytes;
    }

    public void commitBytes(long bytes) {
        release(bytes);
        usedBytes += bytes;
    }

    public boolean expireIfDue(Instant now) {
        if (state != State.ACTIVE || now.isBefore(expiresAt)) {
            return false;
        }
        state = State.EXPIRED;
        return true;
    }

    public void closeEarly(Instant now) {
        requireActive(now);
        state = State.EXPIRED;
    }

    public boolean claimCleanup(UUID owner, Instant now, Instant until) {
        if (state == State.ACTIVE || (leaseUntil != null && now.isBefore(leaseUntil))) {
            return false;
        }
        if (owner == null || !until.isAfter(now)) {
            throw new IllegalArgumentException("Invalid cleanup lease");
        }
        state = State.CLEANING;
        cleanupOwner = owner;
        leaseUntil = until;
        cleanupAttempts++;
        return true;
    }

    public String getCode() {
        return code;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public State getState() {
        return state;
    }

    public long getUsedBytes() {
        return usedBytes;
    }

    public long getReservedBytes() {
        return reservedBytes;
    }

    public long getStorageLimit() {
        return storageLimit;
    }

    public int getParticipantCapacity() {
        return participantCapacity;
    }

    public long getLastSeq() {
        return lastSeq;
    }

    public UUID getCleanupOwner() {
        return cleanupOwner;
    }

    public Instant getLeaseUntil() {
        return leaseUntil;
    }

    public int getCleanupAttempts() {
        return cleanupAttempts;
    }
}
