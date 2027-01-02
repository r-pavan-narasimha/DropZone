# Implementation roadmap

The [requirements](requirements.md) R1–R7 and [project instructions](../AGENTS.md) remain in force. This sequence supersedes the original planning numbers. Each phase needs its own request. Public deployment and any cloud cost require explicit approval.

## Baseline through Phase 5

| Phase | Implemented scope | Regression evidence to retain |
| --- | --- | --- |
| 1. Planning | Requirements and contracts for one modular monolith | Keep diagrams, limits and access rules consistent. |
| 2. Initialization | Java 21, Maven Wrapper, Spring Boot, React, Vite, local Compose, health and verification workflow | Verify direct and proxied health including broker loss. |
| 3. Persistence | MySQL, Flyway V1, JPA entities, repositories, transaction helpers and concurrency tests | Preserve schema history, UTC, constraints, lock ordering, message deduplication, quota and cleanup leases. |
| 4. Rooms and anonymous authentication | Anonymous cookie, CSRF, invitations, membership, V2 creator tracking, early closure and server expiry checks | R1–R3 include code collisions, independent sessions, rejoining and concurrent admission at seat ten. |
| 5. React frontend | Room flows, QR and link invitations, countdown, participant polling, themes, errors and disabled chat and file controls | Check direct links, refresh with a cookie, cross-room denial and explicit leave. |

The room UI polls approximately every eight seconds and on visibility changes. Participants can retain seats while disconnected. Current countdown and HTTP authorization work independently of future background cleanup. The UI never treats a fragment, room path or locally cached state as authority. See the [manual QA guide](phase-1-to-5-manual-testing.md) and [results sheet](phase-1-to-5-test-cases.md). Implementation scope alone does not certify a test result.

## Phases and gates

Phase 6 code and test cases have been added. [Runtime verification](phase-6-verification.md) is PENDING. File sharing, cleanup workers and release packaging remain deferred.

| Phase | Depends on | Deliverable | Acceptance gate |
| --- | --- | --- | --- |
| 6. WebSocket and real-time communication | 1–5 | [STOMP contract](websocket-contract.md), authenticated upgrade and CONNECT, Vite socket proxy, Spring simple broker, persisted chat, [history API](api-contract.md), multi-tab presence, reconnect and React chat | R4–R5. Test 2,000 and 2,001 Unicode code points, duplicate sends, sequence gaps, restart, blocked subscriptions, leave and expiry during queued delivery. No RabbitMQ dependency for chat delivery. |
| 7. File sharing | 6 and existing reservation transactions | Backend-mediated upload, list and download, private local filesystem and AWS SDK v2 S3 adapters, React controls, cancellation, compensation and orphan handling | R6. Check exact decimal byte limits, two racing uploads for the last 10 MB, replay, path containment, failed writes, cross-room denial, revocation during transfer and no public URLs. Use local fixtures and test doubles. Record live S3 checks as pending until approved. |
| 8. RabbitMQ and automatic room cleanup | 6–7 | [Scheduled expiry and recovery](messaging-design.md), one topic exchange and primary queue, bounded retries, idempotent consumer, object removal, SQL purge and expired session cleanup in the application | R7. Access ends on time even with workers stopped. Exercise owner closure, outages, lost notifications, duplicate events, abandoned leases, late writes and restart. Confirm eventual removal. Keep outbox support unless recovery has been proven. |
| 9. Essential testing, security verification and Docker packaging | 6–8 | Verify R1–R7, [security controls](security-design.md), packaged React in Spring Boot, safe routing and [three-container release](deployment-design.md) | Reproduce builds locally, regression-test separate dev servers and packaged deployment, verify deep links, API errors, TLS, WSS, private storage and logs, persistent volumes and recovery. Block release on authorization, expiry or data-integrity failures. |
| 10. Manual AWS deployment and final documentation | 9, budget review and explicit authorization | One EC2 host running Compose, IAM role, private S3, DNS and HTTPS, operations and academic demonstration guide | Verify public transport, role scope, S3 behavior, full user flows, failure recovery and cleanup. Record actual costs, limitations, rollback and approved teardown procedure. Without approval leave cloud checks pending. |

## Repository review and compatibility

| Area | Decision and reason |
| --- | --- |
| Build and test tooling | Retain Maven, Hibernate, Jakarta Validation, Actuator, JUnit, Mockito, Testcontainers, React Router, Axios, QR and frontend testing tools. These support working flows or regression checks. |
| Future-facing dependencies | Keep the WebSocket starter, STOMP.js, Spring AMQP and AWS SDK v2 S3. They have named Phase 6–8 uses. AMQP already affects health and integration coverage. Use Spring Task Scheduling in the existing application. No separate scheduling platform is needed. |
| Transactions and data | Preserve RoomAccess, RoomTransactions, MessageTransactions, UploadTransactions, the event_outbox table, references and tests. Retain V1 and V2 unchanged. Future schema changes require forward migrations. A simpler relay does not remove transactional writes. |
| Security and routes | The current fallback security chain denies unmatched requests. The authenticated /ws upgrade shares the room session filter. Vite forwards REST and WebSocket traffic. The release shell still needs narrow security rules. |
| Optional infrastructure | No reverse-proxy package, object-storage emulator, managed database, managed broker or separate worker is needed. Omit their planned provisioning. No existing runtime dependency was identified as safe to remove solely because of this revision. |
| Delivery automation | Keep .github/workflows/verify.yml. It currently runs checks on pushes and pull requests. Deployment remains manual and independent of hosted CI. CloudFormation and additional GitHub Actions automation are optional future enhancements. |

## Test strategy and reporting

- Use controllable UTC time and separate concurrent connections. Cover the instant before, at and after the deadline. Use disposable MySQL and RabbitMQ Testcontainers, isolated temporary directories and mocked S3 responses. Verify real cloud behavior only after approval.
- Exercise React with independent cookie sessions, keyboard navigation, multi-tab disconnects, live recovery, cancellation and slow networks. Measure the proposed performance and cleanup targets under documented conditions.
- Keep development out of public networks. Record unexecuted checks and unresolved assumptions, including certificate renewal, timing budgets and the single-host failure model. Update contracts and provide the [phase report](../AGENTS.md#end-of-phase-report) after each requested phase.
