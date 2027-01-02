# Implementation roadmap

Start with [requirements](requirements.md) and [architecture](architecture.md). Phase 1 covers planning. Phase 2 adds the [local foundation](../README.md), CI configuration and health page. Later phases require separate requests. A completed design does not authorize deployment.

The backend uses Java 21, Spring Boot 3.5.16, Maven 3.9.16 and AWS SDK S3 2.61.7. Spring Boot manages JUnit 5, Mockito and Testcontainers. The frontend uses Node 24, React 19, TypeScript 5.9, Vite 8 and Tailwind 4. Exact frontend dependencies are locked in package-lock.json. Optional S3 emulation and provider selection move to the file phase because this phase has no storage operations.

## Decisions to review

| Before phase | Proposed decision | Consequence |
| --- | --- | --- |
| 2 | One application instance and local MySQL and RabbitMQ | Simple broker, in-memory presence and local throttles require one instance. Select the local storage provider before phase 6. |
| 3 | 60-minute default, 1–1,440 minute range, seat held across disconnect, session refreshed on create/join | Lost cookies may leave seats occupied. Confirm the tradeoff between reconnection and capacity. |
| 4 | 30-second scans and 15-minute healthy cleanup target | Measure under outages and verify recovery. Access ends at the deadline in all cases. |
| 5 | Full history for later joiners, Unicode code points, 30-second reconciliation | Disclose visibility to participants and verify reconnect load. |
| 6 | Five-minute maximum reservation, raw uploads, no file removal by members | Validate transfer timeouts, capacity and safety on target networks. |
| 7 | Locally generated QR with URL fragment | Review a small compatible QR library if needed. Do not send invitations to external services. |
| 8–9 | Performance targets, telemetry retention, demo data loss risk, budget and teardown | Require measured evidence and explicit approval before cloud use. |

No change to the mandatory product limits or stack is proposed.

## Phases and gates

The requested Phase 5 delivers the room UI portion of the original browser plan. React Router serves `/`, `/create`, `/join`, `/rooms/:id`, `/expired`, `/status` and a fallback page. The UI renders invitation links as QR codes locally with qrcode.react. A fragment pre-fills the join form without submitting it. The Axios client uses the anonymous cookie and bootstraps CSRF protection for writes.

On reload the server checks access again. The room view refreshes room details and participants every eight seconds and when the page becomes visible. This shows memberships, including disconnected members. Live presence, chat, transfers and cleanup delivery remain future work. The countdown uses server time and elapsed browser time. The backend enforces the deadline. See the [manual checks](../README.md#verify-the-room-ui).

The requested sequence now has Phase 3 for persistence and Phase 4 for anonymous authentication and room management, including owner closure. The table below preserves the original planning numbers. Its sessions and rooms gate spans the two delivered phases. Automated cleanup, originally proposed as row 4, remains a separate future request.

| Phase | Depends on | Scope | Acceptance gate |
| --- | --- | --- | --- |
| 1. Planning | Repository inspection | Nine linked design documents covering R1–R7 | Check links, shared terminology, limits, schemas, diagrams and explicit assumptions. No application changes. |
| 2. Foundation | 1 | React/TypeScript/Vite, Tailwind, Router, Axios, Java 21 Maven and Spring Boot foundation, Compose, testing and CI | Clean checkout builds both applications. Local dependencies pass health checks. Flyway runs against empty MySQL and repeats safely. CI exercises tests without cloud access. |
| 3. Sessions and rooms | 2 | [Schema](database-design.md), [REST](api-contract.md), anonymous identity, code generation, membership, leave, access policy, time source, rate limits | R1 session checks, R2 code collision and repeat-join tests, and R3 concurrent tenth-seat tests pass. Expired rooms refuse every implemented operation even with workers stopped. |
| 4. Expiration and cleanup | 3 | [Outbox and RabbitMQ](messaging-design.md), lease recovery, database deletion, session reap and metrics | R7 database tests pass across restart, broker outage, duplicate delivery and failed commit. Verify no private payloads. Extend deletion for objects in phase 6. |
| 5. Conversation and presence | 3, 4 | [STOMP](websocket-contract.md), message persistence, private results, presence, history and expiry disconnect | R4–R5 pass for multiple clients, reconnect gaps, duplicate sends, denied subscriptions and queued delivery at expiry. R7 purges message history. |
| 6. File exchange | 3, 4, 5 | Private storage, reservation accounting, authorized streaming, file notifications and orphan reconciliation | R6 and full R7 pass for exact decimal boundaries, racing uploads, invalid file IDs, interrupted writes, mid-stream expiry, late objects and partial deletion. |
| 7. Browser workflows | 3–6 | Create, join, QR, countdown, chat, presence, upload/download, reconnect and accessible failure states | Demonstrate R1–R7 in independent browsers, multiple tabs and keyboard-only flows. Verify no login form, private browser cache or external QR request. |
| 8. Integrated verification | 7 | [Threat checks](security-design.md), race testing, fault injection, load tests, observability and privacy review | Run all acceptance scenarios through Nginx. Record p95 chat latency, cleanup lag, resource peaks and failures. Resolve critical findings and verify log redaction. |
| 9. Release preparation | 8 | [Deployment](deployment-design.md), release artifacts, Compose and CloudFormation validation, HTTPS, cost estimate, rollback and teardown runbooks | Local release smoke test and offline configuration checks pass. Review IAM and retention. Record cloud verification as pending until explicitly approved. |

## Test strategy and reporting

- Use JUnit 5 and Mockito for policy, clock and service failure tests. Use controllable UTC time for the instant before, at and after expiry.
- Use Testcontainers for MySQL and RabbitMQ, plus isolated S3-compatible storage. Run parallel requests on separate connections with barriers. Verify database invariants and actual object listings after retries. Record any provider behavior requiring approved AWS verification.
- Use React testing tools for state transitions, timer drift, pending sends and error presentation. Exercise the real reverse proxy with separate anonymous browser sessions for end-to-end acceptance.
- Keep each intermediate phase local until the complete security and deletion gates pass. Update affected contracts and trace tests to R1–R7. Document deviations before changing decisions.
- Close each phase with scope, changed files, decisions, commands, results, limitations, manual checks and a suggested commit message as required by [AGENTS.md](../AGENTS.md). Never infer a passing result from an unexecuted check.
