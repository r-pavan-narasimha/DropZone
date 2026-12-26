package com.dropzone.file.dto;

import java.time.Instant;
import java.util.UUID;

public record FileRow(UUID fileId, UUID roomId, UUID membershipId, String displayName,
                      String filename, long sizeBytes, String contentType, Instant createdAt) {
}
