# RabbitMQ and automatic cleanup • Phase 8 design

Spring Task Scheduling, the Spring AMQP producer and the cleanup listener run inside the single DropZone application. RabbitMQ carries expiry notifications only. Browser chat, file notifications and presence use Spring's in-process [simple STOMP broker](websocket-contract.md). MySQL controls access and identifies unfinished work even if the broker loses a message.

**Current boundary.** RoomService.close and RoomTransactions.recordExpiry already save a minimal outbox event in the transaction that changes room state. The schema, lease methods and repositories exist. Neither periodic scanning, publication, consumption nor automatic deletion is active in Phase 5. A future worker will delete expired records, including retained development rooms. Review the target database and file root before enabling it. Use disposable fixtures for tests.

## Proposed topology

| Component | Setting |
| --- | --- |
| One application exchange | `dz.cleanup`, durable topic |
| One primary queue | `dz.cleanup.work`, durable, exact binding `room.expired.v1` |
| Publication | Persistent JSON, mandatory routing, correlated publisher confirms |
| Consumption | Manual acknowledgements, initially one consumer with prefetch one |
| Retry | Three attempts per delivery including the first, with proposed delays of one and four seconds. Defer persistent failures to the database recovery scan. |

Use one binding with no wildcard. Do not provision retry exchanges, delay queues, a dead-letter queue or a separate worker service. Limit broker access to the application and authorized administrators. Retry counts, delays and scan intervals are tuning proposals.

## Event v1

```json
{
  "eventId": "ba4065ec-6bd7-46d6-9897-3232d1f22a78",
  "type": "room.expired.v1",
  "roomId": "de7d780b-3079-44a7-a732-e561928d4133",
  "occurredAt": "2026-01-01T13:00:03.000Z"
}
```

Use exactly the four fields of ExpiryPayload. Both IDs are UUIDs. occurredAt is the UTC time expiry was recorded, which may precede the original deadline for an owner closure. Set the AMQP message ID to eventId and reuse it on retries of that event. Never include invitation codes, session material, chat, filenames, keys or credentials. Reject malformed or unsupported messages without requeue. Record a fixed reason and a generated incident ID only. A notification alone never authorizes deletion.

## Outbox and delivery guarantees

1. At startup and every proposed 30 seconds, scan bounded, indexed batches of due ACTIVE rooms. Lock and recheck UTC time. Use the existing expiry transaction. Never wait for RabbitMQ while holding a row lock. Access checks and socket or stream cancellation operate independently of this scan.
2. Include owner-closed rooms, previously EXPIRED rooms and CLEANING rooms whose lease expired. Use the existing outbox by default. Claim due rows in a short transaction as described in [database design](database-design.md). Publish after commit. Mark PUBLISHED only for a matching live claim after a positive confirm without a mandatory return. A return, timeout or lost confirm can mean no delivery or duplicate delivery. Retry with bounded backoff. An absent row after successful purge needs no further update.
3. Independently reconcile room state against progress. Allow a proposed two-minute delivery window after a confirmed send. Re-arm stalled work using a guarded update in a future transaction, respecting active claims and leases. Use a bounded scan with a fair cursor and a durable next eligible time so failed rooms cannot starve new work. Do not republish the entire backlog on every tick. Report oldest pending age, exhausted retries and stale leases without payloads.
4. **Optional relay decision.** A simpler post-commit publisher may replace the relay only once periodic recovery has demonstrated eventual cleanup after a crash between commit and send, missing or already published events, lost deliveries, broker downtime and restart. Its recovery source must be retained rooms and leases, independent of the presence or status of an outbox row. Preserve stable event identity for retries and durable cooldowns. Until these checks pass, retain the existing transaction model and plan for the relay. No schema removal or change to current writes is authorized.

## Worker and partial failures

- Validate event type, room UUID and consistency with retained event metadata where available. Lock the room. An absent room is complete. Reject mismatched events, never purge ACTIVE rooms, and skip duplicates under a valid lease. Acknowledge completed or redundant work after the database check. Recovery revisits any abandoned lease.
- Claim EXPIRED or stale CLEANING with a unique cleanup owner under lock. Commit CLEANING, increment attempts and set a proposed two-minute UTC lease. Renew during long operations and stop on loss of ownership. Recheck the lease before each destructive stage. Lease renewal and retry scheduling need Phase 8 implementation.
- Cancel transfers and wait for bounded writers to settle. Outside the transaction delete known files and enumerate the exact immutable room UUID directory or S3 prefix, including staging leftovers. Verify absence and inspect per-object failures. Missing bytes count as success. Never use an invitation code, user filename or unverified event path for deletion.
- Re-lock, verify current owner and unexpired lease, then purge in one transaction in [foreign key order](database-design.md#outbox-and-deletion). Reap only unreferenced expired sessions. ACK after commit. A crash after file deletion repeats safe deletes. A crash after commit finds no room.
- For transient failures use the bounded attempt budget above, rechecking ownership before retries. On exhaustion persist a delayed next attempt or leave a recoverable expired lease, alert and end the delivery without immediate requeue. Defer repeated failures with increasing cooldown capped at an hour. When the database is unreachable, avoid confirming success, pause with backoff and allow redelivery on reconnect. The scan must still recover any lost delivery. Never abandon an expired room because the fast retry budget ran out.
- Sweep stale reservations and reconcile aged orphan directories or S3 prefixes against the primary database, including late writes to purged rooms. Wait beyond the maximum writer lifetime. Fail closed if ownership or absence cannot be verified.

## Acceptance evidence

Inject broker outages, returns, duplicate events, malformed input, interrupted writes, expired leases, partial deletion and process failure on both sides of SQL commit. Confirm no access after expiry, no deletion of live rooms, no hot retry loop, and eventual removal after recovery. Measure the proposed [cleanup targets](requirements.md) separately from immediate access denial.
