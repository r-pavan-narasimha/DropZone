# RabbitMQ and cleanup design

RabbitMQ decouples deletion from interactive traffic. The Spring AMQP relay, scheduler and listener live in the same Spring Boot application. MySQL remains authoritative for access, leases and unfinished work. Chat and presence never traverse these queues.

## Proposed topology

Declare durable direct exchanges and durable queues. Publish persistent JSON messages with mandatory routing and publisher confirms. Use manual consumer acknowledgements and initially limit each consumer to one unacknowledged job.

| Exchange | Routing key | Bound queue | Purpose |
| --- | --- | --- | --- |
| dz.cleanup | room.expired.v1 | dz.cleanup.work | Delete expired room |
| dz.retry | cleanup.30s | dz.cleanup.retry.30s | 30-second queue TTL |
| dz.retry | cleanup.5m | dz.cleanup.retry.5m | 300-second queue TTL |
| dz.dead | cleanup.failed | dz.cleanup.dlq | Operator review |

Both retry queues dead-letter expired messages to `dz.cleanup` with key `room.expired.v1`. No consumers on delay queues. Configure work queue dead-letter routing to `dz.dead` as a fallback. Restrict broker access to the application and operators. Delay queues are an optimization. Database reconciliation must recover even lost dead-letter transfers.

## Event v1

```json
{
  "eventId": "ba4065ec-6bd7-46d6-9897-3232d1f22a78",
  "type": "room.expired.v1",
  "roomId": "de7d780b-3079-44a7-a732-e561928d4133",
  "occurredAt": "2026-01-01T13:00:03.000Z"
}
```

Exactly these fields are allowed. IDs are UUIDs, occurredAt is the UTC time the scanner recorded expiry. Set AMQP message ID to eventId. Preserve it across retries. No names, codes, text, filenames, object keys, session material or credentials. Validate schema and version. Quarantine malformed input using only a generated incident ID and fixed failure code, never copy arbitrary payloads into logs or the DLQ.

## Outbox and delivery guarantees

1. At startup and every proposed 30 seconds, scan indexed due ACTIVE rooms in bounded batches. Lock and recheck each. Mark EXPIRED and insert one event_outbox row in the same transaction. Crash before commit leaves both changes undone.
2. Relay claims due unpublished rows with short database leases and locking reads that skip locked rows. Commit the claim, publish outside the transaction and correlate by event ID. Mark published only after positive confirmation with no mandatory return and matching lease. A fast consumer may already have purged the row.
3. Negative confirm, return or timeout leaves work eligible after lease expiry or delayed retry. Back off exponentially with jitter capped at five minutes. Alarm on growing age. A crash after broker acceptance can produce duplicates.
4. Listener validates the event against the retained outbox ID and room. An absent room is already complete. For early or mismatched requests, confirm a sanitized incident to the DLQ and ACK without deleting live data. A valid second delivery while another lease is active can be acknowledged because the scanner recovers abandoned leases.

## Worker and partial failures

- Acquire a unique cleanup_owner on EXPIRED or stale CLEANING under the room lock. Set CLEANING, increment cleanup_attempts and set a proposed two-minute lease. Renew before expiry and stop if ownership changes. Use database time.
- Cancel transfers. Wait for outstanding bounded writers to settle or time out. Delete known keys and list the entire immutable room prefix in pages. Check each batch for per-key failures. Missing objects are success. Repeat listing to verify absence. Never derive prefixes from invitation codes.
- Re-lock and verify lease ownership and expiry. In one transaction delete files, storage_reservations, messages, memberships, event_outbox and room in that order. Reap unreferenced expired sessions separately. ACK only after commit. A failure after S3 deletion repeats safe deletes. A failure after commit finds no room.
- On transient error retain CLEANING and the owner ID but set lease_until to the current UTC time under an ownership check, then publish a confirmed retry before ACK of the original. Use 30 seconds after attempt one and five minutes after attempts two through four. At five or more failed attempts publish to the DLQ, alert and ACK only after confirmed routing. If republishing fails, leave delivery unacknowledged and close the consumer channel with backoff to avoid a hot loop.
- A watchdog checks EXPIRED or stale CLEANING work with no progress for ten minutes. Re-arm the same outbox row by clearing published_at and scheduling another attempt, using available_at to bound repetition. After the retry budget, reconcile hourly with alerts until resolved. DLQ handling never silently abandons deletion. For manual replay, fix the cause, verify the retained expired room and re-arm its existing row. Remove resolved dead letters.
- Independently sweep stale upload reservations and periodically compare aged S3 prefixes with the primary database. Delete only confirmed orphans after a safety interval exceeding the upload deadline, including late PUTs to purged rooms. Fail closed on database errors. See [reservation semantics](database-design.md).

Test broker downtime, unroutable publications, duplicate deliveries, consumer crashes on both sides of SQL commit, lost delay messages and partial S3 deletion. Monitor oldest expired room, outbox age, retry volume, orphan count and DLQ depth.

Reference for independent publisher and consumer guarantees: [RabbitMQ acknowledgements and confirms](https://www.rabbitmq.com/docs/confirms).
