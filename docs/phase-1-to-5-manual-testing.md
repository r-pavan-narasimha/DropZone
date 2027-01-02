# DropZone manual QA • Phases 1–5

Windows 11 • PowerShell • IntelliJ IDEA • VS Code • Postman Desktop

Start with [the blank results sheet](phase-1-to-5-test-cases.md). Use [local troubleshooting](troubleshooting-local.md) at the first unexpected result. These are instructions and expectations only. No commands, services, SQL or tests were run to prepare this guide. Do not use production data. Creating sessions and rooms, leaving and closing all write data. Use a fresh isolated QA target throughout.

## 1. Know what you are testing

| Area | Implemented and observable |
|---|---|
| Planning and build | AGENTS.md and docs define the target. The current phase numbering follows the README and development-plan update. The original roadmap and future contracts describe additional work. Backend is one Spring Boot application under com.dropzone. |
| Backend | Java 21, Maven Wrapper 3.9.16, Boot 3.5.16, Web MVC, Security, Validation, Actuator, JPA/Hibernate, MySQL Connector/J and Flyway core/MySQL 11.20.3. Controllers expose eight session and room operations plus public Actuator health. See section 6. |
| Persistence | V1 creates rooms, sessions, memberships, messages, files, storage_reservations and event_outbox. V2 adds creator tracking. Flyway keeps flyway_schema_history. Internal transaction helpers cover messages, storage and expiry. No HTTP test should manufacture those rows. |
| Frontend | React 19, TypeScript 5.9, Vite 8, Tailwind 4, React Router 7, Axios, qrcode.react and local Fontsource fonts. Routes are /, /create, /join, /rooms/:id, /expired, /status and a catch-all. The URL uses a room UUID. |
| Tests | Spring Boot Test, JUnit Jupiter, Mockito, Testcontainers MySQL and RabbitMQ, Maven Surefire and Failsafe. React Testing Library, Vitest, jsdom, ESLint and Prettier. Exact dependencies are in backend/pom.xml, frontend/package.json and package-lock.json. |
| Future scope | WebSocket, STOMP.js, AMQP and AWS SDK v2 S3 dependencies exist. No usable chat, message history, online presence, upload or download endpoints, S3 setup, automatic expiry scanner, outbox delivery or purge worker for this run. No cloud account, special hardware, Nginx, camera or AWS keys required. |

**Access and deletion differ.** Room access ends at the UTC deadline even if state still reads ACTIVE. Early closure changes state and writes an outbox record. Do not expect timed deletion or code recycling. The unique code remains occupied while the room row exists. Test with synthetic data only.

## 2. Verify prerequisites and reserve ports

Open PowerShell. Commands in this guide are for you to run one block at a time. A new terminal needs its own environment settings. If a command fails, stop that step and record its output without credentials.

~~~powershell
Set-Location D:\DropZone
java -version
javac -version
$env:JAVA_HOME
Push-Location .\backend
.\mvnw.cmd -v
Pop-Location
node --version
npm.cmd --version
git --version
Get-Command mvn,mysql,docker -ErrorAction SilentlyContinue
if (Get-Command mvn -ErrorAction SilentlyContinue) { mvn -v }
if (Get-Command mysql -ErrorAction SilentlyContinue) { mysql --version }
if (Get-Command docker -ErrorAction SilentlyContinue) {
    docker --version
    docker compose version
    docker info --format '{{.ServerVersion}}'
}
Get-NetTCPConnection -State Listen -LocalPort 5173,18080,18191,13306,15673,3306,5672 -ErrorAction SilentlyContinue |
    Select-Object LocalAddress,LocalPort,OwningProcess
~~~

- Require a **JDK 21** including javac and Java 21 reported by the wrapper. Its first call downloads Maven. Global Maven is optional. If the wrapper cannot find its directory, run it from backend as below.
- Use Node 24 LTS with npm for the UI. The package engine declares Node >=22.13.0. Use npm.cmd in PowerShell. Git is useful for source control, optional to run a downloaded tree. Editors are optional. Postman Desktop is needed for the supplied manual collection.
- Require one MySQL server, preferably 8.4. The native client is optional with Compose. Docker Desktop with Linux containers and Compose v2 is the recommended full path. Docker Engine is also needed for integration tests even if using native MySQL. A client version alone does not confirm a running daemon. Open Docker Desktop and wait for the engine if needed.
- Check listeners before choosing ports. The normal dev API is 18080. If occupied, use 18191 consistently in backend, frontend, health calls and Postman. Keep 5173 free. The example Compose ports 13306 and 15673 are intentionally different from repository defaults 3306 and 5672. Choose unused ports. Do not stop unrelated processes.

## 3. Choose exactly one database path

### A. Recommended full setup with Docker Compose

Run from the repository root. The existing infrastructure/compose.yaml starts **only** MySQL 8.4 and RabbitMQ 4.2. Loopback port mappings protect local services. QA uses a separate Compose project and separate named volumes. First check the proposed project name.

~~~powershell
Set-Location D:\DropZone
docker compose ls -a
docker volume ls --filter name=dropzoneqa
if (-not (Test-Path -LiteralPath .env)) { .\scripts\Initialize-Local.ps1 }
~~~

If dropzoneqa already exists, substitute another unused project name everywhere before proceeding. The script creates root .env from .env.example with independent random passwords and refuses overwrite. If blocked, **only when .env is absent**, copy .env.example to .env and fill the three blank password fields privately. Never print or share .env. Use existing local credentials only if suitable for QA. The example shows variable names and illustrative values, not usable passwords.

