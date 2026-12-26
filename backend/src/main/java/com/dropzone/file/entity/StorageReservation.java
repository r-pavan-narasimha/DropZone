package com.dropzone.file.entity;

import com.dropzone.common.entity.IdentifiedEntity;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "storage_reservations")
public class StorageReservation extends IdentifiedEntity {
    public enum State { HELD, RELEASING, RELEASED, CONSUMED }

    private UUID roomId;
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "file_id")
    private SharedFile file;
    private long reservedBytes;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private State state;
    private Instant createdAt;
    private Instant deadline;

    protected StorageReservation() {
    }

    public StorageReservation(SharedFile file, Instant roomExpiry) {
        this.roomId = file.getRoomId();
        this.file = file;
        this.reservedBytes = file.getSizeBytes();
        this.createdAt = file.getCreatedAt();
        Instant timeout = createdAt.plusSeconds(300);
        deadline = timeout.isBefore(roomExpiry) ? timeout : roomExpiry;
        state = State.HELD;
    }

    public void consume(Instant now, long observedSize, byte[] checksum) {
        if (state != State.HELD || !now.isBefore(deadline) || observedSize != reservedBytes) {
            throw new IllegalStateException("Upload cannot be completed");
        }
        file.publish(checksum);
        state = State.CONSUMED;
    }

    public void beginRelease() {
        if (state == State.HELD) {
            file.fail();
            state = State.RELEASING;
        }
    }

    public boolean finishRelease() {
        if (state != State.RELEASING) {
            return false;
        }
        state = State.RELEASED;
        return true;
    }

    public UUID getRoomId() {
        return roomId;
    }

    public SharedFile getFile() {
        return file;
    }

    public long getReservedBytes() {
        return reservedBytes;
    }

    public State getState() {
        return state;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getDeadline() {
        return deadline;
    }
}
