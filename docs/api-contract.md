# REST contract v1

## Implemented through Phase 6

The same-origin base is `/api/v1`. Paths in the tables are relative to it. Requests and responses use UTF-8 JSON. Identifiers are UUID strings, times are UTC instants ending in Z, sizes are integer bytes and sequence numbers are decimal strings. Responses use `Cache-Control: no-store`. Only the message history GET accepts the pagination parameters below. Never send a session identifier, membership ID, role or timestamp to claim access.

GET `/health` remains public. It returns 200 with `{"status":"UP"}` or 503 with `{"status":"DOWN"}` when an active health indicator fails. Health uses its own response format. It does not expose component details.

## Sessions and request security

1. POST `/session` with `Content-Type: application/json`, body `{}`, the configured Origin and `X-DropZone-Bootstrap: 1`. The server generates an anonymous session if the cookie is absent or invalid. Repeating with a valid cookie returns the same identity without extending it.
2. Keep the response's `csrfToken` in memory. Browsers manage the HttpOnly cookie. Send the cookie on all room requests. For POST and DELETE include the exact Origin and `X-CSRF-TOKEN` with the session's token. Never put tokens into URLs. Bootstrap again after a server restart to refresh the CSRF token.
3. Successful creation or joining refreshes the server session and cookie for 24 hours. The room deadline is independent. Leaving frees only the corresponding room seat. A lost cookie cannot restore previous membership.
4. The dev profile expects `http://127.0.0.1:5173` and uses `dz-dev` on loopback HTTP. The default secure setting uses `__Host-dz` over HTTPS. Set `DROPZONE_ORIGIN` to the exact trusted HTTPS origin outside development. See [security](security-design.md).

## Implemented endpoints

| Method and path | Body | Success | Specific failures |
| --- | --- | --- | --- |
| POST /session | {} | 201 new or 200 resumed Session | 403 origin or bootstrap header |
| POST /rooms | Create | 201 Room | 400 lifetime, 503 allocation exhausted |
| POST /rooms/join | Join | 200 Room, including repeated joins | 404 unavailable, 409 full |
| GET /rooms/{roomId} | — | 200 Room | 404 or 410 |
| GET /rooms/{roomId}/messages | — | 200 History | 400 invalid page, 401 missing session, 404 missing membership, 410 expired |
| GET /rooms/{roomId}/participants | — | 200 Participants | 404 or 410 |
| GET /rooms/{roomId}/membership | — | 200 Member for the current cookie in this room | 404 or 410 |
| DELETE /rooms/{roomId}/membership | — | 204 no body | 404 after leave, 410 expired |
| POST /rooms/{roomId}/close | — | 204 no body | 403 other member, 404 nonmember, 410 already expired or closed |

The creator holds the first of ten seats. The original active creator membership alone can close a room early. This marks it EXPIRED and writes an expiry event in the same transaction. The original scheduled expiresAt is preserved. Leave permanently ends that membership's authority. Rejoining creates another identity without ownership. Existing rooms without a recorded owner expire on schedule. A code allows an admission attempt only. Membership checks apply to every subsequent room operation.

| Schema | Fields |
| --- | --- |
| Session | `csrfToken:string, sessionExpiresAt:time, serverTime:time` |
| Create | `lifetimeMinutes?:integer` from 1 through 1,440. Omit for 60. Explicit null, strings and fractions are invalid. Each successful POST creates a separate room. |
| Join | `code:string`. Strip surrounding whitespace and require exactly five English letters. Lowercase is accepted. |
| Member | `membershipId:uuid, displayName:string, joinedAt:time, owner:boolean` |
| Room | `roomId:uuid, code:string, self:Member, createdAt:time, expiresAt:time, serverTime:time, lastSeq:seq, usedBytes:integer, reservedBytes:integer` |
| Participants | `items:Member[], snapshotAt:time, onlineMembershipIds:uuid[]`. The online subset has a live room subscription. Offline seats remain members. |

Unknown fields and duplicate JSON keys are invalid. Session initialization allows 30 requests per minute per IP. Creation allows 5 per hour per session and 20 per hour per IP. Join attempts including failures allow 5 per minute per session and 20 per minute per IP. Other room operations share 120 per minute per session. These are in-memory token buckets. A 429 response includes Retry-After in seconds.

## Example with two clients

Start the dev backend and Vite as described in the [README](../README.md). This PowerShell example keeps independent cookie jars and passes the returned tokens without printing them. For direct backend testing, change only `$base` to `http://127.0.0.1:18080/api/v1`.

```powershell
$origin = 'http://127.0.0.1:5173'
$base = "$origin/api/v1"
$start = @{ Origin = $origin; 'X-DropZone-Bootstrap' = '1' }
$a = Invoke-RestMethod "$base/session" -Method Post -Headers $start -ContentType application/json -Body '{}' -SessionVariable owner
$b = Invoke-RestMethod "$base/session" -Method Post -Headers $start -ContentType application/json -Body '{}' -SessionVariable guest
$ha = @{ Origin = $origin; 'X-CSRF-TOKEN' = $a.csrfToken }
$hb = @{ Origin = $origin; 'X-CSRF-TOKEN' = $b.csrfToken }
$room = Invoke-RestMethod "$base/rooms" -Method Post -WebSession $owner -Headers $ha -ContentType application/json -Body '{"lifetimeMinutes":30}'
$url = "$base/rooms/$($room.roomId)"
$invite = @{ code = $room.code.ToLowerInvariant() } | ConvertTo-Json
Invoke-RestMethod "$base/rooms/join" -Method Post -WebSession $guest -Headers $hb -ContentType application/json -Body $invite
Invoke-RestMethod $url -WebSession $guest
Invoke-RestMethod "$url/membership" -WebSession $guest
Invoke-RestMethod "$url/participants" -WebSession $owner
Invoke-RestMethod "$url/membership" -Method Delete -WebSession $guest -Headers $hb
Invoke-RestMethod "$url/close" -Method Post -WebSession $owner -Headers $ha
```