~~~dotenv
MYSQL_DATABASE=dropzone
MYSQL_USER=dropzone
MYSQL_PASSWORD=REPLACE_WITH_RANDOM_HEX_1
MYSQL_ROOT_PASSWORD=REPLACE_WITH_RANDOM_HEX_2
MYSQL_PORT=3306
RABBITMQ_DEFAULT_USER=dropzone
RABBITMQ_DEFAULT_PASS=REPLACE_WITH_RANDOM_HEX_3
RABBITMQ_PORT=5672
~~~

In **terminal A**, override ports and database for this PowerShell process only. Use this same terminal to start Spring later. Ensure there are no stale exported MYSQL_USER, MYSQL_PASSWORD, RABBITMQ_DEFAULT_USER or RABBITMQ_DEFAULT_PASS overrides. Compose prefers exported variables. Use a clean terminal if uncertain.

~~~powershell
$env:MYSQL_DATABASE = 'dropzone_qa'
$env:MYSQL_PORT = '13306'
$env:RABBITMQ_PORT = '15673'
$env:SERVER_PORT = '18080'
docker compose -p dropzoneqa --env-file .env -f infrastructure/compose.yaml config --quiet
docker compose -p dropzoneqa --env-file .env -f infrastructure/compose.yaml up -d --wait --wait-timeout 180
docker compose -p dropzoneqa --env-file .env -f infrastructure/compose.yaml ps
docker compose -p dropzoneqa --env-file .env -f infrastructure/compose.yaml exec mysql mysql --version
docker compose -p dropzoneqa --env-file .env -f infrastructure/compose.yaml exec mysql mysql -u dropzone -p dropzone_qa
~~~

Replace dropzone in the last command with MYSQL_USER if different. Type MYSQL_PASSWORD at the prompt. On first start with empty volumes the image creates MYSQL_DATABASE and MYSQL_USER and grants that user privileges on that schema. The application never needs root. If reusing a volume, changed initialization variables do not rotate passwords or create another database. Both services should be healthy. At the mysql prompt check the target.

~~~sql
SELECT DATABASE(), CURRENT_USER(), VERSION(), UTC_TIMESTAMP(6);
SHOW GRANTS FOR CURRENT_USER;
SHOW TABLES;
~~~

Expect dropzone_qa and an empty database before first launch. If there are unexpected records, stop and choose a fresh project. Type **exit** to return to PowerShell. For later SQL use a separate root-directory terminal with the same three MYSQL_DATABASE, MYSQL_PORT and RABBITMQ_PORT overrides and the same exec command. The inner MySQL port is always 3306.

### B. Alternative native MySQL on Windows

Skip A entirely. Use a local MySQL 8.4 installation with the mysql client on PATH and an administrator account. Use a dedicated, previously unused schema and user. If either exists, choose new names throughout. Do not change existing users, grants or records.

~~~powershell
Set-Location D:\DropZone
Get-Service -Name '*mysql*'
# Substitute the exact installed service name if it differs. Start only if stopped.
Start-Service -Name MySQL84
mysql -h 127.0.0.1 -P 3306 -u root -p
~~~

Starting a Windows service may require an administrator PowerShell. At the mysql prompt, inspect first.

~~~sql
SHOW DATABASES LIKE 'dropzoneqa';
SELECT User,Host FROM mysql.user WHERE User='dz_qa';
~~~

Only if both are absent, execute this **one-time provisioning** on the new target. Substitute a unique private hexadecimal password before use. These are the only SQL setup writes in this guide. The account needs DDL for Flyway and DML for JPA, scoped to its QA schema.

~~~sql
CREATE DATABASE dropzoneqa CHARACTER SET utf8mb4;
CREATE USER 'dz_qa'@'127.0.0.1' IDENTIFIED BY 'REPLACE_WITH_PRIVATE_RANDOM_HEX';
GRANT ALL PRIVILEGES ON `dropzoneqa`.* TO 'dz_qa'@'127.0.0.1';
SHOW GRANTS FOR 'dz_qa'@'127.0.0.1';
~~~

Type **exit**. Verify access before starting Java.

~~~powershell
mysql --protocol=TCP -h 127.0.0.1 -P 3306 -u dz_qa -p dropzoneqa
~~~

Run the three read-only checks from A, then exit. In terminal A set process variables. This avoids editing a previously configured .env. Do not use a real password as a shell argument.

~~~powershell
$env:MYSQL_DATABASE = 'dropzoneqa'
$env:MYSQL_USER = 'dz_qa'
$env:MYSQL_PASSWORD = (Get-Credential -UserName dz_qa -Message 'Enter the new QA MySQL password').GetNetworkCredential().Password
$env:MYSQL_PORT = '3306'
$env:SERVER_PORT = '18080'
$env:RABBITMQ_PORT = '5672'
$env:RABBITMQ_DEFAULT_USER = 'unused'
$env:RABBITMQ_DEFAULT_PASS = 'unused'
$env:MANAGEMENT_HEALTH_RABBIT_ENABLED = 'false'
~~~

This is a **reduced room-only run**. Broker properties still need values. No current application listener requires a live RabbitMQ connection for room startup. By default Actuator checks RabbitMQ and a missing broker can cause health 503 despite working rooms. The override excludes that indicator only. An UP result here gives no evidence about RabbitMQ. To cover the full stack, use path A or a working local broker with its actual credentials and port and remove that override in the backend terminal. Do not require a second MySQL installation.

For native MySQL the selected schema is **dropzoneqa**. The Compose instructions use **dropzone_qa**. Keep the name from your chosen path throughout.

## 4. Confirm configuration before launch

