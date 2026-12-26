package com.dropzone.session.dto;

import java.time.Instant;

public record SessionView(String csrfToken, Instant sessionExpiresAt, Instant serverTime) {
    @Override
    public String toString() {
        return "SessionView[redacted]";
    }
}
