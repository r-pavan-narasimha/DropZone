package com.dropzone.room.dto;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class RoomApi {
    private RoomApi() {}

    public static final class Create {
        @Min(1)
        @Max(1440)
        @JsonSetter(nulls = Nulls.FAIL)
        private int lifetimeMinutes = 60;

        public int getLifetimeMinutes() {
            return lifetimeMinutes;
        }
    }

    public record Join(@NotNull @Pattern(regexp = "[A-Za-z]{5}") String code) {
        public Join {
            if (code != null) {
                code = code.strip();
            }
        }
    }

    public record Member(UUID membershipId, String displayName, Instant joinedAt, boolean owner) {}

    public record Participants(List<Member> items, Instant snapshotAt, List<UUID> onlineMembershipIds) {}

    public record RoomView(UUID roomId, String code, Member self, Instant createdAt, Instant expiresAt,
                           Instant serverTime, String lastSeq, long usedBytes, long reservedBytes) {}
}