- Open backend/pom.xml in IntelliJ and select JDK 21 for Project SDK, Maven importer and runner. Select the wrapper. Use the external PowerShell terminal A for the commands below. If using IntelliJ Run instead, select com.dropzone.DropZoneApplication, working directory D:\DropZone\backend, active profile dev and the **same** QA environment overrides. IDE processes do not automatically inherit another terminal's variables. Start one backend only.
- application.yml has DB_URL, MYSQL_USER, MYSQL_PASSWORD, RABBITMQ_HOST, RABBITMQ_PORT and broker credential placeholders. application-dev.yml imports optional ../.env as properties, builds the JDBC URL from MYSQL_PORT and MYSQL_DATABASE at 127.0.0.1, and sets the broker host to 127.0.0.1. No DB_URL or RABBITMQ_HOST needed in dev. Avoid inherited SPRING_DATASOURCE_URL or SPRING_APPLICATION_JSON overrides. Dev disables MySQL TLS for loopback. Connections and Hibernate use UTC and transactions use READ_COMMITTED.
- dev binds 127.0.0.1:18080 by default. Vite uses fixed 127.0.0.1:5173 with a relative /api/v1/ proxy. There is no general cross-origin allowance. Writes require a single exact Origin of http://127.0.0.1:5173 even in Postman. Do not mix localhost and 127.0.0.1. No VITE secret or AWS configuration is needed.
- test uses application-test.yml with unused loopback placeholders and additional test migrations. Container tests dynamically configure disposable services. Do not start the regular app with profile test or point integration tests at your QA schema.

## 5. Compile, test and start the backend

In terminal A retain the variables from your chosen setup. Select JDK 21 first if needed.

~~~powershell
Set-Location D:\DropZone\backend
.\mvnw.cmd -v
.\mvnw.cmd -B -ntp dependency:resolve
.\mvnw.cmd -B -ntp compile
.\mvnw.cmd -B -ntp test
~~~

The wrapper downloads missing dependencies to the Maven cache. Look for BUILD SUCCESS and zero failures/errors. Check target/surefire-reports for HealthEndpointTest, AdmissionServiceTest and SessionPolicyTest. For integration coverage start the Docker engine, then run separately.

~~~powershell
.\mvnw.cmd -B -ntp -Pintegration verify
~~~

This reruns unit tests and packages the app. Inspect target/failsafe-reports for InfrastructureIT, PersistenceIT and RoomApiIT including the final-seat race. Verify actual execution and any skipped cases. Testcontainers starts isolated databases and a broker where needed. The test-only V0_1 migration belongs there. If Docker is unavailable mark integration NOT TESTED. Never substitute a populated database.

Start the server in terminal A after confirming the QA target.

~~~powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
~~~

Look for the dev profile, successful datasource connection, Flyway validation and migration to version 2 on a new schema, then Tomcat on the selected port and Started DropZoneApplication. A later launch normally reports an up-to-date schema. Flyway applies V1__dropzone_persistence.sql and V2__creator_membership.sql. Hibernate **validates** the result. Clean is disabled. Do not import the scripts by hand. Keep this terminal open.

In terminal B check direct health, then reopen the QA SQL client and perform Q1 below before creating records.

~~~powershell
$env:SERVER_PORT = '18080'
$api = "http://127.0.0.1:$env:SERVER_PORT/api/v1"
Invoke-RestMethod "$api/health" -Headers @{Accept='application/json'}
~~~

Expected UP for a healthy configured stack. Component details are hidden. Treat HTTP 503 as a dependency failure. A successful React page alone does not prove the API works.

## 6. Postman Desktop • run one request at a time

1. Import [the collection](../testing/postman/DropZone.postman_collection.json) and [local environment](../testing/postman/DropZone-local.postman_environment.json) with Import → Files. Select **DropZone local | private QA**. Keep values local and unshared. Use a private workspace. Set baseUrl to http://127.0.0.1:18080/api/v1 or replace 18080 with 18191 if selected. Leave origin at http://127.0.0.1:5173. No trailing slashes.
2. Use No Auth. The collection uses explicit Cookie headers and disables Postman's cookie jar per request. Verify **Disable cookie jar** in request settings and a single Cookie header on reads. Do not rely on separate tabs or duplicated environments alone to isolate identities. If your import ignores the setting, turn it on for each request before sending. Do not forward these requests off loopback.
3. Send H01 through S05 in order. In each new session response inspect Set-Cookie without copying it to reports. Post-response scripts capture the raw cookie value and csrfToken into cookieA/csrfA, cookieB/csrfB, cookieC/csrfC or cookieSeat/csrfSeat. Secret masking is not permission to sync or export. A, B and C should differ. S02 must reuse A. A new-session request **replaces** that slot, so do not repeat S01, S04 or S05 mid-run. After a backend restart duplicate S02 with the matching cookie and update the matching CSRF variable from the response, without running A's script against another user.
4. Send the rows in order and compare status, response, headers and SQL. Scripts provide partial assertions only. C01 stores roomId, code, lowerCode and ownerId. J01 records guestId. C02, C07, T01 and P01 store separate IDs so later tests keep their original targets. For J04 check unknownCode is absent using Q2 first. Do not guess live rooms. Wait at T02, repeat the P02/P03 pair, then pause at P04 as described below. **Do not run the entire collection as a batch.**
5. Record each case in the results sheet. Avoid screenshots with cookies, CSRF, active invitations, environment values or unrelated participants. Clear local test variables when finished, after the optional long-duration check. Keep blank template files unchanged.

### Request key for every row

