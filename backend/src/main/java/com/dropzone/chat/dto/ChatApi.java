package com.dropzone.chat.dto;

import com.dropzone.room.dto.RoomApi.Member;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ChatApi {
    private ChatApi() {}

    public record ChatMessage(UUID messageId, UUID clientMessageId, UUID roomId, String seq,
                              Member author, String text, Instant createdAt) {
        @Override
        public String toString() {
            return "ChatMessage[" + messageId + "]";
        }
    }

    public record History(List<ChatMessage> items, String highWaterSeq, boolean hasMore) {}
    public record Stored(ChatMessage message, boolean created) {}
    public record Accepted(UUID clientMessageId, UUID messageId, String seq) {}
    public record Rejected(UUID clientMessageId, String code, Integer retryAfterSeconds) {}
    public record Presence(UUID membershipId, String status, String displayName) {}
    public record Event(String type, UUID roomId, Instant occurredAt, Object data) {}
}
