# DropZone MySQL persistence

Phase 3 introduced the storage portion of the [architecture](architecture.md). The [V1 Flyway migration](../backend/src/main/resources/db/migration/V1__dropzone_persistence.sql) defines the initial schema. [V2](../backend/src/main/resources/db/migration/V2__creator_membership.sql) adds creator ownership for Phase 4. Spring Boot runs Flyway before Hibernate validates it with `ddl-auto: validate`. Flyway clean is disabled. Use a new versioned migration for subsequent changes. Never edit a migration already applied to a shared database.

## Storage conventions

- MySQL 8.4, InnoDB and enforced CHECK constraints. Text columns use utf8mb4 with case-sensitive binary collation, except ASCII codes and storage keys.
- Each table has an application-generated UUID primary key `id` stored as BINARY(16). Hibernate assigns it before insert. For SQL inspection use `BIN_TO_UUID(id)` without byte swapping.
- DATETIME(6) stores UTC values with microsecond precision. Hibernate binds Java Instant with UTC, Hikari initializes each session at +00:00 and the transaction helpers truncate the JVM UTC clock to microseconds. Keep host and database clocks synchronized.
- Room limits, counters, file and reservation sizes and sequence numbers are signed BIGINT mapped to Java long. All MB are decimal. The project ceilings are 10,000,000 bytes per file and 100,000,000 per room.
- The tables contain metadata and chat text. File bytes remain external. Never store raw session cookies, AWS credentials or private text in the outbox.

```mermaid
erDiagram
    SESSIONS ||--o{ MEMBERSHIPS : identifies
    ROOMS ||--o{ MEMBERSHIPS : admits
    ROOMS ||--o{ MESSAGES : orders
    MEMBERSHIPS ||--o{ MESSAGES : sends
    ROOMS ||--o{ FILES : contains
    MEMBERSHIPS ||--o{ FILES : uploads
    FILES ||--o| STORAGE_RESERVATIONS : reserves
    ROOMS ||--o| EVENT_OUTBOX : expires
```

## Tables and access paths

All fields below are required unless marked `?`. UQ means unique key and IX means nonunique index. Foreign keys use restrictive deletion.

| Table and entity | Columns besides id | Keys and indexes |
| --- | --- | --- |
| rooms / Room | code, created_at, expires_at, state, used_bytes, reserved_bytes, storage_limit, participant_capacity, last_seq, cleanup_owner?, lease_until?, cleanup_attempts | UQ(code), IX(state,expires_at,id), IX(state,lease_until) |
| sessions / AnonymousSession | token_hash BINARY(32), created_at, expires_at | UQ(token_hash), IX(expires_at) |
| memberships / Membership | room_id, session_id, display_name, joined_at, left_at?, state, creator, generated creator_room_id?, generated active_session_id? | UQ(creator_room_id), UQ(room_id,id), UQ(room_id,active_session_id), UQ(room_id,display_name), IX(session_id,state), IX(room_id,state) |
| messages / Message | room_id, membership_id, client_message_id, seq, body, created_at | UQ(room_id,seq), UQ(membership_id,client_message_id), IX(room_id,membership_id) |
| files / SharedFile | room_id, membership_id, request_id, filename, object_key, size_bytes, content_type, checksum? BINARY(32), state, created_at | UQ(membership_id,request_id), UQ(object_key), UQ(room_id,id,size_bytes), IX(room_id,state,created_at,id), IX(room_id,membership_id) |
| storage_reservations / StorageReservation | room_id, file_id, reserved_bytes, state, created_at, deadline | UQ(file_id), IX(room_id,file_id,reserved_bytes), IX(state,deadline) |
| event_outbox / OutboxEvent | room_id, event_type, occurred_at, available_at, attempts, state, lease_owner?, lease_until?, published_at? | UQ(room_id,event_type), IX(state,available_at,id), IX(state,lease_until,id) |