All requests use Accept application/json. Every body shown uses **Body → raw → JSON** and Content-Type application/json. None means select **none**, with no body. Do not add query parameters except X09. Braces such as {{roomId}} are Postman variables.

| Key | Required headers and identity |
|---|---|
| Public | No identity, Origin or CSRF. H02 deliberately uses the forbidden method on the public health URL. |
| Init newA, newB, newC, newSeat | Origin: http://127.0.0.1:5173 and X-DropZone-Bootstrap: 1. No cookie or CSRF. Init A adds Cookie: dz-dev={{cookieA}}. S03 omits the bootstrap header. |
| Read A/B/C | Cookie: dz-dev={{cookieA}} or matching B/C value. No CSRF or Origin. Read - omits the cookie. Read bad uses dz-dev=invalid. |
| Write A/B/C/Seat | Matching Cookie plus Origin: http://127.0.0.1:5173 and X-CSRF-TOKEN: {{csrfA}} or matching actor token. Applies to DELETE and bodyless close too. X06 omits CSRF, X07 substitutes port 5174 in Origin, X08 uses B's CSRF with A's cookie. |

### Response and database key

| Response | Expected JSON or headers |
|---|---|
| Health | {"status":"UP"} or 503 {"status":"DOWN"} on failed health checks. Denied health POST has no required application error body. |
| Session | csrfToken string (43 characters), sessionExpiresAt and serverTime UTC. New session sets dz-dev, HttpOnly, Path=/, SameSite=Lax, Max-Age=86400, no Secure on HTTP dev. Secure mode uses __Host-dz. Resuming a valid session does not extend it. Invalid bootstrap cookies start a new session. |
| Room | roomId UUID, code matching ^[A-Z]{5}$, self Member, createdAt, expiresAt, serverTime UTC, lastSeq string "0" for a new room, usedBytes and reservedBytes numbers initially 0. Compare expiresAt minus createdAt against minutes. |
| Member | membershipId UUID, displayName such as an assigned color, animal and four-digit number, joinedAt UTC, owner boolean. No session secrets. |
| Participants | items array of Member plus snapshotAt UTC. Compare active identities against Q3. Empty means HTTP 204 with no body. |
| Error code in table | Object with code, message and UUID requestId. Validation may include fields with field and reason, e.g. lifetimeMinutes and OUT_OF_RANGE. Malformed input may omit fields. Security and room responses use no-store. |

New session creates a sessions row with a SHA-256 token hash. Only the cookie holds the opaque 32-byte random credential in URL-safe form. CSRF is bound to that cookie and a per-process key. Every successful create adds a room and creator membership. Every successful admission, including an existing member's rejoin, refreshes session and cookie for 24 hours. Reads do not extend sessions. A rejected operation should leave business rows unchanged. Rate-limit counters are in memory. Additional bootstrap calls by the browser can create sessions even when a later operation fails.

### Complete request ledger

