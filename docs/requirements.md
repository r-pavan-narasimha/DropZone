# DropZone requirements

**Share now. Disappear later.** An academic cloud computing project for temporary, account-free conversations and file exchange.

Phase 1 defines the target system. Nothing here asserts that an endpoint, safeguard or deployment exists. [Project instructions](../AGENTS.md) govern scope. The policies below distinguish fixed requirements from design proposals used consistently throughout the other documents.

## Required behavior

| ID | Capability | Server obligation |
| --- | --- | --- |
| R1 | Anonymous participation | Issue a session without registration or login. Assign a random display name to each participant. |
| R2 | Invitations | Create a room with a unique five-letter code. Accept typed codes and QR invitations through the same join checks. |
| R3 | Room limits | Admit at most 10 participants. Allow configurable shorter lifetimes up to 24 hours. Show a countdown. |
| R4 | Conversation | Deliver real-time messages, retain history during room life and recover missed messages after reconnect. Limit each message to 2,000 characters. |
| R5 | Presence | Reflect connected participants and changes live. |
| R6 | Files | Allow uploads and authorized downloads. Limit one file to 10 MB (10,000,000 bytes) and cumulative room storage to 100 MB (100,000,000 bytes). |
| R7 | Expiration | Revoke server access automatically at expiration, then delete room records and stored objects automatically. |

## Proposed business rules and assumptions

No changes to the fixed requirements are proposed. The following interpretations need product review before their implementation phases. Technical choices in the linked designs are proposals unless specified in AGENTS.md.

- **Time.** Accept integer lifetimes of 1–1,440 minutes, default 60. Start at creation. No extensions. Use UTC and the half-open interval `createdAt <= now < expiresAt`. No grace period for access.
- **Seats.** Phase 4 grants one owner privilege. The creator occupies seat one and the original active creator membership can close the room early. This authority ends at leave or session expiry and never transfers to a new membership. One session occupies at most one seat per room across tabs. A disconnected member keeps the seat until explicit leave, session expiry or room expiry. Closing a tab only affects presence. A lost cookie may strand a seat. Consider a shorter offline lease only if approved.
- **History.** Members see the full room history and shared files, including earlier contributions. Leaving ends access and frees a seat. Rejoining with a valid code creates a new membership. Prior contributions keep their original author attribution until cleanup.
- **Invites.** Generate uppercase A–Z codes unique across retained rooms. Trim outer whitespace and uppercase ASCII input. Reuse is possible after purge. QR encodes the same invitation in a URL fragment. Anyone holding it can attempt to join.
- **Content.** Count Unicode code points, including whitespace. Reject malformed Unicode and whitespace-only messages. Accept nonempty files. Count stored files plus outstanding reservations against capacity. No participant file deletion or message editing in this scope.
- **Operations.** Start with one application instance. Target discovery of expired rooms within 60 seconds and completed cleanup within 15 minutes under healthy dependencies. These are proposed monitoring targets, never access grace periods or unconditional deletion guarantees.

## User workflows

1. **Create and invite.** Open the site, establish a session, select a lifetime, create the room and display its code, locally generated QR and countdown. Share outside the application.
2. **Join.** Type a code or scan a QR, confirm joining, then load the assigned name, participants, history and file list. On refusal, offer retry without revealing private room details.
3. **Converse.** Send text, show pending status until the server confirms persistence, merge live messages with history and show connection loss. Reconnect and fill gaps before marking the view current.
4. **Exchange.** Select a file, show progress, handle size or capacity rejection and refresh the list on completion. Members download through an authorized application request.
5. **Exit.** Leave explicitly, wait for expiry or close early as the active creator. Clear volatile room state, stop transfers and subscriptions, and return to the landing view. Explain that saved copies can remain.

## Non-functional requirements

- Enforce constraints server-side under concurrent requests. Persist acknowledged messages across application restarts. Recover from duplicate delivery and interrupted cleanup.
- Keep S3 private, use least privilege and exclude secrets and private content from telemetry. Describe anonymity limits honestly. See [security](security-design.md).
- Keep one modular deployable, reproducible migrations, bounded pages and bounded resource use. Monitor denial rates, recovery lag and cleanup backlog without content.
- Proposed usability and performance tests use keyboard-only creation/joining, a text alternative to QR, and p95 send-to-display under two seconds for ten connected clients in one room on a healthy local test network. Record workload and environment.

## Acceptance scenarios

| ID | Observable pass condition |
| --- | --- |
| R1 | A clean browser enters without credentials. Two tabs share a seat and name. Separate sessions get separate membership identities. |
| R2 | Typed and scanned invitations reach the same room. Forced generator collisions retry without returning duplicate codes. |
| R3 | With nine seats occupied, exactly one of two distinct simultaneous joins succeeds. A current member can retry at ten. Reject 0 and 1,441 minutes. Accept 1 and 1,440. |
| R4 | Accept 2,000 and reject 2,001 code points, including supplementary characters. Disconnect, send elsewhere, reconnect and display each committed sequence exactly once, in order. |
| R5 | Closing one of two tabs keeps the member online. Losing the last connection eventually shows offline. Explicit leave revokes all tabs for that room. |
| R6 | Accept exactly 10,000,000 bytes and reject one more. At 90,000,000 committed bytes only one of two concurrent 10 MB uploads fits. A nonmember cannot download by guessing an ID. |
| R7 | Freeze cleanup, advance through the exact deadline and verify denial on HTTP, open sockets and transfers. Restore dependencies, replay cleanup twice and verify no room data or objects remain. |

See the [implementation gates](development-plan.md) for test ownership.
