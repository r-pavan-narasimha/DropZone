# Security design

## Trust boundaries and threats

The browser, invitation bearer, uploaded content and all client-supplied identifiers are untrusted. Nginx is the only public ingress. The application authenticates each operation. Treat database, broker, cloud credentials and operators as privileged. Anonymous use means no account signup. Network operators can observe metadata and the server processes plaintext. The design provides no end-to-end encryption or guarantee of complete anonymity.

| Threat | Control | Residual risk or verification |
| --- | --- | --- |
| Cookie theft, fixation, CSRF | Server-generated opaque cookie, TLS, Origin and token checks | Test forged origins, fixed IDs and expired sessions. XSS can still act as the user. |
| Code guessing and seat exhaustion | Random codes, layered limits, uniform unavailable response | A valid code is a bearer invitation. Distributed guessing and sharing remain possible. |
| Cross-room access or stale subscription | Verify membership and scope every lookup, guard outbound frames | Substitute room/file IDs, leave during delivery and test old subscriptions after rejoin. |
| Stored XSS or hostile files | Plain text rendering, restrictive CSP, attachment-only downloads | Downloaded files can be harmful. No malware scanning is assumed. |
| Oversubscription or denial of service | Database locks, quotas, timeouts, bounded concurrency | Test slow clients, parallel uploads and reconnect storms. |
| Missed expiry or failed cleanup | Independent deadline checks, leases, watchdog and orphan scans | Simulate unavailable dependencies and monitor deletion lag. |
| Telemetry or credential leakage | Allowlisted fields, least privilege, retention limits | Inspect proxy, framework, broker and CI output with synthetic canaries. |

## Phase 4 implementation

The room API uses stateless Spring Security authentication with the internal session UUID as principal. The browser receives only an opaque credential, never that UUID. Unauthenticated room operations fail. Only the original active creator membership can close the room. Neither a code nor a user-supplied membership identifier is accepted as proof of identity.

Production defaults to the Secure cookie described below. Only the development and test profiles use `dz-dev` without Secure for local HTTP. Development binds to loopback and expects the exact origin `http://127.0.0.1:5173`. Configure `DROPZONE_ORIGIN` for the trusted HTTPS site outside local use. Never enable the dev profile on a public host. Do not trust client forwarding headers. The current buckets use the direct connection address, so clients behind a proxy share its IP budget. Review trusted proxy handling before deployment.

The custom filter checks Origin and a session-bound HMAC header on room writes. Bootstrap instead requires an exact Origin, a dedicated header and JSON. A fresh 256-bit CSRF secret is generated at process start. Restart invalidates CSRF tokens, and re-bootstrap recovers one without changing a still-valid session. The filter rejects ambiguous cookies and repeated security headers. Raw database exception logging from Hibernate's SQL helper is suppressed because duplicate-key diagnostics can contain codes.

## Anonymous sessions

- Generate 32 random bytes with a cryptographically secure generator. Store a SHA-256 digest in MySQL. Use a host-only `__Host-dz` cookie with Secure, HttpOnly, SameSite=Lax, Path=/ and no Domain. No session IDs in URLs, client storage, STOMP payloads or responses.
- Server validity is 24 hours from bootstrap, refreshed to 24 hours on successful create or join so it covers the room lifetime. Refresh cookie expiry at the same time. Reject expired identities before renewal. Never extend a room by extending a session. A lost cookie cannot recover a membership.
- Issue a session-bound CSRF token on bootstrap, for example an HMAC of the opaque token with a separate server secret. Compare securely. Keep the token in memory. Use the [REST rules](api-contract.md) and require it on STOMP CONNECT. Disable cross-origin API access. Validate exact scheme, host and port. Trust forwarding headers only from the configured proxy.
- Authenticate HTTP upgrade and bind the principal. Explicitly guard outbound frames because [Spring Security WebSocket authorization](https://docs.spring.io/spring-security/reference/servlet/integrations/websocket.html) covers inbound messaging. Reject unknown destinations by default. See also [OWASP session guidance](https://cheatsheetseries.owasp.org/cheatsheets/Session_Management_Cheat_Sheet.html).

## Invitations and abuse limits

Choose five independent uniform A–Z letters with a secure random generator and enforce uniqueness in MySQL. There are only 11,881,376 possible codes. Never use one as a reusable authorization credential. A full-room response can reveal a valid code. Do not provide discovery or search. Generate QR locally for `https://<host>/join#CODE`, read and clear the fragment immediately and require confirmation. Use no third-party analytics.

Bootstrap, creation, join and room read limits are implemented. Room leave and close share the read budget. Socket, chat and transfer limits remain proposals. Single-instance limits use bounded token buckets with the listed refill rate and capacity equal to the listed count. Apply all relevant buckets. Use short-lived in-memory counters and avoid logging raw addresses or guesses.

| Action | Initial limit |
| --- | --- |
| Bootstrap and socket upgrade | 30 each per minute per source IP |
| Create | 5 per hour per session and 20 per hour per IP |
| Join including failures | 5 per minute per session and 20 per minute per IP |
| Chat SEND | 10 per 10 seconds per membership and 60 per minute per session |
| Room reads | 120 per minute per session |
| File transfers | 10 starts per minute per session, 2 simultaneous per session, 8 per instance |
| Connections | 5 active sockets per session |

Return 429 and Retry-After on HTTP limits or a private STOMP rejection for an authorized send. Apply escalating cooldowns for repeated failures, monitor aggregate join failures and throttle globally during attacks. Tune for campus NAT. Restart resets local counters. Keep the edge limit independent. Users can obtain new sessions, so session limits alone are insufficient.

## Files, expiration and confidentiality

- Authorize before reserving, before publication and before opening a download. Bind IDs to the requested room. Keep private keys independent of filenames. Use Block Public Access, disabled ACLs, encryption at rest, TLS and a dedicated prefix. No public or presigned download URLs. Enforce both actual and declared sizes.
- Stream with bounded buffers. Check local deadlines before every chunk, actively cancel on expiry or leave, and revalidate membership during transfers. Disable proxy buffering for transfers. Fail closed when authorization cannot be verified. Already transmitted bytes, network buffers and participant copies cannot be recalled.
- Apply the same UTC cutoff to reads, writes, subscriptions and dispatch. Synchronize clocks and monitor drift. Clear browser state on denial. Use no-store responses, no private service-worker cache, nosniff, no-referrer and a CSP limited to own assets and the exact WebSocket origin, with object and framing disabled.
- Render text and filenames as escaped text. Reject dangerous filename syntax. Never inline or execute uploaded data. Keep private content out of exception bodies, SQL bind logs, access logs, traces and cleanup events. Log route templates, status, latency and random request IDs only.
- Use instance roles for AWS, protected runtime secret mounts for database, AMQP and CSRF secrets, separate environment credentials and rotation procedures. Never place secrets in Git, Vite variables, images, CloudFormation outputs or CI logs. Restrict Actuator and broker administration to private operators.
- Purge live records and objects as described in [messaging](messaging-design.md). Document retention of any backups, database logs and provider metadata before launch. Do not promise immediate physical erasure or deletion of user copies.
