package com.dropzone.chat.entity;

import com.dropzone.common.entity.IdentifiedEntity;
import com.dropzone.membership.entity.Membership;
import java.nio.charset.StandardCharsets;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "messages")
public class Message extends IdentifiedEntity {
    private UUID roomId;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "membership_id")
    private Membership sender;
    private UUID clientMessageId;
    private long seq;
    @Column(length=2000)
    private String body;
    private Instant createdAt;

    protected Message() {
    }

    public Message(Membership sender, UUID clientMessageId, long seq, String body, Instant createdAt) {
        if (body.isBlank() || body.codePointCount(0, body.length()) > 2_000
                || !StandardCharsets.UTF_8.newEncoder().canEncode(body)) {
            throw new IllegalArgumentException("Invalid message text");
        }
        this.roomId = sender.getRoomId();
        this.sender = sender;
        this.clientMessageId = clientMessageId;
        this.seq = seq;
        this.body = body;
        this.createdAt = createdAt;
    }

    public UUID getRoomId() {
        return roomId;
    }

    public Membership getSender() {
        return sender;
    }

    public UUID getClientMessageId() {
        return clientMessageId;
    }

    public long getSeq() {
        return seq;
    }

    public String getBody() {
        return body;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
