package com.dropzone.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(String code, String message, UUID requestId, List<Field> fields) {
    public record Field(String field, String reason) {}

    public enum Problem {
        INVALID(400, "VALIDATION_FAILED", "Check the submitted fields."),
        SESSION(401, "SESSION_REQUIRED", "Start or resume an anonymous session."),
        FORBIDDEN(403, "REQUEST_FORBIDDEN", "Request denied."),
        MISSING(404, "NOT_FOUND", "Resource unavailable."),
        METHOD(405, "METHOD_NOT_ALLOWED", "Method unavailable."),
        FULL(409, "ROOM_FULL", "The room is full."),
        EXPIRED(410, "ROOM_EXPIRED", "The room has expired or closed."),
        MEDIA(415, "UNSUPPORTED_MEDIA_TYPE", "Use application/json."),
        LIMITED(429, "RATE_LIMITED", "Too many requests. Try again later."),
        INTERNAL(500, "INTERNAL_ERROR", "Request failed."),
        UNAVAILABLE(503, "TEMPORARILY_UNAVAILABLE", "Service temporarily unavailable.");

        private final int status;
        private final String code;
        private final String message;

        Problem(int status, String code, String message) {
            this.status = status;
            this.code = code;
            this.message = message;
        }

        public int status() {
            return status;
        }

        public ApiError body() {
            return new ApiError(code, message, UUID.randomUUID(), null);
        }

        public ResponseEntity<ApiError> response() {
            return ResponseEntity.status(status).body(body());
        }
    }
}
