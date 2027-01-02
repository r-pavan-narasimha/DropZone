# Phase 6 • Real-time chat verification

**Runtime verification — PENDING.** These instructions and acceptance criteria describe the expected behavior. No tests or builds were run during implementation. Use synthetic messages in a dedicated local room. Messages persist in MySQL until a future cleanup phase. Never share a session cookie, CSRF header, invitation or a full WebSocket frame capture.

## Files and dependencies

Paths in the first two groups are relative to `backend/src/main/java/com/dropzone/`.

| Area | New files | Modified files |
| --- | --- | --- |
| Chat transport and data | `config/ChatSocketConfig.java`, `chat/socket/ChatGuard.java`, `chat/socket/ChatConnections.java`, `chat/controller/ChatController.java`, `chat/controller/HistoryController.java`, `chat/dto/ChatApi.java` | `chat/dto/MessageRow.java`, `chat/repository/MessageRepository.java`, `chat/service/MessageTransactions.java` |
| Identity and rooms | `security/SocketIdentity.java`, `membership/dto/MembershipChange.java` | `security/RoomApiSecurity.java`, `security/SessionFilter.java`, `security/RequestLimits.java`, `room/service/RoomService.java`, `room/service/RoomTransactions.java`, `room/dto/RoomApi.java` |
| Logging | — | `backend/src/main/resources/application.yml` |
| Backend tests under backend/src/test/java/com/dropzone | `ChatWire.java`, `chat/ChatGuardTest.java` | `RoomApiIT.java` |
| UI under frontend/src | `components/ChatPanel.tsx`, `components/ChatPanel.test.tsx`, `services/chat.ts`, `types/chat.ts` | `pages/RoomPage.tsx`, `hooks/useRoom.ts`, `services/rooms.ts`, `types/rooms.ts`, `styles.css` |
| Local proxy | — | `frontend/vite.config.ts` |
| Documentation | `docs/phase-6-verification.md` | `README.md` and the architecture, development-plan, deployment-design, security-design, api-contract and websocket-contract Markdown files in docs |

Retain Java 21, Maven Wrapper, Spring Boot Web, WebSocket, Security, JPA, Jackson, MySQL 8.4, Flyway, React, TypeScript, Vite, Axios and STOMP.js. The existing test stack includes JUnit, Mockito, Testcontainers and Vitest with React Testing Library. No additional dependencies or migration scripts are required. The existing RabbitMQ service participates in aggregate health and infrastructure tests. Spring's simple broker handles chat entirely inside the JVM. No cloud credentials are needed.

## Protocol walkthrough

1. Load the authorized room and roster. Bootstrap or resume the anonymous cookie with POST `/api/v1/session`. Use the response token in the STOMP CONNECT header `X-CSRF-TOKEN`. The WebSocket upgrade at `/ws` requires the cookie and exact browser Origin. Each tab receives its own socket identity. Private replies target only the originating socket.
2. Subscribe to `/user/queue/results` and `/topic/rooms/{roomId}/events`. The server binds one membership per socket. First connection is online, final disconnect offline. Joining and leaving change the actual roster. GET `/api/v1/rooms/{roomId}/participants` returns items plus onlineMembershipIds and snapshotAt.
3. SEND to `/app/rooms/{roomId}/messages` with a fresh clientMessageId UUID and text. Never supply the author. Server transactions lock the room, recheck membership and the UTC deadline, and allocate the next sequence. Only a committed new insert gets MESSAGE_CREATED. A matching retry gets the original ID and sequence in MESSAGE_ACCEPTED. Changed content with the same key is rejected. The browser renders plain text.
4. GET `/api/v1/rooms/{roomId}/messages?afterSeq=0&limit=50` reads a cookie-authorized history page. Use the returned highWaterSeq as throughSeq and the last received contiguous seq as afterSeq until hasMore is false. Limit defaults to 50 and may range from 1 to 100. Sequences are decimal strings. Live events merge by sequence. On reconnect the UI rechecks membership, obtains a fresh CSRF token, subscribes and fills gaps. Reconciliation also runs on visibility regain and every 30 seconds.
5. The server rechecks protected outbound deliveries. A connection may remain open while unauthorized deliveries are dropped. Room polling, revocation responses and the server-based countdown remove the view. Files remain unavailable. See [REST](api-contract.md) and [STOMP](websocket-contract.md) for field definitions.

## Windows 11 execution

