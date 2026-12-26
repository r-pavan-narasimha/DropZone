package com.dropzone.file.entity;

import com.dropzone.common.entity.IdentifiedEntity;
import com.dropzone.membership.entity.Membership;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "files")
public class SharedFile extends IdentifiedEntity {
    public enum State { PENDING, READY, FAILED }

    private UUID roomId;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "membership_id")
    private Membership uploader;
    private UUID requestId;
    private String filename;
    private String objectKey;
    private long sizeBytes;
    private String contentType;
    @Column(columnDefinition="binary(32)")
    private byte[] checksum;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private State state;
    private Instant createdAt;

    protected SharedFile() {
    }

    public SharedFile(Membership uploader, UUID requestId, String filename, long sizeBytes,
                      String contentType, Instant createdAt) {
        this.roomId = uploader.getRoomId();
        this.uploader = uploader;
        this.requestId = requestId;
        this.filename = filename;
        this.sizeBytes = sizeBytes;
        this.contentType = contentType;
        this.createdAt = createdAt;
        this.state = State.PENDING;
    }

    @PrePersist
    private void assignObjectKey() {
        objectKey = "rooms/" + roomId + "/" + getId();
    }

    public void publish(byte[] checksum) {
        if (state != State.PENDING || (checksum != null && checksum.length != 32)) {
            throw new IllegalStateException("Invalid upload completion");
        }
        this.checksum = checksum == null ? null : checksum.clone();
        state = State.READY;
    }

    public void fail() {
        if (state != State.PENDING) {
            throw new IllegalStateException("Upload is no longer pending");
        }
        state = State.FAILED;
    }

    public UUID getRoomId() {
        return roomId;
    }

    public Membership getUploader() {
        return uploader;
    }

    public UUID getRequestId() {
        return requestId;
    }

    public String getFilename() {
        return filename;
    }

    public String getObjectKey() {
        return objectKey;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public String getContentType() {
        return contentType;
    }

    public byte[] getChecksum() {
        return checksum == null ? null : checksum.clone();
    }

    public State getState() {
        return state;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
