package com.dropzone.session.entity;

import com.dropzone.common.DomainFailure;
import com.dropzone.common.entity.IdentifiedEntity;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "sessions")
public class AnonymousSession extends IdentifiedEntity {
    @Column(columnDefinition="binary(32)")
    private byte[] tokenHash;
    private Instant createdAt;
    private Instant expiresAt;

    protected AnonymousSession() {
    }

    public AnonymousSession(byte[] tokenHash, Instant createdAt, Instant expiresAt) {
        if (tokenHash.length != 32) {
            throw new IllegalArgumentException("Expected a 32-byte token digest");
        }
        this.tokenHash = tokenHash.clone();
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public void requireValid(Instant now) {
        if (now.isBefore(createdAt) || !now.isBefore(expiresAt)) {
            throw new DomainFailure(DomainFailure.Reason.SESSION);
        }
    }

    public void extendTo(Instant deadline) {
        if (deadline.isAfter(expiresAt)) {
            expiresAt = deadline;
        }
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