Use your existing root .env and the working Phases 1–5 setup. If starting fresh, first follow [README](../README.md#first-run). Use a test environment. Each PowerShell window has separate environment variables. The example uses the previously selected free port 18191. Change both backend and frontend SERVER_PORT and the direct health URL together if needed. Stop any previous DropZone JVM and Vite server first so they pick up the new code.

### Terminal 1 • Docker Desktop running with Linux containers

~~~powershell
Set-Location D:\DropZone
docker compose --env-file .env -f infrastructure/compose.yaml up -d --wait --wait-timeout 180
docker compose --env-file .env -f infrastructure/compose.yaml ps
~~~

### Terminal 2 • IntelliJ PowerShell

~~~powershell
Set-Location D:\DropZone\backend
java -version
.\mvnw.cmd -v
.\mvnw.cmd -B -ntp -Pintegration verify
~~~

Stop and inspect failures before starting the server. The integration profile runs the unit suite plus MySQL and RabbitMQ Testcontainers. The timeline changes in expiry fixtures apply only to an isolated container. Look for executed tests in target/surefire-reports and target/failsafe-reports. For the new Java cases alone use the following alternative.

~~~powershell
.\mvnw.cmd -B -ntp -Pintegration "-Dtest=ChatGuardTest" "-Dit.test=RoomApiIT" verify
~~~

Start the backend and keep it running.

~~~powershell
$env:SERVER_PORT = '18191'
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
~~~

### Terminal 3 • VS Code PowerShell

Use Node 24 LTS. The existing installed modules can be reused. If missing, follow the locked install step in the README.

~~~powershell
Set-Location D:\DropZone\frontend
node --version
npm.cmd --version
$env:SERVER_PORT = '18191'
npm.cmd run lint
npm.cmd run format:check
.\node_modules\.bin\tsc.cmd --noEmit
npm.cmd test
npm.cmd run build
npm.cmd run dev
~~~

Once both servers are running, use terminal 1.

~~~powershell
Invoke-RestMethod http://127.0.0.1:18191/api/v1/health -Headers @{Accept='application/json'}
Invoke-RestMethod http://127.0.0.1:5173/api/v1/health -Headers @{Accept='application/json'}
~~~

Expect UP with the full stack. Health alone does not verify a STOMP connection.

## Two-browser acceptance record

Use a regular window for A and an InPrivate or incognito window for B. A second tab in A's window shares the same session. Use another browser profile for C. Open [DropZone](http://127.0.0.1:5173/) and F12 → Network → WS. Keep browser captures private.

| ID | Steps | Expected result | Status |
| --- | --- | --- | --- |
| RT01 | Run the suites and production build above. Inspect actual report counts and skips. | Java unit and integration tests, TypeScript, lint, formatting, React tests and build succeed. | PENDING |
| RT02 | A creates a 15-minute room. B joins with the invitation. | Two distinct identities, join notice, both online. Each /ws upgrade returns 101 and STOMP reports CONNECTED. | PENDING |
| RT03 | Send A to B and B to A. Include literal HTML-like text, a supplementary character and a multiline message using Shift+Enter. Refresh both. | Correct anonymous authors and local timestamps. No HTML execution. Each committed message appears once in sequence order across reload. | PENDING |
| RT04 | Enter whitespace alone, 2,000 code points and 2,001. Inspect the Java boundary cases. | Only the nonblank in-limit message succeeds. Server rejects invalid messages even without browser validation. | PENDING |
| RT05 | With two messages, open the history path on port 5173 in A's browser using the actual UUID and limit=1. Fetch the second page. Try limit=101. | First page has one item and hasMore true. Next page advances. Invalid limit gives 400. | PENDING |
| RT06 | Close B's room tab while keeping the private window open on another page. A sends two messages. Open the saved room address in B. Also interrupt B's network and restore it, or restart Spring while both tabs remain open. | Same membership, recovered history, automatic reconnection after transport loss, no duplicates. The room remains valid during the test. | PENDING |
| RT07 | Duplicate A's tab, close the duplicate, then leave as B. | Still two seats and A remains online after closing one tab. B's explicit departure produces a leave notice, frees one seat and denies further access. | PENDING |
| RT08 | C opens the room UUID without joining. Review RoomApiIT tests for wrong Origin, cookie, CSRF, cross-room subscribe and SEND. | Missing session gets 401 on protected reads. Unrelated session gets 404. No unauthorized delivery or inserts. | PENDING |
| RT09 | Review identical retries and changed-content conflicts in RoomApiIT. | Same ID and sequence on identical replay. KEY_CONFLICT on changed content. No second insert. | PENDING |
| RT10 | Repeat with a one-minute room and with early owner closure. Reopen history as a previous active member after the deadline. | Expired view and 410 for that member. No further messages accepted or delivered. Retained rows are expected before Phase 8. | PENDING |
| RT11 | Check invitation copy, QR, countdown, themes, small-screen layout, Files and storage. | Existing room functions remain usable. File operations stay disabled. | PENDING |

## Troubleshooting

| Symptom | Check |
| --- | --- |
| /ws gives 404, HTML or connection refused | Restart both processes from source, check port agreement and use Vite on 5173. Verify /ws upgrade forwarding. An older packaged JAR lacks the endpoint. |
| Upgrade 401 or 403 | Use 127.0.0.1 consistently, verify the dev profile and HttpOnly cookie and check the exact Origin. Never put the credential in a WebSocket URL. |
| STOMP ERROR immediately | Reopen the authorized room to refresh CSRF after a restart. Confirm one results subscription, one room subscription and the exact destination. At most five sockets per session. |
| Waiting or reconnecting | Check Network for a real CONNECTED frame, then history status. Verify membership, deadline, database and rate limits. A 429 requires backoff. RabbitMQ availability can affect health separately. |
| Delivery unconfirmed | Wait for catch-up, then retry unchanged in the same mounted chat to reuse the client UUID. Editing creates a new logical message. Reload discards drafts and unconfirmed IDs. Check history first. |
| Missing or stale presence | Verify that tabs really use different cookie contexts. A disconnected participant retains a seat. Wait for heartbeat detection and a roster refresh. |
| Slow history or repeated reads | History is paginated on the wire but the browser retains the room timeline in memory. This single-instance prototype also validates each recipient against MySQL. Measure with ten members before claiming latency targets. |

After verification stop Vite and Spring with Ctrl+C. If you started the local Compose services solely for this run, use the existing [stop instructions](../README.md#stop-and-resume). Preserve data volumes.