Memberships reference rooms and sessions. Messages and files reference rooms and use a composite (room_id,membership_id) foreign key to memberships(room_id,id). The reservation references files(room_id,id,size_bytes) through (room_id,file_id,reserved_bytes), forcing both room and byte count to match. Outbox rows reference rooms. No cascade deletes or eager child collections. Scalar room IDs avoid loading a room graph. Session, sender, uploader and reservation-to-file associations load lazily.

## Identity, expiration and reuse

- Codes contain exactly five uppercase ASCII letters. UQ(code) applies to **all retained rooms**. An expired code is immediately unusable but remains reserved while cleanup is pending. This is intentionally stricter than uniqueness among ACTIVE rows. No time-dependent generated column or manual check-then-insert is needed.
- Admission resolves an unexpired ACTIVE code, locks the resulting UUID and rechecks identity and time. A room is accessible only during `created_at <= now < expires_at`. CHECK enforces a whole-minute lifetime of 1–1,440 minutes. ACTIVE becomes EXPIRED, then CLEANING. Cleanup owner and deadline must be paired.
- The admission service generates random codes and names and handles a room code or display name collision by retrying in a fresh transaction, with up to eight attempts. Only completed purge frees a code. A reused code leads to a new UUID. Memberships, object prefixes, events and delayed work always use immutable identifiers. An old five-letter invitation can still identify an unrelated future room after reuse. It never restores the original membership or data.
- Sessions store a 32-byte digest supplied by the authentication layer. An ACTIVE membership has null left_at and a generated active_session_id equal to its session ID. LEFT requires left_at at or after joined_at and generates NULL. MySQL permits multiple NULLs in that unique index, preserving historical attribution. Rejoining creates a new membership and requires a distinct retained name.

## Creator and early close

V2 stores a creator bit on the membership. A generated key contains the room UUID only on the original creator row. A unique index prevents a second owner even after leave. Rows that predate the migration have no recorded owner. Never infer one from timestamps. The active creator can atomically set state to EXPIRED and insert the same minimal outbox event as scheduled expiry. The original scheduled expires_at is preserved for the lifetime constraint. The event timestamp records early closure. Access requires both ACTIVE state and a future deadline.

## Transaction boundaries

The transaction entry points run at READ COMMITTED. Call them from a fresh unit of work. A participating outer transaction must use the same isolation and lock order. Repository locking methods require an existing transaction. When modifying an existing room, lock its primary key with SELECT FOR UPDATE, then the relevant session and, when needed, the reservation. Membership mutations serialize under the same room lock. Recheck UTC time after waiting for locks. Roll back on failure and retry transient lock failures in a fresh transaction using the same logical request ID. Backoff orchestration belongs to the future caller.

- **RoomTransactions** inserts the room and creator in one transaction or admits by code. It checks session validity, marks expired-session seats LEFT, returns an existing active membership before enforcing capacity, and refreshes the valid session to cover at least 24 hours from admission. Explicit leave closes the matching membership. Capacity defaults to 10 and is constrained to 1–10. The active count is a cross-row invariant protected by the room lock.
- **RoomAccess** resolves a trusted internal MemberScope (room, session, membership UUIDs) under lock. The old membership ID fails after rejoin. The HTTP filter authenticates the cookie, then lockCurrent resolves the active membership under the room and session locks. Do not deserialize a scope from client input.
- **MessageTransactions** uses the unique sender and client ID pair. Identical retries return the original UUID, changed text fails. A new insert advances last_seq under the lock. Rollback restores the counter. Validate nonblank text, well-formed Unicode and at most 2,000 code points. History orders by seq ascending within (after, through], with a maximum page size of 100.
- **UploadTransactions** handles the transitions below. A reservation and its counters must change in the same transaction. Keep both filesystem and S3 I/O outside the transaction.
- **Reads** through the message and upload transaction methods lock and check access before querying and recheck time before returning. File pages sort by (created_at,id) descending with an exclusive cursor and a maximum of 100 rows. MessageRow and FileRow are projections, not managed graphs. The internal repositories are trusted storage primitives, not authorized endpoints. Never return entities from controllers.
- **Expiration** uses RoomTransactions.recordExpiry to mark a due room EXPIRED and persist one event atomically. Repeating the operation does nothing. The expiry deadline blocks access even before this transaction runs. The cleanup claim must be made under a room lock and uses a caller-supplied owner and deadline.

