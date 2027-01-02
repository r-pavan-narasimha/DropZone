# DropZone local troubleshooting • Windows 11

Use alongside the [manual guide](phase-1-to-5-manual-testing.md). Work from the first failing layer. Record the case ID, UTC time, response code and redacted requestId where present. Preserve existing services and volumes. Never post an entire environment, Set-Cookie, token, request dump or JDBC error containing sensitive values.

## 1. Confirm the target

Use a PowerShell terminal with the selected QA overrides. These examples assume the guide's Compose project, API 18080 and UI 5173. Replace the project name and port when applicable.

~~~powershell
Set-Location D:\DropZone
Get-Location
Test-Path .env
$env:JAVA_HOME
$env:MYSQL_DATABASE
$env:MYSQL_PORT
$env:RABBITMQ_PORT
$env:SERVER_PORT
Get-ChildItem Env: | Where-Object Name -Match '^(SPRING_|MYSQL_|DB_URL|RABBITMQ_|DROPZONE_|MANAGEMENT_)' | Select-Object Name
Get-NetTCPConnection -State Listen -LocalPort 18080,18191,5173,3306,5672,13306,15673 -ErrorAction SilentlyContinue |
  Select-Object LocalPort,OwningProcess
~~~

Check project and working directory before changing anything. Environment values from the root file are loaded by Spring dev and Compose, not automatically exported into PowerShell. Unexpected SPRING_DATASOURCE_URL, SPRING_PROFILES_ACTIVE, SPRING_APPLICATION_JSON, DROPZONE_ORIGIN or DROPZONE_SECURE_COOKIE settings may override the intended setup. Open a fresh terminal and reapply only the selected QA settings if uncertain.

**Port conflict.** Identify the owner with Get-Process -Id followed by the displayed PID. Leave unknown services alone. Before launching both Spring and Vite run `$env:SERVER_PORT = '18191'` in each terminal and change only Postman baseUrl and direct checks. Keep Origin at http://127.0.0.1:5173. Vite validates 1–65535, uses strictPort and reads this variable at startup. For database or broker conflicts choose other unused host ports **before** bringing up the QA project and match them in the backend terminal. Never expose the database externally.

## 2. Java and Maven

~~~powershell
Set-Location D:\DropZone\backend
Get-Command java,javac | Select-Object Name,Source
java -version
javac -version
.\mvnw.cmd -v
~~~

- **Invalid target release 21, unsupported class version, no compiler.** Use a full JDK 21. Point JAVA_HOME at the JDK directory, without bin. Prepend its bin in the same terminal. Check wrapper output again. IntelliJ Project SDK, Maven runner, importer and run configuration can select different JDKs.
- **Wrapper or dependency download fails.** Verify backend/.mvn/wrapper/maven-wrapper.properties exists. The script-only wrapper downloads Maven 3.9.16. Check access to the configured repository, available disk space, proxy and trusted certificate settings in the selected JDK and user Maven settings. Do not disable certificate validation. Disable IntelliJ Maven offline mode when downloads are needed. After resolving connectivity retry the targeted resolution below. Do not erase the entire Maven cache.

~~~powershell
Test-NetConnection repo.maven.apache.org -Port 443
.\mvnw.cmd -B -ntp -U dependency:resolve
~~~

- **No integration tests found.** Ordinary test runs Surefire only. Run -Pintegration verify and inspect target/failsafe-reports. If Docker is unavailable, record NOT TESTED. Verify Linux containers, docker info, sufficient memory and access to pull mysql:8.4 and rabbitmq:4.2. Docker engine access is separate from Compose service health.
- **Spring fails before listening.** Find the earliest relevant Caused by and identify the failing component. Check dev, working directory backend, QA overrides, database and migrations before changing ports. Do not launch IntelliJ and the wrapper together. A missing DROPZONE_ORIGIN or DB_URL often means dev was omitted. The expected successful final line contains Started DropZoneApplication.

## 3. Services and database

For the Compose path only, from the repository root with the guide's QA overrides set:

~~~powershell
Set-Location D:\DropZone
docker info --format '{{.ServerVersion}}'
docker compose -p dropzoneqa --env-file .env -f infrastructure/compose.yaml config --quiet
docker compose -p dropzoneqa --env-file .env -f infrastructure/compose.yaml ps -a
docker compose -p dropzoneqa --env-file .env -f infrastructure/compose.yaml logs --tail 60 mysql rabbitmq
Test-NetConnection 127.0.0.1 -Port 13306
Test-NetConnection 127.0.0.1 -Port 15673
~~~

