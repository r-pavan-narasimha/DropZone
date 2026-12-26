# DropZone

**Share now. Disappear later.**

Phase 4 provides [anonymous sessions and room management](docs/api-contract.md) on the [MySQL persistence layer](docs/database-design.md). The browser UI is still the connection-status page. The [two-client PowerShell example](docs/api-contract.md#example-with-two-clients) exercises the backend. Chat, file transfer and cleanup delivery are deferred. See the [architecture](docs/architecture.md), [phase plan](docs/development-plan.md) and [project rules](AGENTS.md).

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

Open [the status page](http://127.0.0.1:5173/). Press **Check again** to refresh. Vite proxies `/api/v1/`. Use exactly `http://127.0.0.1:5173` as the local origin for room writes. The health endpoint remains public. Local HTTP cookies are for loopback development only. Outside dev and test, set `DROPZONE_ORIGIN` to the exact trusted HTTPS origin and use TLS.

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
- `frontend/` contains the React and TypeScript status UI, Vite proxy and component tests.
- `infrastructure/` contains local Compose services. `cloud-labs/` is reserved for approved exercises.
- `scripts/` contains local setup utilities. `docs/` separates the target design from the [current local profile](docs/deployment-design.md).
- `.github/workflows/verify.yml` defines build and test jobs without cloud credentials or deployment.


---

## AGENTS.md

The content below is a copy of [AGENTS.md](AGENTS.md). Update both when the instructions change.

# DropZone

*Share now. Disappear later.*

These instructions apply throughout this repository. Approach the work as a senior full-stack engineer, cloud architect, and security-conscious backend developer.

DropZone is an academic cloud computing project for account-free, temporary communication and file sharing. Participants create or join rooms, chat in real time, and exchange files. Rooms become inaccessible at expiration. Server-side cleanup follows.

## Working agreement

1. Inspect the repository, working tree, relevant code, and project documentation before modifying files.
2. Preserve existing working functionality and unrelated changes.
3. Follow this file and the project documentation. Surface conflicts before proceeding with affected work.
4. Implement only the requested phase. A requirement listed here does not authorize implementation in the current phase.
5. Do not silently change architectural decisions. Explain proposed changes and obtain agreement before departing from the specified architecture or stack.
6. Use stable, mutually compatible dependency versions. Avoid unnecessary dependencies.
7. Write tests for new functionality, including relevant failure and concurrency cases.
8. Run the tests and builds relevant to the phase.
9. Report actual results. Never claim a test or build passed without evidence.
10. Clearly identify commands that failed or could not be executed, explain why, and state what remains unverified.
11. Update relevant documentation after each phase.
12. Obtain explicit approval before deploying infrastructure or incurring cloud charges.
13. Do not commit or push changes unless requested.
14. Leave no placeholder implementations or unresolved TODOs in completed functionality.

## Product requirements

- Use anonymous session-based authentication and randomly assigned anonymous participant names. Provide no account registration or login forms.
- Support room creation and joining through unique five-letter invitation codes and QR-code invitations.
- Support real-time messaging, message history, reconnection, live participant presence, and a room expiration countdown.
- Support file uploads and authorized downloads.
- Allow shorter configurable room lifetimes. Enforce all limits on the server, including under concurrent requests.

| Limit | Maximum |
| --- | --- |
| Participants per room | 10 |
| Room lifetime | 24 hours |
| Message length | 2,000 characters |
| Individual file size | 10 MB (10,000,000 bytes) |
| Cumulative file storage per room | 100 MB (100,000,000 bytes) |

Use decimal MB throughout. One MB equals 1,000,000 bytes.

## Technology stack

| Area | Technologies |
| --- | --- |
| Frontend | React, TypeScript, Vite, Tailwind CSS, React Router, Axios, STOMP.js |
| Backend | Java 21 LTS, Spring Boot, Maven, Spring Web, Spring Security, Spring Data JPA, Hibernate, Spring WebSocket with STOMP, Spring AMQP, Jakarta Bean Validation, Spring Boot Actuator |
| Database | MySQL with Flyway database migrations |
| Messaging | RabbitMQ |
| File storage | Amazon S3 with AWS SDK for Java v2. Use S3-compatible local storage for development if needed. |
| Infrastructure and delivery | Docker, Docker Compose, Nginx, AWS EC2, AWS IAM, AWS CloudWatch, AWS CloudFormation, GitHub Actions |
| Testing | JUnit 5, Mockito, Testcontainers, React testing tools, integration and concurrency tests |

## Architecture and code quality

- Build a modular monolith. Do not introduce microservices, Kafka, or Kubernetes.
- Prefer feature-based packages. Separate controllers, services, repositories, entities, DTOs, and configuration within the relevant boundaries.
- Use constructor-based dependency injection, meaningful names, and readable, maintainable code. Avoid unnecessary lambda expressions when a simpler alternative reads more clearly.
- Use UTC timestamps for server-side time calculations. Use database transactions wherever consistency requires them.

## Security, expiration, and reliability

- Never rely on frontend validation alone. Verify session identity, room membership, and room expiration on every protected operation, including HTTP requests, STOMP subscriptions and messages, and file transfers.
- Automatically revoke access at expiration, including access through existing connections. Enforce expiration independently of the client countdown and cleanup worker.
- Automatically delete expired room data from server-side storage, including database records and file objects. Make cleanup idempotent and safe to retry after partial failures.
- Handle concurrency, duplicate events, retries, and partial failures. Protect participant and storage limits against races.
- Keep all S3 objects private. Never expose AWS credentials or application secrets.
- Keep private chat content out of application logs and RabbitMQ cleanup events.
- Do not promise complete anonymity or guaranteed deletion of copies already downloaded by participants.

## End-of-phase report

Include each item below. Mark inapplicable checks explicitly and explain why.

1. Summary of implementation and scope.
2. Files created or modified.
3. Architectural decisions and their rationale.
4. Commands executed and any commands that could not run.
5. Test and build results.
6. Known limitations and remaining verification gaps.
7. Manual verification instructions.
8. Suggested Git commit message.
