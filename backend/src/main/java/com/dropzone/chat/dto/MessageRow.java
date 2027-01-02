package com.dropzone.chat.dto;

import java.time.Instant;
import java.util.UUID;

public record MessageRow(UUID messageId, UUID clientMessageId, UUID roomId, long seq,
                         UUID membershipId, String displayName, Instant joinedAt, boolean owner,
                         String text, Instant createdAt) {
    @Override
    public String toString() {
        return "MessageRow[messageId=" + messageId + "]";
    }
}
