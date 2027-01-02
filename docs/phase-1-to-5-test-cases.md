# DropZone acceptance record • Phases 1–5

Use the [manual guide](phase-1-to-5-manual-testing.md) and [troubleshooting notes](troubleshooting-local.md). This is a blank QA record. Make a private working copy. No results have been supplied.

| Run detail | Enter locally |
|---|---|
| Date, tester and revision | — |
| Windows, JDK, Maven, Node, npm and browser versions | — |
| MySQL, Docker and RabbitMQ versions or reduced scope | — |
| QA schema, API port and UI origin | — |
| Sanitized evidence and defect references | — |
| Phase 6 decision and reviewer | Pending |

## How to decide

This is a proposed QA gate. Every **Yes** must be PASS before recommending Phase 6. In particular require independent-session isolation, write protection, server expiry, the final-seat race, full health including broker, migrations, successful builds and executed test suites. A reduced run cannot complete the full gate. Any unexpected unauthorized access, credential leak, overcapacity or modification of existing data blocks progression. Future features are excluded. Disabled controls must accurately report availability.

Use only PASS, FAIL or NOT TESTED. Leave unexecuted, blocked or inconclusive cases NOT TESTED with the reason in Actual result. For each executed row record observed status, key counts, UTC time and sanitized evidence. A negative case passes only if the predicted rejection occurs without unintended writes. A failure in a No row is a follow-up unless it reveals a blocking defect. S06 is optional to wait out manually only when D08 passes. Never mark S06 passed from integration evidence alone.

## Setup and backend

| Test case ID | Feature | Prerequisites | Testing steps | Expected result | Actual result | Status | Blocks Phase 6? |
|---|---|---|---|---|---|---|---|
| A01 | Tools | Windows PowerShell | Run section 2 version checks | JDK and wrapper use Java 21, Node and npm compatible | — | NOT TESTED | Yes |
| A02 | QA isolation | Unused target and ports | Choose A or B and inspect database, user and grants | Correct empty schema before migration, unrelated data untouched | — | NOT TESTED | Yes |
| A03 | Full dependencies | Compose or equivalent | Check MySQL and broker health with indicators enabled | Both services healthy, loopback bindings | — | NOT TESTED | Yes |
| A04 | Unit suite | JDK 21 | Resolve, compile and run wrapper test | BUILD SUCCESS and unit reports with no failures | — | NOT TESTED | Yes |
| A05 | Container integration | Running Docker | Run -Pintegration verify and inspect all three IT reports | Success with migrations, rollback, broker failure and room tests executed | — | NOT TESTED | Yes |
| A06 | Boot | Terminal A configured | Start dev profile and check terminal | Expected profile, API port, no startup exception | — | NOT TESTED | Yes |
| A07 | Schema and indexes | A06 | Run Q1 | V1 and V2 successful, seven domain tables, expected unique and foreign keys | — | NOT TESTED | Yes |
| A08 | Integration isolation | A05 and QA client | Compare container test configuration to QA target and inspect QA before manual writes | No integration fixtures or test-only migration in QA | — | NOT TESTED | Yes |

## Postman

Use the request key, full URLs and schemas in guide section 6. The paths below are relative to the environment baseUrl. Run each ID individually. Pause for SQL at the corresponding stages and perform U15 while the capacity room is open. S06 may be deferred to the next day. For P05/P06 the combined result is mandatory even if individual status assertions pass.