| ID and purpose | Method and full default URL | Request key | JSON body | Expected status and shape | Database evidence |
|---|---|---|---|---|---|
| H01 Health | GET `http://127.0.0.1:18080/api/v1/health` | Public | None | 200 Health | No change |
| H02 Denied health write | POST `http://127.0.0.1:18080/api/v1/health` | Public probe | None | 403 Denied | No change |
| S01 New owner session | POST `http://127.0.0.1:18080/api/v1/session` | Init newA | `{}` | 201 Session | Insert session A |
| S02 Resume A | POST `http://127.0.0.1:18080/api/v1/session` | Init A | `{}` | 200 Session | Same session and deadline |
| S03 Missing bootstrap header | POST `http://127.0.0.1:18080/api/v1/session` | Init - | `{}` | 403 REQUEST_FORBIDDEN | None |
| S04 New guest session | POST `http://127.0.0.1:18080/api/v1/session` | Init newB | `{}` | 201 Session | Insert session B |
| S05 New unrelated session | POST `http://127.0.0.1:18080/api/v1/session` | Init newC | `{}` | 201 Session | Insert session C |
| C01 A creates main room | POST `http://127.0.0.1:18080/api/v1/rooms` | Write A | `{}` | 201 Room | 60 min, creator A, one seat |
| R01 Owner reads main room | GET `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}` | Read A | None | 200 Room | Read only |
| R02 Creator membership | GET `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}/membership` | Read A | None | 200 Member | Read only, owner true |
| R03 Creator occupies seat one | GET `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}/participants` | Read A | None | 200 Participants | One member |
| X01 No cookie | GET `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}` | Read - | None | 401 SESSION_REQUIRED | None |
| X02 Invalid cookie | GET `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}` | Read bad | None | 401 SESSION_REQUIRED | None |
| X03 Unrelated C reads A room | GET `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}` | Read C | None | 404 NOT_FOUND | None |
| X04 Unrelated roster | GET `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}/participants` | Read C | None | 404 NOT_FOUND | None |
| X05 Unrelated membership | GET `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}/membership` | Read C | None | 404 NOT_FOUND | None |
| X06 Missing CSRF | POST `http://127.0.0.1:18080/api/v1/rooms` | Write A | `{}` | 403 REQUEST_FORBIDDEN | None |
| X07 Wrong origin | POST `http://127.0.0.1:18080/api/v1/rooms` | Write A | `{}` | 403 REQUEST_FORBIDDEN | None |
| X08 CSRF from B | POST `http://127.0.0.1:18080/api/v1/rooms` | Write A | `{}` | 403 REQUEST_FORBIDDEN | None |
| X09 Query rejected | GET `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}?extra=1` | Read A | None | 400 VALIDATION_FAILED | None |
| J01 B joins lowercase | POST `http://127.0.0.1:18080/api/v1/rooms/join` | Write B | `{"code":"{{lowerCode}}"}` | 200 Room | Second seat B, owner false |
| J02 B rejoins uppercase | POST `http://127.0.0.1:18080/api/v1/rooms/join` | Write B | `{"code":"{{code}}"}` | 200 Room | Same B membership, two seats |
| R04 Guest room info | GET `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}` | Read B | None | 200 Room | Read only |
| R05 Guest membership | GET `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}/membership` | Read B | None | 200 Member | Read only, owner false |
| R06 Two participants | GET `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}/participants` | Read A | None | 200 Participants | Two distinct names and IDs |
| J03 Invalid characters | POST `http://127.0.0.1:18080/api/v1/rooms/join` | Write C | `{"code":"A1B2C"}` | 400 VALIDATION_FAILED | None |
| J04 Unknown code checked in SQL | POST `http://127.0.0.1:18080/api/v1/rooms/join` | Write C | `{"code":"{{unknownCode}}"}` | 404 NOT_FOUND | None |
| C02 C creates separate room | POST `http://127.0.0.1:18080/api/v1/rooms` | Write C | `{"lifetimeMinutes":15}` | 201 Room | 15 min, creator C |
| X10 A cannot read C room | GET `http://127.0.0.1:18080/api/v1/rooms/{{otherId}}` | Read A | None | 404 NOT_FOUND | None |
| C03 Above maximum | POST `http://127.0.0.1:18080/api/v1/rooms` | Write C | `{"lifetimeMinutes":1441}` | 400 VALIDATION_FAILED | None |
| C04 Zero minutes | POST `http://127.0.0.1:18080/api/v1/rooms` | Write C | `{"lifetimeMinutes":0}` | 400 VALIDATION_FAILED | None |
| C05 Fraction | POST `http://127.0.0.1:18080/api/v1/rooms` | Write C | `{"lifetimeMinutes":1.5}` | 400 VALIDATION_FAILED | None |
| C06 Unexpected property | POST `http://127.0.0.1:18080/api/v1/rooms` | Write C | `{"owner":true}` | 400 VALIDATION_FAILED | None |
| C07 Maximum accepted | POST `http://127.0.0.1:18080/api/v1/rooms` | Write B | `{"lifetimeMinutes":1440}` | 201 Room | 24 hours, creator B |
| M01 Guest cannot close | POST `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}/close` | Write B | None | 403 REQUEST_FORBIDDEN | None |
| M02 Unrelated leave | DELETE `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}/membership` | Write C | None | 404 NOT_FOUND | None |
| M03 Guest leaves | DELETE `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}/membership` | Write B | None | 204 Empty | B LEFT with left_at, A remains |
| M04 Repeat leave | DELETE `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}/membership` | Write B | None | 404 NOT_FOUND | None |
| M05 Former guest denied | GET `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}` | Read B | None | 404 NOT_FOUND | None |
| M06 Owner closes main room | POST `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}/close` | Write A | None | 204 Empty | EXPIRED and one pending event |
| M07 Repeat close | POST `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}/close` | Write A | None | 410 ROOM_EXPIRED | No second event |
| M08 Closed invitation | POST `http://127.0.0.1:18080/api/v1/rooms/join` | Write B | `{"code":"{{code}}"}` | 404 NOT_FOUND | None |
| T01 A creates short room | POST `http://127.0.0.1:18080/api/v1/rooms` | Write A | `{"lifetimeMinutes":1}` | 201 Room | One minute, creator A |
| T02 After deadline member read | GET `http://127.0.0.1:18080/api/v1/rooms/{{shortId}}` | Read A | None | 410 ROOM_EXPIRED | None |
| T03 Expired invitation | POST `http://127.0.0.1:18080/api/v1/rooms/join` | Write C | `{"code":"{{shortCode}}"}` | 404 NOT_FOUND | None |
| T04 Expired roster | GET `http://127.0.0.1:18080/api/v1/rooms/{{shortId}}/participants` | Read A | None | 410 ROOM_EXPIRED | None |
| T05 Expired membership | GET `http://127.0.0.1:18080/api/v1/rooms/{{shortId}}/membership` | Read A | None | 410 ROOM_EXPIRED | None |
| T06 Expired leave | DELETE `http://127.0.0.1:18080/api/v1/rooms/{{shortId}}/membership` | Write A | None | 410 ROOM_EXPIRED | None |
| P01 A creates capacity room | POST `http://127.0.0.1:18080/api/v1/rooms` | Write A | `{}` | 201 Room | One seat in new room |
| P02 Fresh seat session | POST `http://127.0.0.1:18080/api/v1/session` | Init newSeat | `{}` | 201 Session | Insert independent session |
| P03 Fill one seat | POST `http://127.0.0.1:18080/api/v1/rooms/join` | Write Seat | `{"code":"{{seatCode}}"}` | 200 Room | Add one seat, repeat pair eight times |
| P04 Nine before race | GET `http://127.0.0.1:18080/api/v1/rooms/{{seatId}}/participants` | Read A | None | 200 Participants | Nine active seats |
| P05 B competes | POST `http://127.0.0.1:18080/api/v1/rooms/join` | Write B | `{"code":"{{seatCode}}"}` | 200/409 Room or ROOM_FULL | Only winner adds seat ten |
| P06 C competes | POST `http://127.0.0.1:18080/api/v1/rooms/join` | Write C | `{"code":"{{seatCode}}"}` | 200/409 Room or ROOM_FULL | Only winner adds seat ten |
| P07 Capacity audit | GET `http://127.0.0.1:18080/api/v1/rooms/{{seatId}}/participants` | Read A | None | 200 Participants | Exactly ten |
| P08 Fresh eleventh candidate | POST `http://127.0.0.1:18080/api/v1/session` | Init newSeat | `{}` | 201 Session | Insert independent session |
| P09 Full room | POST `http://127.0.0.1:18080/api/v1/rooms/join` | Write Seat | `{"code":"{{seatCode}}"}` | 409 ROOM_FULL | No membership |
| P10 Owner rejoins full room | POST `http://127.0.0.1:18080/api/v1/rooms/join` | Write A | `{"code":"{{seatCode}}"}` | 200 Room | Same owner and ten seats |
| S06 Stale session after 24 hours | GET `http://127.0.0.1:18080/api/v1/rooms/{{roomId}}` | Read A | None | 401 SESSION_REQUIRED | None |