## Upload lifecycle and quota

The initial proposal created a file only on completion. Phase 3 instead stores a file from reservation onward to track upload state explicitly. Its immutable object key is `rooms/{roomId}/{fileId}`. Filename, content type, byte count, request ID and optional 32-byte SHA-256 checksum belong to the file. Original names never form storage keys. A file list contains only READY rows and excludes object keys and checksums.

| Operation | File | Reservation | Byte accounting |
| --- | --- | --- | --- |
| reserve | PENDING | HELD | Increase reserved by the declared size |
| complete | READY | CONSUMED | Move the verified size from reserved to used exactly once |
| beginRelease | FAILED | RELEASING | Continue charging the reservation |
| releaseAfterDeletion | FAILED | RELEASED | Subtract reserved once after confirmed absence |

A file contains 1–10,000,000 bytes. A reservation expires at the earlier of five minutes and room expiry. Completion requires the original active uploader, a live room, an unexpired hold and matching observed size. A completed retry must match size and checksum. Replaying a request ID with matching name, size and type returns the existing upload ID without allocating again. The future transfer adapter must inspect the stored status before writing bytes to either backend. A failed upload needs a fresh key. Only a true beginRelease result permits compensating deletion. A committed upload is fenced from compensation.

MySQL checks nonnegative counters and `used_bytes + reserved_bytes <= storage_limit <= 100000000`. At commit, the sum of HELD and RELEASING sizes equals reserved_bytes, and the sum of CONSUMED sizes equals used_bytes. These sums, participant counts and paired file-state transitions depend on using the transactional writers. Arbitrary SQL writes or raw repository saves can bypass cross-row invariants.

## Outbox and deletion

The event ID, type, room ID and creation time (occurred_at) form the complete [expiry payload](messaging-design.md). ExpiryPayload derives those four fields from the row. No arbitrary JSON, filenames, session identifiers or chat text are accepted. Only `room.expired.v1` is currently supported, once per room.

Phase 8 retains these rows and existing atomic writes. The [cleanup design](messaging-design.md#outbox-and-delivery-guarantees) permits omitting a dedicated relay only after periodic recovery directly from room state has been implemented and verified. Preserve applied migrations and current ownership checks in either design.

For the relay path, use lockDue inside a short transaction with a bounded batch. It selects eligible PENDING and stale CLAIMED rows using FOR UPDATE SKIP LOCKED. Claim each with a fresh owner UUID, increment attempts and commit before publishing. Re-lock by event ID for confirmation or retry. A matching unexpired owner can mark PUBLISHED or return the event to PENDING with a future available_at. The queue relay, scheduler, retry policy and deletion worker are future work.

On cleanup, verify object absence and lease ownership before a child-first purge in one transaction. Delete storage_reservations, files, messages, memberships, event_outbox, then rooms. Expired sessions can be removed when unreferenced. Always use room UUIDs for purge and orphan checks. Never delete by invitation code.

## Verification on Windows

Use the [JDK 21 and Docker setup](../README.md). From the backend directory run the targeted tests or the complete suite.

```powershell
.\mvnw.cmd -B -ntp -Pintegration "-Dit.test=PersistenceIT" verify
.\mvnw.cmd -B -ntp -Pintegration clean verify
```

[PersistenceIT](../backend/src/test/java/com/dropzone/PersistenceIT.java) uses a fresh MySQL 8.4 Testcontainer and only the production migration location. It validates Flyway, reruns migration, checks UTC and isolation, probes SQL constraints and tests concurrent writers using a barrier inside separate transactions. InfrastructureIT also exercises the test-only probe and RabbitMQ health. Neither suite needs the developer's Compose database.