| Test case ID | Feature | Prerequisites | Testing steps | Expected result | Actual result | Status | Blocks Phase 6? |
|---|---|---|---|---|---|---|---|
| H01 | Health | Full stack | Send H01 GET health | 200 Health. No change | — | NOT TESTED | Yes |
| H02 | Denied health write | Section 6 order, no cookie | Send H02 POST health | 403 Denied. No change | — | NOT TESTED | Yes |
| S01 | New owner session | Blank local A slot | Send S01 POST session {} | 201 Session. Insert session A | — | NOT TESTED | Yes |
| S02 | Resume A | Section 6 order, A | Send S02 POST session {} | 200 Session. Same session and deadline | — | NOT TESTED | Yes |
| S03 | Missing bootstrap header | Section 6 order, no cookie | Send S03 POST session {} | 403 REQUEST_FORBIDDEN. None | — | NOT TESTED | Yes |
| S04 | New guest session | Section 6 order, newB | Send S04 POST session {} | 201 Session. Insert session B | — | NOT TESTED | Yes |
| S05 | New unrelated session | Section 6 order, newC | Send S05 POST session {} | 201 Session. Insert session C | — | NOT TESTED | Yes |
| C01 | A creates main room | Section 6 order, A | Send C01 POST rooms {} | 201 Room. 60 min, creator A, one seat | — | NOT TESTED | Yes |
| R01 | Owner reads main room | Section 6 order, A | Send R01 GET rooms/{{roomId}} | 200 Room. Read only | — | NOT TESTED | Yes |
| R02 | Creator membership | Section 6 order, A | Send R02 GET rooms/{{roomId}}/membership | 200 Member. Read only, owner true | — | NOT TESTED | Yes |
| R03 | Creator occupies seat one | Section 6 order, A | Send R03 GET rooms/{{roomId}}/participants | 200 Participants. One member | — | NOT TESTED | Yes |
| X01 | No cookie | Section 6 order, no cookie | Send X01 GET rooms/{{roomId}} | 401 SESSION_REQUIRED. None | — | NOT TESTED | Yes |
| X02 | Invalid cookie | Section 6 order, bad | Send X02 GET rooms/{{roomId}} | 401 SESSION_REQUIRED. None | — | NOT TESTED | Yes |
| X03 | Unrelated C reads A room | Section 6 order, C | Send X03 GET rooms/{{roomId}} | 404 NOT_FOUND. None | — | NOT TESTED | Yes |
| X04 | Unrelated roster | Section 6 order, C | Send X04 GET rooms/{{roomId}}/participants | 404 NOT_FOUND. None | — | NOT TESTED | Yes |
| X05 | Unrelated membership | Section 6 order, C | Send X05 GET rooms/{{roomId}}/membership | 404 NOT_FOUND. None | — | NOT TESTED | Yes |
| X06 | Missing CSRF | Section 6 order, A | Send X06 POST rooms {} | 403 REQUEST_FORBIDDEN. None | — | NOT TESTED | Yes |
| X07 | Wrong origin | Section 6 order, A | Send X07 POST rooms {} | 403 REQUEST_FORBIDDEN. None | — | NOT TESTED | Yes |
| X08 | CSRF from B | Section 6 order, A | Send X08 POST rooms {} | 403 REQUEST_FORBIDDEN. None | — | NOT TESTED | Yes |
| X09 | Query rejected | Section 6 order, A | Send X09 GET rooms/{{roomId}}?extra=1 | 400 VALIDATION_FAILED. None | — | NOT TESTED | Yes |
| J01 | B joins lowercase | Section 6 order, B | Send J01 POST rooms/join {"code":"{{lowerCode}}"} | 200 Room. Second seat B, owner false | — | NOT TESTED | Yes |
| J02 | B rejoins uppercase | Section 6 order, B | Send J02 POST rooms/join {"code":"{{code}}"} | 200 Room. Same B membership, two seats | — | NOT TESTED | Yes |
| R04 | Guest room info | Section 6 order, B | Send R04 GET rooms/{{roomId}} | 200 Room. Read only | — | NOT TESTED | Yes |
| R05 | Guest membership | Section 6 order, B | Send R05 GET rooms/{{roomId}}/membership | 200 Member. Read only, owner false | — | NOT TESTED | Yes |
| R06 | Two participants | Section 6 order, A | Send R06 GET rooms/{{roomId}}/participants | 200 Participants. Two distinct names and IDs | — | NOT TESTED | Yes |
| J03 | Invalid characters | Section 6 order, C | Send J03 POST rooms/join {"code":"A1B2C"} | 400 VALIDATION_FAILED. None | — | NOT TESTED | Yes |
| J04 | Unknown code checked in SQL | Q2 verifies unused code | Send J04 POST rooms/join {"code":"{{unknownCode}}"} | 404 NOT_FOUND. None | — | NOT TESTED | Yes |
| C02 | C creates separate room | Section 6 order, C | Send C02 POST rooms {"lifetimeMinutes":15} | 201 Room. 15 min, creator C | — | NOT TESTED | Yes |
| X10 | A cannot read C room | Section 6 order, A | Send X10 GET rooms/{{otherId}} | 404 NOT_FOUND. None | — | NOT TESTED | Yes |
| C03 | Above maximum | Section 6 order, C | Send C03 POST rooms {"lifetimeMinutes":1441} | 400 VALIDATION_FAILED. None | — | NOT TESTED | Yes |
| C04 | Zero minutes | Section 6 order, C | Send C04 POST rooms {"lifetimeMinutes":0} | 400 VALIDATION_FAILED. None | — | NOT TESTED | Yes |
| C05 | Fraction | Section 6 order, C | Send C05 POST rooms {"lifetimeMinutes":1.5} | 400 VALIDATION_FAILED. None | — | NOT TESTED | Yes |
| C06 | Unexpected property | Section 6 order, C | Send C06 POST rooms {"owner":true} | 400 VALIDATION_FAILED. None | — | NOT TESTED | Yes |
| C07 | Maximum accepted | Section 6 order, B | Send C07 POST rooms {"lifetimeMinutes":1440} | 201 Room. 24 hours, creator B | — | NOT TESTED | Yes |
| M01 | Guest cannot close | Section 6 order, B | Send M01 POST rooms/{{roomId}}/close | 403 REQUEST_FORBIDDEN. None | — | NOT TESTED | Yes |
| M02 | Unrelated leave | Section 6 order, C | Send M02 DELETE rooms/{{roomId}}/membership | 404 NOT_FOUND. None | — | NOT TESTED | Yes |
| M03 | Guest leaves | Section 6 order, B | Send M03 DELETE rooms/{{roomId}}/membership | 204 Empty. B LEFT with left_at, A remains | — | NOT TESTED | Yes |
| M04 | Repeat leave | Section 6 order, B | Send M04 DELETE rooms/{{roomId}}/membership | 404 NOT_FOUND. None | — | NOT TESTED | Yes |
| M05 | Former guest denied | Section 6 order, B | Send M05 GET rooms/{{roomId}} | 404 NOT_FOUND. None | — | NOT TESTED | Yes |
| M06 | Owner closes main room | Section 6 order, A | Send M06 POST rooms/{{roomId}}/close | 204 Empty. EXPIRED and one pending event | — | NOT TESTED | Yes |
| M07 | Repeat close | Section 6 order, A | Send M07 POST rooms/{{roomId}}/close | 410 ROOM_EXPIRED. No second event | — | NOT TESTED | Yes |
| M08 | Closed invitation | Section 6 order, B | Send M08 POST rooms/join {"code":"{{code}}"} | 404 NOT_FOUND. None | — | NOT TESTED | Yes |
| T01 | A creates short room | Section 6 order, A | Send T01 POST rooms {"lifetimeMinutes":1} | 201 Room. One minute, creator A | — | NOT TESTED | Yes |
| T02 | After deadline member read | T01 past deadline | Send T02 GET rooms/{{shortId}} | 410 ROOM_EXPIRED. None | — | NOT TESTED | Yes |
| T03 | Expired invitation | Section 6 order, C | Send T03 POST rooms/join {"code":"{{shortCode}}"} | 404 NOT_FOUND. None | — | NOT TESTED | Yes |
| T04 | Expired roster | Section 6 order, A | Send T04 GET rooms/{{shortId}}/participants | 410 ROOM_EXPIRED. None | — | NOT TESTED | Yes |
| T05 | Expired membership | Section 6 order, A | Send T05 GET rooms/{{shortId}}/membership | 410 ROOM_EXPIRED. None | — | NOT TESTED | Yes |
| T06 | Expired leave | Section 6 order, A | Send T06 DELETE rooms/{{shortId}}/membership | 410 ROOM_EXPIRED. None | — | NOT TESTED | Yes |
| P01 | A creates capacity room | Section 6 order, A | Send P01 POST rooms {} | 201 Room. One seat in new room | — | NOT TESTED | Yes |
| P02 | Fresh seat session | P01, repeat with P03 eight times | Send P02 POST session {} | 201 Session. Insert independent session | — | NOT TESTED | Yes |
| P03 | Fill one seat | Fresh P02 each time | Send P03 POST rooms/join {"code":"{{seatCode}}"} | 200 Room. Add one seat, repeat pair eight times | — | NOT TESTED | Yes |
| P04 | Nine before race | Section 6 order, A | Send P04 GET rooms/{{seatId}}/participants | 200 Participants. Nine active seats | — | NOT TESTED | Yes |
| P05 | B competes | P04 confirmed nine | Send P05 POST rooms/join {"code":"{{seatCode}}"} | 200/409 Room or ROOM_FULL. Only winner adds seat ten | — | NOT TESTED | Yes |
| P06 | C competes | P04 confirmed nine | Send P06 POST rooms/join {"code":"{{seatCode}}"} | 200/409 Room or ROOM_FULL. Only winner adds seat ten | — | NOT TESTED | Yes |
| P07 | Capacity audit | Both contenders completed | Send P07 GET rooms/{{seatId}}/participants | 200 Participants. Exactly ten | — | NOT TESTED | Yes |
| P08 | Fresh eleventh candidate | Section 6 order, newSeat | Send P08 POST session {} | 201 Session. Insert independent session | — | NOT TESTED | Yes |
| P09 | Full room | Section 6 order, Seat | Send P09 POST rooms/join {"code":"{{seatCode}}"} | 409 ROOM_FULL. No membership | — | NOT TESTED | Yes |
| P10 | Owner rejoins full room | Section 6 order, A | Send P10 POST rooms/join {"code":"{{seatCode}}"} | 200 Room. Same owner and ten seats | — | NOT TESTED | Yes |
| S06 | Stale session after 24 hours | A past session deadline | Send S06 GET rooms/{{roomId}} | 401 SESSION_REQUIRED. None | — | NOT TESTED | No* |