### Timing and concurrency instructions

- The limiter uses refillable buckets. Bootstrap allows 30 per IP per minute. Create allows 20 per IP and 5 per session per hour. Join allows 20 per IP and 5 per session per minute. Other protected requests including leave and close share 120 per session per minute. Invalid bodies can count. Pause after J04 or before T03 and P02 if necessary. A 429 RATE_LIMITED with Retry-After is not a room-policy result. Wait the specified seconds and repeat only the affected request. Do not repeatedly create rooms on timeouts.
- T01 through T06 use a distinct one-minute room. Wait until **after** expiresAt using UTC_TIMESTAMP(6), then send T02–T06 with the same identities. Joining by code masks expired and unknown rooms behind 404. A still-authorized member requesting the expired room by UUID gets 410. Nonmembers get 404. Keep the session valid for this check.
- For P01–P04 create one fresh room, then send P02 followed by P03 **eight times**, obtaining a new cookie before every join. P02 overwrites only Seat. A plus eight is nine. Verify nine with both P04 and Q3. Neither B nor C may have joined this new room. Leave the room active.
- Open P05 and P06 side by side in separate Postman windows with the same environment. Confirm distinct Cookie and CSRF headers and the same seatCode. Have two people press Send on a countdown, or send in rapid succession. Record both statuses and UTC timing. Require exactly one 200 and one 409 ROOM_FULL. P07 and Q3 must show ten unique active memberships, never eleven. P08–P09 verify an independent eleventh candidate is refused. P10 must retain the creator identity. Repeat P07 afterward. Use seatCode in the UI full-room check before the deadline.
- Manual clicks alone cannot establish overlapping transactions. For reproducible race evidence check the existing RoomApiIT.twoIndependentClientsRaceForSeatTen and PersistenceIT.competingJoinsCannotBothTakeTheTenthSeat in the integration reports. To rerun only these classes with Docker available, use the following from backend. These run on disposable containers, independently of Postman.
  
~~~powershell
.\mvnw.cmd -B -ntp -Pintegration "-Dit.test=RoomApiIT,PersistenceIT" verify
~~~

- S06 is a long-duration check. Preserve cookieA and avoid any further successful creates or joins with A for 24 hours after the last admission. Confirm its session deadline via Q3/Q4 using seatId. Send S06 with the original explicit cookie after the deadline. Authentication precedes room lookup. Never edit timestamps or change the computer clock. If you cannot wait, keep S06 NOT TESTED and review the separate expired-session integration case.
- Extra negative controls in a duplicate request without the original success script: change a create body to {"lifetimeMinutes":null} or {"lifetimeMinutes":"60"} for 400, send text/plain for 415 UNSUPPORTED_MEDIA_TYPE, omit Origin for 403, send an invalid UUID segment for 400. Budget create tokens before these probes. For throttling use six quick invalid join attempts from a fresh session with spare IP budget. The sixth should receive 429 if sent before token refill. No membership should appear.

## 7. Start the frontend

In VS Code open D:\DropZone\frontend. Use a new PowerShell terminal. npm ci recreates the generated node_modules directory using the lockfile. Save any local work first. The build writes generated dist output. There is no separate frontend .env requirement.

~~~powershell
Set-Location D:\DropZone\frontend
$env:SERVER_PORT = '18080'
npm.cmd ci
npm.cmd run lint
npm.cmd run format:check
.\node_modules\.bin\tsc.cmd --noEmit
npm.cmd test
npm.cmd run build
npm.cmd run dev
~~~

Match SERVER_PORT to terminal A (18191 if changed). Expect zero lint warnings, no type errors, successful Vitest results for PhaseFive and StatusPage, and a Vite bundle under dist. Check each exit before proceeding. Vite should print http://127.0.0.1:5173/. Keep it running. In another terminal compare this result with direct health.

~~~powershell
Invoke-RestMethod http://127.0.0.1:5173/api/v1/health -Headers @{Accept='application/json'}
~~~

