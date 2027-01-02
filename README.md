# DropZone

**Share now. Disappear later.**

Phase 5 adds the React frontend for [anonymous sessions and room management](docs/api-contract.md) on the [MySQL persistence layer](docs/database-design.md). You can create rooms, invite others by code, link or QR, see participants and storage, leave or close rooms. Phase 6 adds authenticated STOMP chat, message history, reconnect and online presence. Runtime verification is **PENDING**. See [Phase 6 checks](docs/phase-6-verification.md). File transfers remain disabled. Automated cleanup delivery is deferred. See the [architecture](docs/architecture.md), [phase plan](docs/development-plan.md) and [project rules](AGENTS.md).

## Architecture and scope

The [architecture](docs/architecture.md) separates the current local setup from the planned release. Follow the startup commands below for the existing application. The local Compose file starts MySQL and RabbitMQ only. Vite and Spring Boot run separately. React refreshes the roster on subscription changes and periodically as a fallback. Room access ends at the server deadline even before cleanup runs.

| Phase | Planned outcome |
| --- | --- |
| 6 | Real-time chat, history recovery and presence through Spring WebSocket and its simple STOMP broker |
| 7 | Authorized uploads and downloads through Spring Boot using private local files in development and private S3 in AWS |
| 8 | Spring Task Scheduling and [RabbitMQ cleanup](docs/messaging-design.md) in the same JVM, with bounded retries and periodic recovery |
| 9 | Essential tests, security checks and a three-container Compose release. Spring Boot serves compiled React, handles deep links and owns the HTTPS origin for REST and WSS. |
| 10 | [Manual deployment](docs/deployment-design.md) to one EC2 instance with IAM and final documentation, subject to explicit approval |

The release will run just the application, MySQL and RabbitMQ. There is no separate frontend server in that design. The current JAR does not bundle the UI. CloudFormation and additional GitHub Actions automation are optional. Local development needs no AWS credentials. See the [manual QA guide](docs/phase-1-to-5-manual-testing.md) for the historical Phase 1–5 baseline. Use the Phase 6 checks in place of older expectations that messaging is disabled.

## Windows prerequisites

Use a Windows PowerShell terminal at the repository root. Install only missing tools. Docker Desktop needs Linux containers and a working virtualization backend. Finish any installer prompts and restart Windows if requested.

```powershell
winget install --exact --id EclipseAdoptium.Temurin.21.JDK
winget install --exact --id OpenJS.NodeJS.LTS
winget install --exact --id Docker.DockerDesktop
```

Open a new terminal. Use JDK 21 and Node.js 24 LTS. The wrapper downloads Maven 3.9.16 on first use. A global Maven install is unnecessary. If another JDK is the default, select JDK 21 in each backend terminal.

Replace `D:\DropZone` with the path to your clone.

```powershell
Set-Location D:\DropZone
$jdk = Get-ChildItem -Directory -Path '.\.local\jdk-21*','C:\Program Files\Eclipse Adoptium\jdk-21*' -ErrorAction SilentlyContinue | Select-Object -First 1
if ($jdk) {
    $env:JAVA_HOME = $jdk.FullName
    $env:Path = "$env:JAVA_HOME\bin;$env:Path"
}
java -version
node --version
npm.cmd --version
docker desktop start
docker compose version
docker info --format '{{.ServerVersion}}'
```

## First run

From the root, create local credentials once. The script generates independent random values, uses the committed template and refuses to overwrite an existing `.env`. Keep this file private. For a manual setup, copy `.env.example` to `.env` and fill the three empty passwords with separate random hex strings. Use simple unquoted KEY=value lines compatible with both Compose and Java properties.

```powershell
if (-not (Test-Path .env)) { .\scripts\Initialize-Local.ps1 }
docker compose --env-file .env -f infrastructure/compose.yaml config --quiet
docker compose --env-file .env -f infrastructure/compose.yaml up -d --wait --wait-timeout 180
docker compose --env-file .env -f infrastructure/compose.yaml ps
Push-Location frontend
npm.cmd ci
Pop-Location
```

