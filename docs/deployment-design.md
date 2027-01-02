# Local development and manual deployment

## Current local setup

Follow the [Windows startup instructions](../README.md#start-the-applications). The current Compose file runs MySQL 8.4 and RabbitMQ 4.2 with persistent volumes and loopback ports. Keep the development servers separate.

| Process | Local endpoint | Current purpose |
| --- | --- | --- |
| Vite | http://127.0.0.1:5173 | React development and proxy for `/api/v1/` and `/ws` |
| Spring Boot dev | http://127.0.0.1:18080 | REST and public aggregate health. Set SERVER_PORT in both terminals to override the backend port. |
| MySQL | 127.0.0.1:3306 by default | Application data, UTC and Flyway V1/V2 followed by Hibernate validation |
| RabbitMQ | 127.0.0.1:5672 by default | Local broker and default Actuator dependency. Room operations do not currently publish work. |

Use the dev profile only on loopback. The current JAR has no packaged React site. Phase 6 adds Vite WebSocket upgrade forwarding to Spring at `/ws` without changing the browser origin. Phase 7 uses a dedicated private filesystem root in development. No local object server, cloud credentials or S3 emulator is required. Keep it separate from the checkout's public assets and persist it across restarts when testing cleanup.

The test profile is limited to test resources. The isolated web tests exclude database and broker auto-configuration. The Maven integration profile uses temporary containers with dynamic credentials. A test-only migration creates a probe table in disposable MySQL and verifies that a repeat migration applies no changes. The application JAR excludes the probe. Flyway 11.20.3 is pinned for MySQL 8.4 compatibility because the Spring Boot default warned about the database version. The CI workflow verifies both builds without AWS access.

## Phase 9 release packaging

Build React with the locked frontend dependencies in a build stage. Copy the **contents** of `frontend/dist` into the generated Spring classpath `static/` directory before the executable JAR is packaged. Do this in build output or a temporary build stage, leaving source directories clean. Include the resulting JAR and Java 21 runtime in the final non-root application image. Keep Node, Vite, build credentials, certificates and uploaded data out of the image. Check that index.html and its referenced assets belong to the same revision.

Create a release Compose configuration separate from local development, with exactly three long-running containers on one EC2 host.

```mermaid
flowchart LR
    Browser -->|HTTPS and WSS on 443| App
    subgraph EC2[Single EC2 instance]
        App[DropZone with React and Spring Boot]
        App -->|Private 3306| DB[(MySQL)]
        App <-->|Private 5672| MQ[RabbitMQ]
    end
    App -->|TLS with temporary IAM credentials| Bucket[(Private S3)]
```

| Container | Release responsibilities |
| --- | --- |
| DropZone | Publish host 443 to a proposed unprivileged TLS port 8443. Serve React, REST and STOMP. Run scheduler, AMQP producer and listener here. |
| MySQL | Private service name, persistent encrypted host volume, UTC and non-root application account. No published database port. |
| RabbitMQ | Private service name, durable volume, restricted user and permissions. No published broker or management port. |

Use internal service names for DB_URL and RABBITMQ_HOST. A container's loopback points to itself. Provide MYSQL_USER, MYSQL_PASSWORD, RABBITMQ_PORT, RABBITMQ_DEFAULT_USER, RABBITMQ_DEFAULT_PASS and DROPZONE_ORIGIN securely at runtime. Keep root initialization credentials in the database service only. The local .env template alone does not configure the release. Supply TLS material via a read-only private mount. Define storage, region and TLS settings in their implementation phases. Keep public use disabled until verified.

Wait for healthy dependencies with bounded retries. Preserve Flyway validation, health checks, resource limits, restart policies and log rotation. Verify the application checks its own TLS endpoint appropriately. Database loss denies protected access. Broker loss leaves access checks active and cleanup recoverable. Storage loss must fail transfers safely. One host is a single point of failure. Choose capacity from measured JVM, database, broker and transfer peaks.

## HTTPS and routing

Terminate TLS directly in Spring Boot. Use a controlled DNS name, a trusted renewable certificate, TLS 1.2 or newer and a documented renewal and reload or restart procedure. Verify certificate expiry monitoring and renewal before launch. Keep plaintext HTTP closed. Enable HSTS after validation. Permit inbound public HTTPS only and restrict administration to approved operators. Ignore untrusted forwarded headers.

The deployed browser uses one origin. Use relative REST URLs under `/api/v1/` and derive `wss://<current-host>/ws` from the page origin. Supply the exact HTTPS origin to Spring. Enforce Secure host-only cookies, CSRF and Origin checks, including authenticated socket upgrade and CONNECT. Never trust a successful page load as room authorization.

| Request | Planned Spring handling |
| --- | --- |
| GET or HEAD for /, /index.html and existing build assets | Public shell and files from static resources. Revalidate index.html and cache only fingerprinted public assets long term. |
| HTML navigation to /create, /join, /rooms/{id}, /expired or /status | Internally forward to /index.html, preserving the address. React Router renders the page, validates route parameters and fetches protected data separately. The invitation fragment stays client-side. |
| Unknown UI route | React's wildcard handles client navigation. An unrecognized direct path may return a server 404. Keep an explicit list of supported deep links and update it with App.tsx. |
| /api/**, /ws and descendants, management or error paths, missing assets, non-navigation requests and writes | Preserve endpoint handling, denials and real error statuses. Never return the SPA shell as an API, upgrade or asset fallback. |

SecurityConfiguration currently permits public GET health and denies other unmatched requests. Preserve RoomApiSecurity and its SessionFilter. The /ws upgrade now uses the session filter and exact Origin checks. Phase 9 must explicitly permit intended shell and asset reads and the index forward only. Avoid a blanket permit-all rule or catch-all controller. Check denial of unrelated Actuator endpoints and private paths. Keep uploaded files outside all static locations.

Apply request size limits, timeouts, concurrency controls, socket heartbeat handling and security headers directly in the application. Limit raw uploads to 10,000,000 bytes with smaller JSON limits. Count actual streamed bytes, bound buffers and abort revoked streams. Disable caching of protected content. Verify boundary sizes and expiry during transfer over TLS.

## Phase 10 manual AWS deployment

These are planning steps only. Obtain explicit approval before provisioning or incurring charges. CloudFormation and further GitHub Actions automation remain optional. The existing verification workflow uses no cloud credentials and performs no deployment.

1. Agree on region, spending ceiling, monitoring, DNS, certificate ownership, retention and teardown date. Review a specific immutable release image, compatibility of migrations and rollback options.
2. Manually prepare one EC2 instance, encrypted storage, restricted security group and instance role. Run Docker and Compose on the host. No managed database, managed broker, CDN, load balancer or additional application host is required.
3. Configure a dedicated private S3 bucket with Block Public Access, disabled ACLs, default encryption and TLS-only access. Avoid object lock, replication and retained versions for temporary data. Lifecycle expiration beyond room lifetime is a secondary safeguard. Verify object absence through the application cleanup path.
4. Use temporary EC2 instance profile credentials through AWS SDK v2. Require IMDSv2, verify container access for DropZone, and block metadata access from database and broker containers. Scope ListBucket to the rooms prefix and GetObject, PutObject and DeleteObject to that prefix. Keep provisioning rights separate.
5. Install protected runtime configuration, mount certificates and start the three services privately. Verify migration and health, then validate HTTPS, direct React refresh, cookie isolation, WSS reconnect, mediated S3 transfers, expiry and failed cleanup recovery before admitting users. Roll back only to a schema-compatible image. On restore, check deadlines and resume recovery before serving traffic.
6. Monitor host resources, disk, sanitized errors, certificate validity, failed transfers, oldest expired room and retry backlog. Alert on prolonged cleanup beyond the proposed healthy 15-minute target. Use short retention and avoid private payloads. Document backup, database log and snapshot retention. Loss of the only disk can lose active rooms.

## Cost controls and shutdown

Estimate host hours, public IP, storage, requests, egress, DNS, telemetry and snapshots. Alerts alone do not stop charges. Use local verification by default. For separately approved teardown, stop accepting new rooms, drain expiry and cleanup, verify retained data and check for residual costs. Obtain authorization before deleting resources or data. Stopping compute alone can leave costs and prevent required cleanup.
