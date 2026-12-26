CREATE TABLE rooms (
    id BINARY(16) PRIMARY KEY,
    code VARCHAR(5) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    state VARCHAR(16) NOT NULL,
    used_bytes BIGINT NOT NULL DEFAULT 0,
    reserved_bytes BIGINT NOT NULL DEFAULT 0,
    storage_limit BIGINT NOT NULL DEFAULT 100000000,
    participant_capacity INT NOT NULL DEFAULT 10,
    last_seq BIGINT NOT NULL DEFAULT 0,
    cleanup_owner BINARY(16),
    lease_until DATETIME(6),
    cleanup_attempts INT NOT NULL DEFAULT 0,
    UNIQUE KEY uq_room_code (code),
    KEY ix_due_rooms (state, expires_at, id),
    KEY ix_cleanup_lease (state, lease_until),
    CONSTRAINT ck_code CHECK (CHAR_LENGTH(code) = 5 AND NOT REGEXP_LIKE(code, '[^A-Z]', 'c')),
    CONSTRAINT ck_lifetime CHECK (
        TIMESTAMPDIFF(MICROSECOND, created_at, expires_at) BETWEEN 60000000 AND 86400000000
        AND MOD(TIMESTAMPDIFF(MICROSECOND, created_at, expires_at), 60000000) = 0),
    CONSTRAINT ck_room_state CHECK (state IN ('ACTIVE','EXPIRED','CLEANING')),
    CONSTRAINT ck_bytes CHECK (storage_limit BETWEEN 1 AND 100000000 AND used_bytes >= 0
        AND reserved_bytes >= 0 AND used_bytes + reserved_bytes <= storage_limit),
    CONSTRAINT ck_capacity CHECK (participant_capacity BETWEEN 1 AND 10),
    CONSTRAINT ck_sequence CHECK (last_seq >= 0),
    CONSTRAINT ck_cleanup CHECK (cleanup_attempts >= 0 AND
        ((cleanup_owner IS NULL AND lease_until IS NULL) OR
         (state = 'CLEANING' AND cleanup_owner IS NOT NULL AND lease_until IS NOT NULL)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE sessions (
    id BINARY(16) PRIMARY KEY,
    token_hash BINARY(32) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    UNIQUE KEY uq_token_hash (token_hash),
    KEY ix_session_expiry (expires_at),
    CONSTRAINT ck_session_time CHECK (expires_at > created_at)
) ENGINE=InnoDB;

CREATE TABLE memberships (
    id BINARY(16) PRIMARY KEY,
    room_id BINARY(16) NOT NULL,
    session_id BINARY(16) NOT NULL,
    display_name VARCHAR(64) NOT NULL,
    joined_at DATETIME(6) NOT NULL,
    left_at DATETIME(6),
    state VARCHAR(16) NOT NULL,
    active_session_id BINARY(16) GENERATED ALWAYS AS
        (CASE WHEN state = 'ACTIVE' THEN session_id END) STORED,
    UNIQUE KEY uq_member_scope (room_id, id),
    UNIQUE KEY uq_active_session (room_id, active_session_id),
    UNIQUE KEY uq_room_name (room_id, display_name),
    KEY ix_session_rooms (session_id, state),
    KEY ix_room_seats (room_id, state),
    CONSTRAINT fk_member_room FOREIGN KEY (room_id) REFERENCES rooms(id),
    CONSTRAINT fk_member_session FOREIGN KEY (session_id) REFERENCES sessions(id),
    CONSTRAINT ck_name CHECK (CHAR_LENGTH(TRIM(display_name)) > 0),
    CONSTRAINT ck_member_state CHECK (
        (state = 'ACTIVE' AND left_at IS NULL) OR
        (state = 'LEFT' AND left_at IS NOT NULL AND left_at >= joined_at))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE messages (
    id BINARY(16) PRIMARY KEY,
    room_id BINARY(16) NOT NULL,
    membership_id BINARY(16) NOT NULL,
    client_message_id BINARY(16) NOT NULL,
    seq BIGINT NOT NULL,
    body VARCHAR(2000) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    UNIQUE KEY uq_history (room_id, seq),
    UNIQUE KEY uq_client_message (membership_id, client_message_id),
    KEY ix_sender (room_id, membership_id),
    CONSTRAINT fk_message_room FOREIGN KEY (room_id) REFERENCES rooms(id),
    CONSTRAINT fk_sender FOREIGN KEY (room_id, membership_id) REFERENCES memberships(room_id, id),
    CONSTRAINT ck_message_seq CHECK (seq > 0),
    CONSTRAINT ck_message_body CHECK (CHAR_LENGTH(body) BETWEEN 1 AND 2000 AND CHAR_LENGTH(TRIM(body)) > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE files (
    id BINARY(16) PRIMARY KEY,
    room_id BINARY(16) NOT NULL,
    membership_id BINARY(16) NOT NULL,
    request_id BINARY(16) NOT NULL,
    filename VARCHAR(255) NOT NULL,
    object_key VARCHAR(160) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    size_bytes BIGINT NOT NULL,
    content_type VARCHAR(255) NOT NULL,
    checksum BINARY(32),
    state VARCHAR(16) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    UNIQUE KEY uq_upload (membership_id, request_id),
    UNIQUE KEY uq_file_scope (room_id, id, size_bytes),
    UNIQUE KEY uq_object (object_key),
    KEY ix_file_page (room_id, state, created_at, id),
    KEY ix_uploader (room_id, membership_id),
    CONSTRAINT fk_file_room FOREIGN KEY (room_id) REFERENCES rooms(id),
    CONSTRAINT fk_uploader FOREIGN KEY (room_id, membership_id) REFERENCES memberships(room_id, id),
    CONSTRAINT ck_file_size CHECK (size_bytes BETWEEN 1 AND 10000000),
    CONSTRAINT ck_file_metadata CHECK (OCTET_LENGTH(filename) BETWEEN 1 AND 255
        AND CHAR_LENGTH(TRIM(content_type)) > 0 AND CHAR_LENGTH(object_key) > 0),
    CONSTRAINT ck_upload_state CHECK (state IN ('PENDING','READY','FAILED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE storage_reservations (
    id BINARY(16) PRIMARY KEY,
    room_id BINARY(16) NOT NULL,
    file_id BINARY(16) NOT NULL,
    reserved_bytes BIGINT NOT NULL,
    state VARCHAR(16) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    deadline DATETIME(6) NOT NULL,
    UNIQUE KEY uq_reserved_file (file_id),
    KEY ix_upload_size (room_id, file_id, reserved_bytes),
    KEY ix_stale_holds (state, deadline),
    CONSTRAINT fk_reserved_file FOREIGN KEY (room_id, file_id, reserved_bytes)
        REFERENCES files(room_id, id, size_bytes),
    CONSTRAINT ck_hold_state CHECK (state IN ('HELD','RELEASING','RELEASED','CONSUMED')),
    CONSTRAINT ck_hold_time CHECK (deadline > created_at AND deadline <= created_at + INTERVAL 5 MINUTE)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE event_outbox (
    id BINARY(16) PRIMARY KEY,
    room_id BINARY(16) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    available_at DATETIME(6) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    state VARCHAR(16) NOT NULL,
    lease_owner BINARY(16),
    lease_until DATETIME(6),
    published_at DATETIME(6),
    UNIQUE KEY uq_expiry_event (room_id, event_type),
    KEY ix_publish (state, available_at, id),
    KEY ix_reclaim (state, lease_until, id),
    CONSTRAINT fk_event_room FOREIGN KEY (room_id) REFERENCES rooms(id),
    CONSTRAINT ck_expiry_type CHECK (event_type = 'room.expired.v1'),
    CONSTRAINT ck_delivery CHECK (attempts >= 0 AND available_at >= occurred_at AND (
        (state = 'PENDING' AND lease_owner IS NULL AND lease_until IS NULL AND published_at IS NULL)
        OR (state = 'CLAIMED' AND lease_owner IS NOT NULL AND lease_until IS NOT NULL AND published_at IS NULL)
        OR (state = 'PUBLISHED' AND lease_owner IS NULL AND lease_until IS NULL AND published_at IS NOT NULL)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
