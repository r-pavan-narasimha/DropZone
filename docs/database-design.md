# MySQL data and transaction design

Proposed schema for [DropZone](architecture.md). Use InnoDB, Flyway versioned migrations, Hibernate schema validation, UTC connections, microsecond DATETIME(6) timestamps and utf8mb4 text. Use a MySQL release with enforced CHECK constraints. Persist opaque UUIDs as BINARY(16). All identifiers named `id` below are primary keys. All fields are required unless marked ?. UQ denotes a unique key and IX a secondary index.

```mermaid
erDiagram
    SESSIONS ||--o{ MEMBERSHIPS : identifies
    ROOMS ||--o{ MEMBERSHIPS : admits
    ROOMS ||--o{ MESSAGES : orders
    MEMBERSHIPS ||--o{ MESSAGES : writes
    ROOMS ||--o{ STORAGE_RESERVATIONS : budgets
    MEMBERSHIPS ||--o{ STORAGE_RESERVATIONS : requests
    STORAGE_RESERVATIONS ||--o| FILES : produces
    ROOMS ||--o{ FILES : contains
    ROOMS ||--o{ EVENT_OUTBOX : schedules
```

## Tables and keys

| Table | Fields besides UUID id | Keys and access paths |
| --- | --- | --- |
| sessions | token_hash BINARY(32), created_at, expires_at | UQ(token_hash), IX(expires_at). Store only a digest of the opaque cookie. |
| rooms | code CHAR(5) ASCII binary collation, state, created_at, expires_at, used_bytes, reserved_bytes, last_seq, cleanup_owner? UUID, lease_until?, cleanup_attempts | UQ(code), IX(state,expires_at,id), IX(state,lease_until) |
| memberships | room_id FK rooms, session_id FK sessions, display_name VARCHAR(64), joined_at, left_at?, active_session_id? generated | UQ(room_id,id), UQ(room_id,active_session_id), UQ(room_id,display_name), IX(session_id,left_at), IX(room_id,left_at) |
| messages | room_id FK rooms, membership_id, client_message_id UUID, seq, body VARCHAR(2000), created_at | FK(room_id,membership_id) to memberships(room_id,id), UQ(room_id,seq), UQ(membership_id,client_message_id), IX(room_id,membership_id) |
| storage_reservations | room_id FK rooms, membership_id, request_id UUID, object_key VARCHAR(160), filename VARCHAR(255), size_bytes, state, created_at, deadline | FK(room_id,membership_id) to memberships(room_id,id), UQ(room_id,id), UQ(membership_id,request_id), UQ(object_key), IX(state,deadline), IX(room_id,membership_id) |
| files | room_id FK rooms, reservation_id, created_at | FK(room_id,reservation_id) to storage_reservations(room_id,id), UQ(reservation_id), IX(room_id,created_at,id), IX(room_id,reservation_id) |
| event_outbox | room_id FK rooms, event_type VARCHAR(64), occurred_at, available_at, attempts, lease_owner? UUID, lease_until?, published_at? | UQ(room_id,event_type), IX(published_at,available_at,lease_until,id) |

Use restrictive foreign keys and explicit child-first purge. A file row means READY. Join its CONSUMED reservation for owner, key, display filename and length. No pending file rows. The outbox id is the event ID. Derive the [payload](messaging-design.md) from columns. No content blob is needed. Keep expired session rows unusable until no membership references remain, then purge them. Presence is transient.

## Constraints and invariants

- Room state in ACTIVE, EXPIRED, CLEANING. Require five uppercase ASCII letters, a whole-minute lifetime from 1 through 1,440 minutes (24 hours maximum), and paired lease fields. Generate codes randomly and retry collisions in a fresh transaction.
- Use signed BIGINT counters defaulting to zero. CHECK nonnegative room counters and `used_bytes + reserved_bytes <= 100000000`. Reservation size is 1 through 10000000. State is HELD, RELEASING, RELEASED or CONSUMED. Require deadline after creation. Attempts are nonnegative integers.
- Generate active_session_id as session_id when left_at is null, otherwise NULL. Multiple historical rows are allowed. Require left_at absent or at least joined_at. Never reuse membership IDs. Generate another name on collision.
- Positive message seq and `CHAR_LENGTH(body) BETWEEN 1 AND 2000`. Validate whitespace, Unicode and filename safety in the application. Do not use UTF-16 code unit length for the message limit.
- Cross-row invariants require transactions. At most ten live memberships, one committed file per consumed reservation, sum of CONSUMED sizes equals used_bytes and sum of HELD plus RELEASING sizes equals reserved_bytes. Audit anomalies and suspend affected uploads pending reconciliation.

## Transaction boundaries

Use READ COMMITTED and primary-key locking reads. Serialize mutations per room with `SELECT ... FOR UPDATE`. Lock room first, then applicable session, membership, reservation and outbox rows in consistent order. Re-read UTC time after waiting for locks and immediately before protected writes. A stale pre-lock check cannot authorize a write. Retry deadlocks with bounded jitter and the original operation identity. Never wait on RabbitMQ or S3 inside these transactions.

1. **Create/join.** Insert room and creator atomically. Refresh the valid session expiry in the same transaction as a successful creation or join. For joins resolve the code, lock the room, recheck code and validity, close expired-session seats and return an existing active membership before counting seats. Reject at ten, otherwise insert. Leave stamps left_at under the same lock and invalidates live access. Session expiry is checked even before seat reclamation.
2. **Chat.** Validate access, look up the membership and client ID pair. Identical retries return the existing row. Reject changed text. Increment last_seq and insert the message in one transaction. Rollback consumes no sequence. After commit notify live listeners. History reads use a consistent authorized snapshot bounded by last_seq.
3. **Reserve.** Under lock validate size, request identity and available capacity. Increase reserved_bytes and insert HELD with a unique immutable key under `rooms/{roomId}/{reservationId}`. Proposed deadline is the earlier of room expiry and five minutes. Bound the PUT by that deadline.
4. **Finalize.** Re-lock, require HELD, unexpired reservation, valid session and membership, live room and verified byte count. Insert the file and atomically move size from reserved to used, marking CONSUMED. Repeated completion returns the same file. On uncertain commit, reload state before deleting anything.
5. **Compensate.** Claim failed or stale HELD as RELEASING under lock. This fences finalization. Cancel writers, delete the key outside the transaction, verify absence, then transition once to RELEASED and subtract reserved bytes. Sweep stranded RELEASING rows. Never compensate CONSUMED. A delayed PUT requires the independent orphan scan.
6. **Expire.** Lock each due room and persist EXPIRED plus one outbox row atomically. Claim cleanup by lease. Recheck ownership before final purge. See [worker recovery](messaging-design.md).

## Verification plan

Use Testcontainers with real MySQL migrations and independent connections synchronized at the contention point. Test the tenth seat, last bytes, duplicate sends, late finalization, lease takeover and rollback between counter and row changes. Check stored sums, unique keys, sequence continuity and forbidden cross-room references after every race.