Inspect logs privately. Use selected host ports. Native MySQL users can check Get-Service -Name '*mysql*' and Test-NetConnection 127.0.0.1 -Port 3306 instead. A TCP success does not verify credentials.

| Symptom | Diagnosis and safe response |
|---|---|
| Compose reports a missing variable | Confirm root .env exists, required passwords are nonempty and the correct --env-file is selected. The initialization script refuses overwrite. Avoid printing fully expanded Compose config. |
| Connection refused, communications link failure or Hikari timeout | Wait for MySQL readiness. Match the host port to the published port, not necessarily 3306. The dev JVM uses 127.0.0.1 and a short pool connection timeout. Verify credentials from the same host via a TCP client if available. |
| Access denied or unknown database | Check MYSQL_USER, MYSQL_PASSWORD, MYSQL_DATABASE, server identity and grants. Use the client with -p to prompt, never the root password in Spring. Verify SELECT DATABASE(), CURRENT_USER() and SHOW GRANTS FOR CURRENT_USER. Container initialization settings apply on empty volumes. Restore matching local settings or provision a separate empty QA target. |
| Flyway checksum, validation, permissions or Hibernate schema errors | Confirm the intended schema, installed V1/V2 entries, success flags and SHOW CREATE TABLE results from Q1. Confirm the QA user can create and alter tables. Verify correct repository revision and absence of test-only migrations on dev. Stop if an existing database is unexpected. Preserve evidence and investigate drift on an isolated schema. Never edit history, use clean, repair blindly, enable ddl-auto update or delete volumes. |
| Broker refusal or authentication failure | Check 5672 inside the QA container and selected host port, user and password from the same initialized volume. The base image does not provide the management UI. Check broker diagnostics below. For native room-only tests the documented health exclusion narrows coverage. Do not use it to pass full-stack acceptance. |
| Health is DOWN while rooms work | Actuator aggregates configured indicators and hides details. Compare broker and DB logs. The room API currently does not require RabbitMQ for business operations. Check whether the health exclusion is still active when testing recovery. |

~~~powershell
docker compose -p dropzoneqa --env-file .env -f infrastructure/compose.yaml exec rabbitmq rabbitmq-diagnostics -q check_port_connectivity
~~~

For V01 prefer InfrastructureIT.validatesFreshDatabaseAndReportsBrokerLoss. Optional manual reproduction only on a dedicated QA project you control, with the broker check enabled and all other dependencies healthy. Stop only that project's broker and always restore it. Never perform this on shared services.

~~~powershell
$health = 'http://127.0.0.1:18080/api/v1/health'
try {
    docker compose -p dropzoneqa --env-file .env -f infrastructure/compose.yaml stop rabbitmq
    curl.exe -i -H "Accept: application/json" $health
} finally {
    docker compose -p dropzoneqa --env-file .env -f infrastructure/compose.yaml start rabbitmq
}
docker compose -p dropzoneqa --env-file .env -f infrastructure/compose.yaml ps
curl.exe -i -H "Accept: application/json" $health
~~~

Expect 503 DOWN during loss. Wait for broker readiness and repeat the final check for 200 UP. An immediate second check may be too early.

## 4. Postman, HTTP and browser security

Check the precise method, API prefix and actor in the [request ledger](phase-1-to-5-manual-testing.md). Health uses a separate security chain. The /session and /rooms routes check write Origin before resolving cookies, then validate CSRF for protected writes. Missing or invalid credentials can therefore be masked by an earlier Origin rejection.

