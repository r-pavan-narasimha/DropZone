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
| Backend | Java 21 LTS, Spring Boot, Maven, Spring Web, Spring Security, Spring Data JPA, Hibernate, Spring WebSocket with STOMP, Spring AMQP, Spring Task Scheduling, Jakarta Bean Validation, Spring Boot Actuator |
| Database | MySQL with Flyway database migrations |
| Messaging | Spring simple STOMP broker for browser events, RabbitMQ for cleanup |
| File storage | Private local filesystem in development and private AWS S3 with AWS SDK for Java v2 in the cloud. Spring Boot mediates both directions. |
| Infrastructure and delivery | Docker and Docker Compose on one manually configured AWS EC2 instance with IAM |
| Testing | JUnit 5, Mockito, Testcontainers, React testing tools, integration and concurrency tests |

## Architecture and code quality

- Build a modular monolith. Keep a single Spring Boot application. Do not introduce microservices, Redis, Kafka or Kubernetes.
- Run Vite and Spring Boot separately on loopback during development. For deployment, package the Vite build as Spring Boot static resources. Serve HTTPS directly from Spring with same-origin REST and WSS. Limit React Router fallback to public browser navigation. Preserve API errors, socket upgrades and missing asset responses.
- Keep the simple STOMP broker, Spring scheduler, Spring AMQP producer and cleanup listener in that application. Use one durable topic exchange and one primary cleanup queue with bounded retries. Recover unfinished work from MySQL at startup and periodically. Preserve existing transactional outbox writes and migrations. A relay is optional only after reliable recovery is implemented and tested.
- Preserve room locking, storage reservations and their transaction boundaries. Enforce the same authorization, expiration and stream limits for local files and S3. Keep upload bytes outside public resources.
- Deploy manually with three containers (application, MySQL and RabbitMQ) on one EC2 host. Require HTTPS for public use. Keep infrastructure automation and hosted CI optional. Preserve the existing verification workflow. See [deployment design](docs/deployment-design.md).
- Follow the [roadmap](docs/development-plan.md). Phases 1–5 cover the current baseline. Phase 6 covers real-time communication, 7 file sharing, 8 cleanup, 9 verification and Docker packaging, and 10 approved manual AWS deployment and final documentation. Wait for explicit scope before starting each phase.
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
