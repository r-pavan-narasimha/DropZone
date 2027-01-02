# WebSocket and STOMP contract

Phase 6 implementation, runtime verification **PENDING**. Vite proxies `ws://127.0.0.1:5173/ws` upgrades to Spring in development. The client derives the socket URL from the page origin and selects WSS on HTTPS. Spring hosting of the compiled React site remains future work.

Use native WebSocket at `/ws` over WSS in deployment, STOMP 1.2 and JSON UTF-8 bodies. Use Spring's in-process simple broker. Do not expose RabbitMQ to browsers. Types refer to the [REST schemas](api-contract.md).

## Establishment and permissions

1. Bootstrap the cookie and CSRF token through the same origin using HTTPS in deployment and loopback HTTP in dev. Require exact allowed Origin and a live cookie during upgrade. Bind an internal session principal. Do not accept URL tokens, client principals, login or passcode headers as identity.
2. Require `X-CSRF-TOKEN` on CONNECT, validate the session again and negotiate heartbeats. Both peers offer 10-second heartbeats. Each upgrade uses a unique public principal name. The session UUID stays internal. Failed authentication or protocol violations close the socket with a sanitized ERROR when possible.
3. Apply an exact destination allowlist. Reject wildcard subscriptions, unexpected headers that affect routing and unsupported commands. Validate UUID segments and server-side membership on each room operation. Never trust a body-supplied room or sender.

| Client frame | Destination | Permission and effect |
| --- | --- | --- |
| SUBSCRIBE | `/user/queue/results` | Authenticated session, private command results for originating socket only |
| SUBSCRIBE | `/topic/rooms/{roomId}/events` | Active member of live room. Register presence after subscription succeeds. |
| SEND | `/app/rooms/{roomId}/messages` | Active member of live room. Validate and persist SendMessage. |
| UNSUBSCRIBE / DISCONNECT | No destination | Remove only owned subscriptions and release presence references even after revocation. |

Deny client SEND to broker destinations and subscriptions to application, raw queue or other user destinations. Bind each room subscription to the membership ID at admission. Rejoining cannot reactivate a stale subscription. Use an explicit outbound guard immediately before writing each protected frame, including private results with room data. Revalidate session, membership and deadline. The outbound executor drops protected messages on authorization failure. A transport can remain open without data access. Use one room per socket, with separate sockets for different tabs. Subscribe to private results first, then the room. Sending requires that same room subscription. Use a new socket after room unsubscribe.

## Frames and results

SendMessage has exactly `clientMessageId:uuid` and `text:string`. Generate the UUID once per logical send and reuse it on retry. Require 1–2,000 Unicode code points, valid Unicode and at least one non-whitespace character. Maximum inbound STOMP frame is 32 KiB including headers. Treat text as plain text.

```json
{
  "clientMessageId": "6ae29e72-6aa8-46da-b1fc-60b05cab99ff",
  "text": "Ready to share?"
}
```

Every application event has `type:string`, `roomId:uuid`, `occurredAt:time` and `data:object`. The table defines data. All events originate on the server.

| Channel | type | data and handling |
| --- | --- | --- |
| events | MESSAGE_CREATED | REST Message. Emit only for new commits. Deduplicate by room and seq. |
| events | PRESENCE_CHANGED | `membershipId:uuid, status:JOINED or ONLINE or OFFLINE or LEFT, displayName:string or null`. Refresh Participants to reconcile changes. |
| future Phase 7 | FILES_CHANGED | Empty object. Refresh FilePage and Room usage after successful publication. |
| results | MESSAGE_ACCEPTED | `clientMessageId:uuid, messageId:uuid, seq:seq`. Sent after commit, including identical retries. |
| results | MESSAGE_REJECTED | `clientMessageId:uuid, code:string, retryAfterSeconds?:integer`. Codes VALIDATION_FAILED, KEY_CONFLICT, RATE_LIMITED or TEMPORARILY_UNAVAILABLE. |

Use an application rejection only for a valid correlation ID and authorized sender. Disallowed inbound commands and destinations trigger a sanitized protocol error. Malformed JSON or an unrecognizable client UUID receives no correlated result. The UI reports an unconfirmed send after ten seconds. A STOMP receipt is never proof of persistence. No final room event is required at expiration.

## Presence and gap recovery

GET participants returns onlineMembershipIds alongside the seat roster. Join and leave notifications follow transaction commit and include the display name. Socket-only changes carry the membership ID with a null display name. A disconnect changes connectivity without releasing a seat. File events remain deferred.

- Track socket/subscription references per membership. First live room subscription makes it online, last removal or heartbeat timeout makes it offline. Leave removes the seat. Duplicate disconnects are harmless. A join without subscription appears offline in the next snapshot.
- Reconnect with exponential jitter from 1 to 30 seconds. Revalidate the session and GET Room first. Stop for 401, 404 or 410 and clear private state. Do not loop automatically on a denied invitation.
- Subscribe to results and room events, buffer live messages, then fetch Participants and History after the last contiguous seq (zero on fresh load). Page through a fixed highWaterSeq. Merge by seq, ignore duplicates and request missing ranges before advancing past a gap.
- Run another catch-up after subscribing and reconcile history every 30 seconds and on visibility regain. Refresh membership and online status on changes, on visibility regain and approximately every eight seconds. This covers subscription races, reordered presence notifications and a lost final event. Coalesce refreshes. Ignore stale responses from previous memberships.
- Retry an uncertain pending send only under the same membership with the original clientMessageId and exact text. Never resend automatically after a leave/rejoin. Keep history and pending text in memory only.

**Verification:** simulate a dropped acceptance, two reordered frames, a server restart, a multi-tab disconnect and expiry while an outbound frame is queued. Verify ordered recovery without duplicates and no delivery after revocation.
