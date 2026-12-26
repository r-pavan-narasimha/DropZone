# REST contract v1

## Implemented in Phase 2

GET `/api/v1/health` is the only public application endpoint. It requires no session and returns HTTP 200 with `{"status":"UP"}` or HTTP 503 with `{"status":"DOWN"}` when an active health indicator fails. The development application checks MySQL and RabbitMQ through Actuator. No component details, exception messages or management index are exposed. Startup failure can leave the entire endpoint unreachable. Clients must distinguish this from an explicit DOWN response.

All session and room operations below are future contracts. The public health check is exempt from the future cookie and application error-envelope requirements.

Proposed same-origin base `/api/v1`. JSON uses UTF-8 and camelCase. Times are RFC 3339 UTC strings ending in Z, identifiers UUID strings, sizes integer bytes. Sequence numbers are decimal strings on the wire to preserve BIGINT precision. All endpoints return `Cache-Control: no-store`. No client supplies identity, role, storage key or server time.

## Authentication

`POST /session` creates or resumes an anonymous session. Require the configured Origin, JSON body `{}` and custom header `X-DropZone-Bootstrap: 1` to prevent cross-origin form submission. Issue the [secure cookie](security-design.md) and return a session-bound CSRF token. Never replace a valid session on bootstrap. All other endpoints require the cookie. All subsequent unsafe methods require the exact Origin and `X-CSRF-TOKEN` header. Creation and joining establish membership. Every room-scoped endpoint requires a live session, active membership and unexpired room, including retries and every page.

Successful creation and joining refresh session validity and cookie expiry under the [session policy](security-design.md). The CSRF token remains valid for the same session. Bootstrap again to read the updated sessionExpiresAt.

## Endpoints

Paths below are relative to the base. A dash means no body.

| Method and path | Request | Success | Specific failures |
| --- | --- | --- | --- |
| POST /session | {} | 201 new or 200 resumed Session | 403 origin/header |
| POST /rooms | Create | 201 Room | 400 lifetime, 503 code allocation exhausted |
| POST /rooms/join | Join | 200 Room, including repeat join | 404 unavailable, 409 full |
| GET /rooms/{roomId} | — | 200 Room | 404 or 410 |
| DELETE /rooms/{roomId}/membership | — | 204 no body | 404 after leave |
| GET /rooms/{roomId}/participants | — | 200 Participants | 404 or 410 |
| GET /rooms/{roomId}/messages | History query | 200 History | 400 invalid cursor |
| GET /rooms/{roomId}/files | File query | 200 FilePage | 400 invalid cursor |
| POST /rooms/{roomId}/files | Upload | 201 File or 200 completed replay | 409 conflict or quota, 413 size, 415 type |
| GET /rooms/{roomId}/files/{fileId}/content | — | 200 binary attachment | 404 unavailable, 503 storage failure before headers |

Messages are published only via [STOMP](websocket-contract.md). There is no anonymous room lookup, public download or server-side QR endpoint.

## Wire schemas

Fields are required unless marked ?. Brackets denote arrays. A nullable cursor is present even on the final page.

| Name | Fields and validation |
| --- | --- |
| Session | `csrfToken:string, sessionExpiresAt:time, serverTime:time` |
| Create | `lifetimeMinutes?:integer` from 1 through 1,440, default 60. A new POST creates a new room. Do not auto-retry uncertain creates. |
| Join | `code:string`. Trim outer whitespace, require five ASCII letters, uppercase before lookup. |
| Member | `membershipId:uuid, displayName:string` |
| Room | `roomId:uuid, code:string, self:Member, createdAt:time, expiresAt:time, serverTime:time, lastSeq:seq, usedBytes:integer, reservedBytes:integer` |
| Participant | Member fields plus `online:boolean` |
| Participants | `items:Participant[], snapshotAt:time`. Includes offline members holding seats. |
| Message | `messageId:uuid, clientMessageId:uuid, roomId:uuid, seq:seq, author:Member, text:string, createdAt:time` |
| History | `items:Message[], highWaterSeq:seq, hasMore:boolean` |
| File | `fileId:uuid, roomId:uuid, filename:string, sizeBytes:integer, uploader:Member, createdAt:time` |
| FilePage | `items:File[], nextCursor:string or null` |

Use strict JSON types, reject unknown request fields, malformed IDs and duplicate parameters. Reject invalid inputs before side effects. Apply Jakarta Bean Validation plus service-level access and quota checks.

## Pagination and recovery

- History accepts `afterSeq` (exclusive, default `0`), optional `throughSeq` (inclusive, default current lastSeq) and `limit` (default 50, range 1–100). Require `0 <= afterSeq <= throughSeq <= lastSeq`. Sort ascending. Return the chosen ceiling as highWaterSeq. Keep it fixed across pages and advance afterSeq to the final item while hasMore. Start a fresh sync for later arrivals.
- Files accept the same limit bounds and an optional opaque `cursor` encoding room ID and the last creation time and ID. Validate shape and room binding. Order newest first by (createdAt,id), continue strictly below that tuple. Refresh from page one for new files. Cursors never grant access.

## File transfer

Send `application/octet-stream`, exact Content-Length 1–10,000,000, `Idempotency-Key` UUID and `X-File-Name` percent-encoded UTF-8. Use a sized browser Blob so the browser sets length. Reject missing length (411), unsupported encodings (415), invalid or empty names, control characters, path separators, dot paths or names over 255 decoded UTF-8 bytes (400). Enforce actual size independently. Reject projected totals over 100,000,000 bytes with 409 ROOM_STORAGE_FULL.

Scope the key to the membership. Same key identifies the original upload. Reject changed filename or length with 409 KEY_CONFLICT. A completed replay returns original metadata without overwriting bytes, even if a same-length body differs. HELD or RELEASING returns 409 UPLOAD_PENDING. RELEASED returns 409 UPLOAD_FAILED and requires a fresh key. On timeout retry with the original key first.

Download only READY objects scoped to this room. Set safe attachment Content-Disposition, octet-stream, length and nosniff. Abort a revoked or failed stream after headers. Clients discard incomplete bodies. No redirects to S3.

## Errors

```json
{
  "code": "VALIDATION_FAILED",
  "message": "Check the submitted fields.",
  "requestId": "7e1362b0-8242-4468-9360-58be68754490",
  "fields": [{"field": "lifetimeMinutes", "reason": "OUT_OF_RANGE"}]
}
```

Return a stable machine code, safe message, server request UUID and optional fields array. Never echo submitted values. JSON applies to application errors before streaming. Handle proxy transport errors without assuming JSON.

| Status | Meaning |
| --- | --- |
| 400 / 411 / 413 / 415 | VALIDATION_FAILED / LENGTH_REQUIRED / FILE_TOO_LARGE / UNSUPPORTED_MEDIA_TYPE |
| 401 / 403 | SESSION_REQUIRED for invalid or expired cookie / REQUEST_FORBIDDEN for CSRF or origin |
| 404 | NOT_FOUND for nonmembers, missing resources, unknown or expired invite codes and purged rooms |
| 409 | ROOM_FULL or file conflicts above |
| 410 | ROOM_EXPIRED only for a verified retained member of an expired room |
| 429 | RATE_LIMITED with Retry-After in seconds |
| 500 / 503 | INTERNAL_ERROR / TEMPORARILY_UNAVAILABLE. Retry only safe or explicitly deduplicated requests with backoff. |