Illustrative 201 Room response for the creator:

```json
{
  "roomId": "378b72da-6a7a-4468-805e-83e87d97d446",
  "code": "KPDXY",
  "self": {
    "membershipId": "7f3d0d70-4e0e-4ed7-a288-d6a609fc561f",
    "displayName": "Jade Otter 3821",
    "joinedAt": "2026-12-26T12:00:00.003Z",
    "owner": true
  },
  "createdAt": "2026-12-26T12:00:00Z",
  "expiresAt": "2026-12-26T12:30:00Z",
  "serverTime": "2026-12-26T12:00:00.005Z",
  "lastSeq": "0",
  "usedBytes": 0,
  "reservedBytes": 0
}
```

## Errors

```json
{
  "code": "VALIDATION_FAILED",
  "message": "Check the submitted fields.",
  "requestId": "7e1362b0-8242-4468-9360-58be68754490",
  "fields": [{"field": "lifetimeMinutes", "reason": "OUT_OF_RANGE"}]
}
```

Return a stable machine code, safe message, server request UUID and optional fields array. Never echo submitted values. JSON applies to application errors before streaming. Handle transport errors without assuming JSON.

| Status | Meaning |
| --- | --- |
| 400 / 405 / 415 | VALIDATION_FAILED / METHOD_NOT_ALLOWED / UNSUPPORTED_MEDIA_TYPE |
| 401 / 403 | SESSION_REQUIRED for invalid or expired cookie / REQUEST_FORBIDDEN for CSRF, origin or owner permission |
| 404 | NOT_FOUND for nonmembers, missing resources, unknown or expired invite codes and purged rooms |
| 409 | ROOM_FULL |
| 410 | ROOM_EXPIRED only for a verified retained member of an expired or closed room |
| 429 | RATE_LIMITED with Retry-After in seconds |
| 500 / 503 | INTERNAL_ERROR / TEMPORARILY_UNAVAILABLE. Retry only safe or explicitly deduplicated requests with backoff. |

## Phase 6 history and future Phase 7 files

Send messages via STOMP and read history with the same session cookie as other protected GETs. Example request for the first page is `GET /api/v1/rooms/{roomId}/messages?afterSeq=0&limit=50`. All sequences are strings in JSON. Resume after the last contiguous sequence. History retains the original author even after leave. The following file endpoints and transfer errors 411 and 413 are proposals only.

| Method and path | Request | Success | Specific failures |
| --- | --- | --- | --- |
| GET /rooms/{roomId}/files | File query | 200 FilePage | 400 invalid cursor |
| POST /rooms/{roomId}/files | Upload | 201 File or 200 completed replay | 409 conflict or quota, 413 size, 415 type |
| GET /rooms/{roomId}/files/{fileId}/content | — | 200 binary attachment | 404 unavailable, 503 storage failure before headers |

Messages are published only via [STOMP](websocket-contract.md). There is no anonymous room lookup, public download or server-side QR endpoint.

| Name | Fields |
| --- | --- |
| Message | `messageId:uuid, clientMessageId:uuid, roomId:uuid, seq:seq, author:Member, text:string, createdAt:time` |
| History | `items:Message[], highWaterSeq:seq, hasMore:boolean` |
| File | `fileId:uuid, roomId:uuid, filename:string, sizeBytes:integer, uploader:Member, createdAt:time` |
| FilePage | `items:File[], nextCursor:string or null` |

Use strict JSON types, reject unknown request fields, malformed IDs and duplicate parameters. Reject invalid inputs before side effects. Apply Jakarta Bean Validation plus service-level access and quota checks.

## Pagination and recovery

- History accepts `afterSeq` (exclusive, default `0`), optional `throughSeq` (inclusive, default current lastSeq) and `limit` (default 50, range 1–100). Require `0 <= afterSeq <= throughSeq <= lastSeq`. Sort ascending. Return the chosen ceiling as highWaterSeq. Keep it fixed across pages and advance afterSeq to the final item while hasMore. Start a fresh sync for later arrivals.
- Files accept the same limit bounds and an optional opaque `cursor` encoding room ID and the last creation time and ID. Validate shape and room binding. Order newest first by (createdAt,id), continue strictly below that tuple. Refresh from page one for new files. Cursors never grant access.

## File transfer

Phase 7 will use one Spring Boot API for both private local filesystem storage in development and private S3 storage in deployment. The browser sends and receives bytes through the same origin. Never expose a local path, object key, storage credentials or presigned URL.

Send `application/octet-stream`, exact Content-Length 1–10,000,000, `Idempotency-Key` UUID and `X-File-Name` percent-encoded UTF-8. Use a sized browser Blob so the browser sets length. Reject missing length (411), unsupported encodings (415), invalid or empty names, control characters, path separators, dot paths or names over 255 decoded UTF-8 bytes (400). Enforce actual size independently. Reject projected totals over 100,000,000 bytes with 409 ROOM_STORAGE_FULL.

Scope the key to the membership. Same key identifies the original upload. Reject changed filename or length with 409 KEY_CONFLICT. A completed replay returns original metadata without overwriting bytes, even if a same-length body differs. HELD or RELEASING returns 409 UPLOAD_PENDING. RELEASED returns 409 UPLOAD_FAILED and requires a fresh key. On timeout retry with the original key first.

Download only READY objects scoped to this room. Set safe attachment Content-Disposition, octet-stream, length and nosniff. Abort a revoked or failed stream after headers. Clients discard incomplete bodies. No redirects to S3.