## Data, negative controls and browser

Record D checks alongside their dependent tests. U IDs refer to section 8. For V01 the existing integration test provides isolated evidence without interrupting local services.

| Test case ID | Feature | Prerequisites | Testing steps | Expected result | Actual result | Status | Blocks Phase 6? |
|---|---|---|---|---|---|---|---|
| D01 | Room invariants | C01 C02 C07 T01 | Run Q2 on all four rooms | Five uppercase letters, correct seconds, zero bytes, 100000000 limit, capacity ten | — | NOT TESTED | Yes |
| D02 | Digest and renewal | S01 S02 J01 | Compare Q4 and Q3 before and after | 32-byte hashes, resume preserves identity, admission renews | — | NOT TESTED | Yes |
| D03 | Seat history | R03 R06 J02 M03 | Compare Q3 at each checkpoint | One then two then two then one, LEFT timestamp set | — | NOT TESTED | Yes |
| D04 | Early closure | M06 M07 | Compare Q2 and Q5 before and after | EXPIRED, scheduled deadline preserved, exactly one pending event | — | NOT TESTED | Yes |
| D05 | Deadline independent of cleanup | T01–T06 | Compare UTC, Q2 and HTTP results | Server denies access even with retained rows | — | NOT TESTED | Yes |
| D06 | Race safety | P04–P10 and A05 | Compare both results, repeat P07, inspect Q3 and race IT reports | One 200 and one 409, ten distinct sessions, no duplicate or excess | — | NOT TESTED | Yes |
| D07 | Deferred features | Browser QA room | Run Q5 after trying Chat and Files | No message, file or reservation rows | — | NOT TESTED | Yes |
| D08 | Expired session integration | RoomApiIT | Inspect ownerCannotRegainPrivilegesByRejoiningAndExpiredSessionsAreRejected result | Executed successfully including session expiry | — | NOT TESTED | Yes |
| N01 | Strict body | Valid session, available budget | Try null and quoted number using section 6 | 400 VALIDATION_FAILED, no new rooms | — | NOT TESTED | Yes |
| N02 | Media type | Valid write headers | Send text/plain create body | 415 UNSUPPORTED_MEDIA_TYPE | — | NOT TESTED | Yes |
| N03 | Origin required | Valid session and CSRF | Omit Origin on create | 403 REQUEST_FORBIDDEN | — | NOT TESTED | Yes |
| N04 | Malformed path | Valid session | Replace room UUID with bad | 400 VALIDATION_FAILED | — | NOT TESTED | Yes |
| N05 | Throttling | Fresh session and free IP budget | Send six invalid joins quickly per section 6 | 429 RATE_LIMITED with Retry-After, no membership | — | NOT TESTED | Yes |
| F01 | Frontend dependencies | Node and npm | Run npm.cmd ci from frontend | Locked installation succeeds | — | NOT TESTED | Yes |
| F02 | Static checks | F01 | Run lint, format:check and tsc --noEmit | No errors or warnings | — | NOT TESTED | Yes |
| F03 | Component tests | F01 | Run npm.cmd test and inspect both suites | Executed without failures | — | NOT TESTED | Yes |
| F04 | Production build | F01 | Run npm.cmd run build | TypeScript and Vite succeed, dist generated | — | NOT TESTED | Yes |
| F05 | Proxy and health UI | A06 and F01 | Start Vite, compare direct and proxied health and retry /status | Matching UP and successful UI connection on full setup | — | NOT TESTED | Yes |
| U01 | Landing and help | F05 | Open home, help, Escape and both action links | Correct brand, no login, limits visible, correct navigation | — | NOT TESTED | Yes |
| U02 | Themes and fallback | U01 | Switch themes, refresh and open unknown and malformed room paths | Theme retained with storage enabled and fallback rendered | — | NOT TESTED | Yes |
| U03 | Create validation | A browser | Inspect presets and try 0, 1.5, 1441 | Clear error without creating a room | — | NOT TESTED | Yes |
| U04 | Create success | U03 | Choose 15 minutes and submit once, inspect network and cookie | 201 room, correct deadline, random owner, one seat, HttpOnly | — | NOT TESTED | Yes |
| U05 | Invitation | U04 | Copy, compare link to code, inspect QR and open link | Matching URL, local QR, prefilled form, no auto-join | — | NOT TESTED | Yes |
| U06 | Unauthorized browser | Fresh C | Open A URL before and after C creates another room | 401 then 404 in Network, no room details | — | NOT TESTED | Yes |
| U07 | Join errors | B outside A room | Try short, nonletter and verified unknown code | Local validation then unavailable code message | — | NOT TESTED | Yes |
| U08 | Lowercase join | A room active | B follows invitation and submits lowercase code | 200, distinct guest, same room, no close action | — | NOT TESTED | Yes |
| U09 | Participant polling | U08 | Inspect both pages after eight seconds and compare Q3 | Two matching participants and distinct self fields | — | NOT TESTED | Yes |
| U10 | Session persistence | U09 | Refresh both clients twice, inspect requests and Q3 | Membership IDs stable, still two active rows | — | NOT TESTED | Yes |
| U11 | Storage and unavailable controls | U09 | Compare byte counters and switch Chat and Files | Decimal MB, disabled controls, no false success or transfer | — | NOT TESTED | Yes |
| U12 | Connection recovery | U09 | Take B offline until error then reconnect and retry | Failure visible, authorized view restored | — | NOT TESTED | Yes |
| U13 | Leave and closure | U12 | Cancel then confirm guest leave, rejoin, owner cancels then confirms close | Guest removed then new identity, access revoked for both on close | — | NOT TESTED | Yes |
| U14 | Natural expiry | New one-minute room | Observe timer, revisit direct URL after deadline, try code as guest | Expired view, 410 member, masked 404 join | — | NOT TESTED | Yes |
| U15 | Full-room feedback | P07 while active | Attempt browser join as an outsider | 409, clear full message, ten seats retained | — | NOT TESTED | Yes |
| U16 | Responsive access | Home, forms and active room | Check section 8 viewports, zoom, Tab and Escape | Readable controls, no clipping, usable dialogs and focus | — | NOT TESTED | Yes |
| U17 | Create offline | Create form | Disconnect before submit and reconnect afterward | Visible failure, no false success | — | NOT TESTED | Yes |
| U18 | Creator departure | Separate room with two members | Creator leaves and rejoins while guest remains | New non-owner membership, no ownership transfer | — | NOT TESTED | Yes |
| U19 | QR decoding | U05 and offline reader | Decode QR offline and compare exact text | Exact invitation URL including fragment | — | NOT TESTED | No |
| U20 | Clipboard fallback | Clipboard permissions can be blocked | Deny clipboard write and use copy action | Manual copy field contains invitation URL | — | NOT TESTED | No |
| V01 | Health degradation | InfrastructureIT and optionally dedicated broker | Review broker-loss test and optional troubleshooting exercise | 503 DOWN with broker check enabled, recovery after restoration | — | NOT TESTED | Yes |
| V02 | Evidence review | All applicable results | Review notes, logs and reports for unexpected leaks | No secret values or private content in shared evidence | — | NOT TESTED | Yes |
