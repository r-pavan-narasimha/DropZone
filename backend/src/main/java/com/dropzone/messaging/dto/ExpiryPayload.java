package com.dropzone.messaging.dto;

import java.time.Instant;
import java.util.UUID;

public record ExpiryPayload(UUID eventId, String type, UUID roomId, Instant occurredAt) {
}