| Observation | What to inspect |
|---|---|
| 400 VALIDATION_FAILED | Check raw JSON, required code, five ASCII letters, integer lifetime 1–1440, no extra keys, duplicate properties, query string, incorrect UUID or trailing path segment. Omit lifetime for the default instead of sending null. |
| 401 SESSION_REQUIRED | Check exactly one dz-dev cookie in dev. Missing, malformed, duplicate and expired credentials fail. Bootstrap returns 201 for a new session and 200 for an existing valid one. A new cookie does not reclaim old memberships. |
| 403 REQUEST_FORBIDDEN | Check exactly one Origin matching the configured frontend, no trailing slash. For bootstrap add X-DropZone-Bootstrap with value 1. For other writes send the matching X-CSRF-TOKEN, including DELETE and POST close. Re-bootstrap with the same cookie after restart. An ordinary member cannot close, including a creator who left and rejoined. |
| 404 NOT_FOUND | Check the UUID and whether that session is still a member. Nonmembers and former members cannot inspect the room. Unknown, expired and closed invitation codes intentionally look alike. A room code is not a UUID. React Page not found is a separate client route. |
| 405 or 415 | Match the ledger method. For session, create and join use raw JSON with Content-Type application/json. Leave and close take no body. Unsupported paths can be denied by security before MVC handles them. |
| 409 ROOM_FULL | Check Q3 for ten seats including the creator. Use a currently active member to verify idempotent rejoin. Do not delete records to free a seat. |
| 410 ROOM_EXPIRED | Check UTC and room state. Owners may have closed early. A local countdown cannot restore access. Verify with a valid member cookie and the original UUID. |
| 429 RATE_LIMITED | Read Retry-After and wait. Local clients share IP quotas. Reduce polling tabs. Throttle responses invalidate timing measurements. |
| 500 INTERNAL_ERROR | Save requestId, timestamp, route and redacted response. Check backend logs, first cause, schema status and database health. Do not assume a failed response guarantees no write. Check Q2/Q3 before retrying creation. Report a reproducible defect rather than suppressing it. |
| 503 | Health DOWN is separate from JSON TEMPORARILY_UNAVAILABLE on the API. Check DB access and transaction failures. Repeated code/name allocation collisions can also exhaust retries. Do not create a retry loop. |

**Cookie trouble.** Check Network → response Set-Cookie and Application → Cookies on 127.0.0.1. HttpOnly means document.cookie cannot read it. Cookies share a host across ports. Regular tabs usually share one identity. Use a separate browser profile to isolate a user. Check local HTTP dev versus Secure HTTPS, blocked cookies and expired private windows. In Postman verify the selected private environment, no stale shared tokens, Disable cookie jar turned on, and a single manual Cookie header. If raw variables remain unresolved, inspect the preceding bootstrap response and post-response script errors. Never share active session values.

**CORS or blocked writes.** Open exactly http://127.0.0.1:5173. The client uses relative requests through Vite, including credentials. Inspect the actual Origin, path and response body. Direct browser calls across ports bypass the proxy. Postman ignores browser CORS enforcement but must send the server's Origin header. Do not disable security, allow wildcard origins or add client-side secrets.

## 5. Frontend startup and integration

~~~powershell
Set-Location D:\DropZone\frontend
node --version
npm.cmd --version
npm.cmd config get registry
$env:SERVER_PORT
curl.exe -i -H "Accept: application/json" http://127.0.0.1:18080/api/v1/health
curl.exe -i -H "Accept: application/json" http://127.0.0.1:5173/api/v1/health
~~~

1. **npm fails.** Check the working directory contains package.json and package-lock.json. Use Node 24 and npm.cmd. Check registry connectivity, certificate trust, permissions and disk space. Close the project's Vite process before retrying npm.cmd ci. Lock mismatch requires reviewing the checkout. Do not force install, disable TLS or regenerate the lockfile as a troubleshooting shortcut.
2. **Vite fails.** Confirm the dev script is npm.cmd run dev, port 5173 is free and SERVER_PORT is numeric. Restart Vite after changing it. Missing modules usually indicate an incomplete locked install. Read the first terminal error and browser Console, not only the last stack frame.
3. **Both health calls fail.** Start at Spring startup and dependencies. **Only the proxy fails.** Match the API port in both terminals and check for a different service on 18080. A 200 response with HTML is not a healthy JSON response. **Both succeed but room writes fail.** Inspect POST session first, then the protected request and its cookie, Origin and CSRF. The status page tests health only.
4. **Roster seems stale.** Wait at least one eight-second refresh interval in a visible tab. Verify GET room and participants in Network, select retry after an interruption and check Q3. Closing a browser does not release a seat. No WebSocket presence is expected.
5. **Invitation or QR problem.** Check the complete copied fragment before navigation. The join form deliberately clears the fragment after prefilling. Local 127.0.0.1 URLs cannot reach your computer from a phone. Clipboard denial should expose a manual field. For an expired room create a fresh QA example rather than changing the clock.

Record unresolved cases as FAIL when the observed behavior contradicts expectations or NOT TESTED when execution remains blocked. Include the smallest reproducible steps and redact authentication data.