Visit [status](http://127.0.0.1:5173/status) and select **Check again**. F12 → Network → Fetch/XHR should show the same response through 5173. A page rendering while API requests fail is a partial startup.

## 8. Browser walkthrough and multiple identities

Use distinct browser sessions, separate from Postman. A normal Edge window and an InPrivate window work. For C use Chrome or a different profile. Two regular tabs share cookies, as do many private windows within one profile. Keep private windows open until done. Browser identities are independent of the collection's A/B/C. Track only synthetic room UUIDs, times and pseudonyms locally.

1. **U01–U02.** Open [home](http://127.0.0.1:5173/). Check branding, tagline, no sign-in form, room limit and expiration notice. Open How it works and dismiss it with Escape. Toggle light/dark, refresh, inspect dz-theme in local storage if enabled. Test Create room → /create, Join room → /join, cross-links and the brand link. Open /not-a-page and /rooms/bad to verify the fallback.
2. **U03–U04.** In A open Create room. Verify 15 minutes, 1 hour default, 6 hours, 24 hours and custom minutes. Try 0, 1.5 and 1441 before submitting a valid 15-minute choice. Invalid entries should show a range error without creation. On a slow connection observe pending controls. Click once. In Network find POST session (201 or 200), POST rooms (201), then GET room and participants. Compare createdAt and expiresAt, five uppercase letters, one owner, assigned name, countdown and 0 / 100 MB. Record the /rooms/UUID address. Check Application → Cookies for dz-dev HttpOnly. Do not paste token values into reports.
3. **U05.** Copy invitation link. Compare its host and /join#ABCDE fragment against the displayed code. Decode the QR locally with a trusted offline reader if available. It should encode exactly the copied URL. Do not send private invitations to public QR sites. A phone opening a 127.0.0.1 link addresses itself. Use the same computer to open it. If clipboard access is blocked, use the manual field. The invitation is distinct from the protected room address.
4. **U06–U08.** Before joining, open A's protected address in C. Without a session expect an unavailable view and 401. For an authenticated unrelated session create a separate room in C, then revisit A's URL and expect 404 without participant details. In B open /join, try ABC and A1BCD, then an unused five-letter code from Q2. Expect local validation then a not-found message for the valid unknown code. Paste A's invitation into B. The form should prefill, strip the fragment from the address and wait for explicit submission. Retype the code in lowercase and submit. Verify uppercase normalization, 200 join, two names, distinct membership IDs and no owner-close action for B.
5. **U09–U10.** In A and B compare GET responses for the same roomId and distinct self. Each should see the same two participants after about eight seconds or on returning to the tab. Run Q3. Reload both pages twice. Confirm the same identities and two active rows. No new create/join request should be needed. The hook polls room information and participants and refreshes on visibility. This is membership, not live connectivity. Closing a tab does not leave. A lost cookie cannot restore a seat.
6. **U11.** Check Room storage against usedBytes plus reservedBytes divided by 1,000,000. Confirm the Chat and Files tabs show unavailable messaging, a disabled input and disabled Upload unavailable. Watch Network for no send, upload, download or WebSocket activity caused by those controls. Q5 should remain empty for these features.
7. **U12–U13.** Switch DevTools Network to Offline in B while the room is active. Wait for a refresh or timeout. Expect an error, no fabricated success. Return to No throttling and use the retry control. In B cancel Leave room once, then confirm. B goes home, the original URL loses access and A sees one participant after polling. Check Q3 for LEFT. Rejoin while active to see a new membership ID. In A cancel Close room once, then confirm. Both should reach the expired view on the next check. Q5 should show one expiry event. A new join using the old code should fail.
8. **U14.** In A create a custom one-minute room. Save its UUID and invitation. Observe the countdown fall. Wait beyond the server deadline, then reopen the original protected URL as A. Expect 410 and /expired, even if the database state still reads ACTIVE. Try the expired invitation as B for the combined unknown/expired 404 message. The countdown uses expiresAt, serverTime and monotonic elapsed time. Direct API denial is the security evidence.
9. **U15.** With the P07 capacity room still active, enter seatCode from a browser that is not a member. Expect 409 and a full-room message. If necessary do this immediately after P10. Run Q3 again.
10. **U16–U17.** Use F12 → device toolbar. Try 360×800, 390×844, 768×1024 and 1366×820, landscape, both themes and 200% zoom. Inspect home, forms, room, dialogs and errors for clipping, unreadable text or horizontal scrolling. Navigate with Tab, Enter and Escape. Check focus, labels and disabled controls. To check create failure, go offline **before** submitting a valid form. Verify a visible failure and no false room navigation. Reconnect before continuing. If a response was lost after a real send, inspect Q2 before resubmitting.
11. **U18.** In a separate test room have the creator leave with another member still inside. Rejoin by code in the creator's original session. Expect a new non-owner identity, no transfer of ownership and no close button. Check Q3. This room remains available until its deadline.

## 9. Read-only database checkpoints

Use the QA mysql prompt from section 3. Confirm DATABASE() each time. Replace every ROOM_UUID literal with the actual dashed UUID from the relevant response or browser path. Replace ZZZZZ if changing unknownCode. These queries use MySQL 8.4 binary UUID helpers and UTC, without selecting session hashes, message bodies or object keys.

### Q1 • Schema before API tests

~~~sql
SELECT DATABASE(), CURRENT_USER(), VERSION(), UTC_TIMESTAMP(6);
SHOW TABLES;
SELECT installed_rank, version, description, script, success, installed_on
FROM flyway_schema_history ORDER BY installed_rank;
SELECT table_name, constraint_name, constraint_type
FROM information_schema.table_constraints
WHERE table_schema=DATABASE() ORDER BY table_name, constraint_name;
SELECT table_name, index_name, non_unique, seq_in_index, column_name
FROM information_schema.statistics
WHERE table_schema=DATABASE() ORDER BY table_name,index_name,seq_in_index;
SHOW CREATE TABLE rooms;
SHOW CREATE TABLE memberships;
SHOW CREATE TABLE sessions;
~~~

Expect seven domain tables and Flyway history. Check V1 and V2 success=1, uq_room_code, uq_token_hash, uq_active_session, uq_room_name and uq_original_creator. The generated active_session_id enforces one active membership per session per room. It allows historical LEFT rows. Row locking and the transactional count enforce capacity. Do not try breaking constraints on live data.

### Q2 • Codes, timestamps, storage and room identity

~~~sql
SELECT COUNT(*) AS matches_found FROM rooms WHERE code='ZZZZZ';
SELECT BIN_TO_UUID(id) AS room_uuid, code, state, created_at, expires_at,
       TIMESTAMPDIFF(SECOND,created_at,expires_at) AS scheduled_seconds,
       UTC_TIMESTAMP(6) >= expires_at AS past_deadline,
       participant_capacity, used_bytes, reserved_bytes, storage_limit, last_seq
FROM rooms ORDER BY created_at DESC LIMIT 25;
SELECT code,COUNT(*) AS copies FROM rooms GROUP BY code HAVING COUNT(*)>1;
SELECT BIN_TO_UUID(id) FROM rooms
WHERE NOT REGEXP_LIKE(code,'^[A-Z]{5}$','c')
   OR expires_at<=created_at OR expires_at>created_at+INTERVAL 24 HOUR
   OR participant_capacity>10 OR used_bytes<0 OR reserved_bytes<0
   OR used_bytes+reserved_bytes>storage_limit OR storage_limit>100000000;
~~~

Use unknownCode only when matches_found=0. Expect 3600 seconds for C01, 900 for C02, 86400 for C07 and 60 for T01. No invalid or duplicate rows expected. Reject cases must not create rooms. Early close preserves the original scheduled time.

### Q3 • Membership and capacity

~~~sql
SELECT BIN_TO_UUID(m.id) AS member_uuid, BIN_TO_UUID(m.session_id) AS session_uuid,
       m.display_name, m.creator+0 AS is_creator, m.state, m.joined_at,
       m.left_at, s.expires_at AS session_deadline
FROM memberships m JOIN sessions s ON s.id=m.session_id
WHERE m.room_id=UUID_TO_BIN('ROOM_UUID')
ORDER BY m.creator DESC,m.joined_at,m.id;
SELECT COUNT(*) AS active_rows, COUNT(DISTINCT m.session_id) AS unique_sessions,
       COUNT(DISTINCT m.display_name) AS unique_names,
       COALESCE(SUM(s.expires_at>UTC_TIMESTAMP(6)),0) AS valid_session_seats
FROM memberships m JOIN sessions s ON s.id=m.session_id
WHERE m.room_id=UUID_TO_BIN('ROOM_UUID') AND m.state='ACTIVE';
SELECT BIN_TO_UUID(r.id),r.participant_capacity,COUNT(*) AS occupied
FROM rooms r JOIN memberships m ON r.id=m.room_id
WHERE m.state='ACTIVE' GROUP BY r.id,r.participant_capacity
HAVING COUNT(*)>r.participant_capacity OR COUNT(*)>10;
SELECT BIN_TO_UUID(room_id),BIN_TO_UUID(session_id),COUNT(*) AS duplicate_count
FROM memberships WHERE state='ACTIVE'
GROUP BY room_id,session_id HAVING COUNT(*)>1;
~~~

For a fresh active room expect 1 after creation, 2 after B joins, still 2 on rejoin or refresh, 1 after B leaves. For P04 expect 9 and after the race exactly 10. Last two queries should return no rows. The participant endpoint excludes expired sessions. A subsequent admission can mark stale seats LEFT. Stored memberships alone do not imply current access.

### Q4 • Sessions

~~~sql
SELECT BIN_TO_UUID(id) AS session_uuid,created_at,expires_at,
       expires_at>UTC_TIMESTAMP(6) AS valid_now,
       OCTET_LENGTH(token_hash) AS digest_bytes
FROM sessions ORDER BY created_at DESC LIMIT 30;
SELECT COUNT(*) AS session_count FROM sessions;
~~~

Compare before and after S01 and S02. Only S01 adds a row. Digest length should be 32. Match to Q3 by internal UUID. A session may exist before a room. Successful admissions extend the session independently of the room.

### Q5 • Early closure and unavailable features

~~~sql
SELECT BIN_TO_UUID(room_id),event_type,state,attempts,occurred_at
FROM event_outbox WHERE room_id=UUID_TO_BIN('ROOM_UUID');
SELECT (SELECT COUNT(*) FROM messages WHERE room_id=UUID_TO_BIN('ROOM_UUID')) AS messages_count,
       (SELECT COUNT(*) FROM files WHERE room_id=UUID_TO_BIN('ROOM_UUID')) AS files_count,
       (SELECT COUNT(*) FROM storage_reservations WHERE room_id=UUID_TO_BIN('ROOM_UUID')) AS reservations_count;
~~~

After M06 expect EXPIRED in Q2 and one room.expired.v1 PENDING event with attempts 0. M07 adds nothing. No automatic outbox record is required just because a deadline passed. Counts above should remain zero for browser/API rooms in this phase.

## 10. Record evidence and stop safely

Complete the [acceptance sheet](phase-1-to-5-test-cases.md). Record versions, date in UTC, selected ports, profile, QA database name, full or reduced broker scope, observed responses, test counts and redacted evidence. Close the SQL prompt with exit. Stop Vite and Spring with Ctrl+C in their own terminals. For path A only, return to the root in terminal A with its QA overrides and use the same project name.

~~~powershell
Set-Location D:\DropZone
docker compose -p dropzoneqa --env-file .env -f infrastructure/compose.yaml stop
~~~

This preserves volumes and records. Do not remove volumes, reset schemas, run Flyway clean or change shared MySQL services. Close terminals with process credentials. Keep active URLs and authentication values out of Git and reports.