Compose runs MySQL 8.4 and RabbitMQ 4.2 with named volumes. Only loopback ports 3306 and 5672 are published. Change MYSQL_PORT or RABBITMQ_PORT in `.env` if busy and recreate the services. Preserve credentials across restarts. Changing initialization values does not rotate users inside existing volumes.

## Start the applications

Spring Boot and the Vite proxy default to port 18080 for the API. If another project uses it, run `$env:SERVER_PORT = '18191'` in **both** terminals before starting the applications. Use the selected port for direct API checks. The browser origin stays the same.

**Terminal 1** — use the JDK 21 terminal above. Start in `backend` so the dev profile can read `../.env`.

```powershell
Set-Location D:\DropZone\backend
.\mvnw.cmd -v
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
```

**Terminal 2** — start Vite.

```powershell
Set-Location D:\DropZone\frontend
npm.cmd run dev
```

Open [DropZone](http://127.0.0.1:5173/) or [the status page](http://127.0.0.1:5173/status). Vite proxies `/api/v1/` and WebSocket upgrades at `/ws`. Use exactly `http://127.0.0.1:5173` as the local origin for room writes. The health endpoint remains public. Local HTTP cookies are for loopback development only. Outside dev and test, set `DROPZONE_ORIGIN` to the exact trusted HTTPS origin and use TLS.

### Verify the room UI

1. Create a room with a short custom lifetime. Copy its invitation link. The QR encodes that same URL locally. A loopback URL only works on the hosting computer.
2. Open the invitation in a separate private browser session. Check that the five letters appear in the form and the fragment disappears from the address. Press **Join room** and refresh. Both windows should show two members within about eight seconds. A direct room URL alone grants no access.
3. Exchange a chat message, refresh to check history, confirm Files remains unavailable, then leave as the guest. Close the room as its creator. Try the old invitation again. The API deliberately gives the same response for expired and unknown codes.
4. Create another room for one minute and leave it open. Check the expired page and reload the original room URL to confirm server enforcement.

**Terminal 3** — check direct and proxied results.

```powershell
$headers = @{ Accept = 'application/json' }
Invoke-RestMethod http://127.0.0.1:18080/api/v1/health -Headers $headers
Invoke-RestMethod http://127.0.0.1:5173/api/v1/health -Headers $headers
```

Both should return status UP. The [health contract](docs/api-contract.md) documents failure responses. For a manual recovery check, stop the backend with Ctrl+C, retry in the browser, then restart it and retry. Do not expose this HTTP development setup to a network.

## Build and test

Use JDK 21. The full integration profile needs a running Docker engine and downloads isolated test images. It does not use the Compose database. For backend tests without Docker, omit `-Pintegration`. On Linux use `sh mvnw` in place of `.\mvnw.cmd`.

```powershell
Set-Location D:\DropZone\backend
.\mvnw.cmd -B -ntp -Pintegration verify
Set-Location ..\frontend
npm.cmd ci
npm.cmd run lint
npm.cmd run format:check
npm.cmd test
npm.cmd run build
```

The backend artifact is `backend/target/dropzone-0.1.0-SNAPSHOT.jar`. To run the packaged server instead of the Maven development command, run `java -jar target/dropzone-0.1.0-SNAPSHOT.jar --spring.profiles.active=dev` from `backend`. Vite writes `frontend/dist`. Use `npm.cmd run preview` inside `frontend` with the development server stopped to check the compiled UI.

## Stop and resume

Stop both application terminals with Ctrl+C. The following commands preserve the database and broker volumes.

```powershell
Set-Location D:\DropZone
docker compose --env-file .env -f infrastructure/compose.yaml down
# On the next run
docker compose --env-file .env -f infrastructure/compose.yaml up -d --wait --wait-timeout 180
```

## Repository map

- `backend/` contains the Java 21 Spring Boot modular monolith, Maven Wrapper, dev configuration and test-only profile.
- `frontend/` contains React and TypeScript pages, shared components, room hooks, Axios services, the Vite proxy and component tests.
- `infrastructure/` contains local Compose services. `cloud-labs/` is reserved for approved exercises.
- `scripts/` contains local setup utilities. `docs/` separates the target design from the [current local profile](docs/deployment-design.md).
- `.github/workflows/verify.yml` defines build and test jobs without cloud credentials or deployment.
