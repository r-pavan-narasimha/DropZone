# Target architecture

[Requirements and assumptions](requirements.md) define the policies. The target is a single Spring Boot modular monolith. Phases 1–5 provide REST, the room UI and persistence. Phase 6 adds chat and presence. The diagrams also include planned Phase 7–10 capabilities. See the [roadmap](development-plan.md) for delivery boundaries. A single instance keeps presence, rate limits and the simple STOMP broker in memory. Restart loses those transient states. MySQL retains committed history and work. Adding replicas would require revisiting those assumptions.

## Runtime boundaries

During development the browser uses Vite on loopback. Vite proxies REST to Spring Boot and forwards WebSocket upgrades under `/ws`. Phase 7 will store bytes in a private directory outside the web root. The following diagram shows the release target.

```mermaid
flowchart LR
    UI[Browser running React] -->|HTTPS page, assets and REST| App
    UI <-->|Same origin WSS| App
    subgraph EC2[One EC2 instance with Docker Compose]
        App[Spring Boot including compiled React]
        App -->|JPA and Flyway| DB[(MySQL)]
        App -->|AMQP expiry notification| MQ[RabbitMQ]
        MQ -->|Cleanup delivery| App
    end
    App -->|AWS SDK v2 and IAM role| S3[(Private S3)]
```

## Responsibilities and boundaries

- React and TypeScript use React Router, Tailwind CSS, Axios and STOMP.js. The browser renders countdowns from server time, generates QR locally and merges live data with authoritative snapshots. It has no database, AMQP or S3 credentials.
- Spring Boot owns authentication, validation, room policy, transactions, delivery and recovery. Spring's in-process STOMP broker serves transient browser notifications. RabbitMQ carries asynchronous cleanup only.
- MySQL owns sessions, room deadlines, membership, ordered history, quota accounting and durable work. S3 holds private file bytes. Neither a successful PUT nor a live socket grants access.
- Spring Boot terminates TLS and serves static assets. Only browser navigation falls back to React. API and WebSocket requests remain under their own security rules. See [deployment](deployment-design.md).

```mermaid
flowchart TD
    HTTP[REST controllers] --> Rooms[Rooms and memberships]
    HTTP --> Chat[Chat history]
    HTTP --> Files[File transfers]
    WS[STOMP adapter] --> Chat
    WS --> Presence[Presence registry]
    Rooms --> Identity[Anonymous sessions]
    Files --> Policy[Room access policy]
    Chat --> Policy
    Presence --> Policy
    Policy --> Rooms
    Jobs[Spring Task Scheduling] --> Recovery[Due and unfinished room scan]
    Recovery --> Rooms
    Recovery --> Publisher[Spring AMQP producer]
    Publisher --> Broker[RabbitMQ topic exchange and cleanup queue]
    Broker --> Cleanup[Cleanup listener]
    Cleanup --> Files
    Cleanup --> Rooms
```

Organize by feature: `session`, `room`, `chat`, `membership` (including presence), `file`, `cleanup` and `messaging`. Keep controllers and transport DTOs separate from services, entities and repositories. Use constructor injection and narrow service interfaces. Keep framework configuration separate. Each feature owns its writes. Use a single access policy for HTTP, STOMP and streaming. A shared transaction can call several feature services. Never serialize JPA entities to clients. The diagram shows calls, not separate deployments.

## Room lifecycle

```mermaid
stateDiagram-v2
    [*] --> ACTIVE: Create room and first membership
    ACTIVE --> EXPIRED: UTC deadline or owner closure
    EXPIRED --> CLEANING: Worker claims lease
    CLEANING --> CLEANING: Retry or reclaim stale lease
    CLEANING --> [*]: Objects verified absent and rows purged
```

The original active creator membership can close early. Its transaction records EXPIRED and the outbox event immediately. EXPIRED is effective at the deadline even if the stored state still reads ACTIVE. Every protected path checks both state and time. Schedule local revocation of sockets and streams, discard queued content and recheck before emission. Phase 8 will call the existing transaction that records EXPIRED and an outbox event atomically. Keep the existing writes. The scheduler must also recover expired rooms and abandoned cleanup leases after restart, even if a publication was lost. Only demonstrated recovery makes a dedicated outbox relay optional. Empty rooms keep the original deadline. [Cleanup design](messaging-design.md) covers outages and stale workers.

## Upload lifecycle

```mermaid
sequenceDiagram
    participant C as Member
    participant A as Spring Boot
    participant D as MySQL
    participant S as Private filesystem or S3
    C->>A: POST raw bytes with length and request ID
    A->>D: Check membership and insert PENDING file with HELD reservation
    A->>S: Stream bounded write to generated key
    alt Verified size and access still valid
        A->>D: Mark file READY and consume reservation
        A-->>C: File metadata
    else Interrupted, mismatched or revoked
        A->>D: Mark for compensation if present
        A->>S: Remove partial or late object
        A->>D: Release reservation after reconciliation
    end
```

Use one bounded write per upload, count received bytes and verify stored length before publication. Reject content encoding and truncated or oversized bodies. Never hold a database lock during network I/O. Use request deadlines, per-transfer cancellation and a sweeper because the process could die between any two steps. Only READY files appear in lists. After commit emit a file-list invalidation. Download via Spring, with fresh checks before opening and during streaming. Both storage adapters use generated room and file UUIDs. Keep bytes out of static resources, reject path and symlink escapes, and never redirect a client to storage. See [transaction rules](database-design.md).

## Countdown and reconnect

Compute remaining time from expiresAt minus serverTime in the Room response, subtract elapsed monotonic time and clamp to zero. Resync on reconnect and tab visibility changes. At zero clear room data and stop network activity for that room. Server authorization always takes precedence.

## Message delivery

```mermaid
sequenceDiagram
    participant C as Sender
    participant A as STOMP handler
    participant D as MySQL
    participant P as Subscribed members
    C->>A: SEND with clientMessageId
    A->>D: Lock room and validate membership and deadline
    A->>D: Deduplicate or insert next sequence and commit
    A-->>C: Private acceptance after commit
    A-->>P: Guarded live event for new message
    P->>A: REST history after contiguous sequence
    A->>D: Check access and read ordered page
    A-->>P: Page and high-water mark
```

The commit is the durability boundary. A crash can suppress either notification. Reusing the request ID resolves uncertain sends. Periodic reconciliation repairs even a missed final event. See [REST](api-contract.md) and [STOMP](websocket-contract.md).
