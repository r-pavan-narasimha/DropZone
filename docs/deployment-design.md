# Deployment design

## Current local setup

Follow the [PowerShell instructions](../README.md). The host-run development profile uses Vite on 127.0.0.1:5173 and Spring Boot on 127.0.0.1:18080 to avoid a local port conflict. The future internal container port remains 8080. Vite proxies `/api/v1/` so browser requests use the same origin. Compose binds MySQL and RabbitMQ to loopback for this host JVM. The application uses the non-root database user. Flyway applies the [V1 and V2 schema](database-design.md) and Hibernate validates it at startup.

The test profile is limited to test resources. The isolated web tests exclude database and broker auto-configuration. The Maven integration profile uses temporary containers with dynamic credentials. A test-only migration creates a probe table in disposable MySQL and verifies that a repeat migration applies no changes. The application JAR excludes the probe. Flyway 11.20.3 is pinned for MySQL 8.4 compatibility because the Spring Boot default warned about the database version. The CI workflow verifies both builds without AWS access.

Development HTTP is loopback only, including the anonymous session and room API. Use the secure cookie default and the target TLS proxy below before any public use. No AWS client is constructed in this phase. Local object storage is deferred until file work, so the local endpoint requirement below applies when storage is enabled. No cloud resources have been provisioned. Explicit approval is required before any deployment or charge.

## Target local topology

Use Docker Compose with a private network. Publish only Nginx on loopback for browser use. Use a locally trusted development certificate so secure cookies and WSS follow the production path. Configure the same paths in development and production.

| Component | Internal endpoint | Responsibility |
| --- | --- | --- |
| Nginx | HTTPS 443 | Serve React routes, proxy API and WebSocket traffic |
| Vite | 5173 in development only | Development assets and hot reload via proxy |
| Spring Boot | 8080 | REST, STOMP, scheduled jobs, AMQP consumers and restricted Actuator probes |
| MySQL | 3306 | Named data volume, UTC, application schema and separate migration permissions |
| RabbitMQ | 5672 | Durable volume, private application vhost and user |
| S3-compatible local service | Provider-specific internal endpoint | Dedicated private development bucket and synthetic data only |

Use AWS SDK for Java v2 with explicit local endpoint, local-only credentials and provider-compatible addressing. Fail startup in local mode if the endpoint is missing. Keep production credential fallback disabled locally. Allow a host-run JVM development profile only with loopback-bound dependency ports.

Start healthy database, storage and broker services before application readiness checks. Flyway migrates before Hibernate validates. Retry transient startup failures with bounds. Expose minimal readiness and liveness privately. Database loss denies access. Broker failure leaves expiry enforcement active and outbox work pending. Storage failure degrades transfers and cleanup. Report each condition separately.

## Proposed academic AWS footprint

```mermaid
flowchart LR
    Browser -->|HTTPS and WSS| Edge
    subgraph EC2
        Edge[Nginx and React assets] --> Boot[Spring Boot]
        Boot --> DB[(MySQL volume)]
        Boot --> MQ[RabbitMQ volume]
    end
    Boot -->|TLS with instance role| Bucket[Private S3 bucket]
    EC2 -->|Redacted operational data| Logs[CloudWatch]
```

- One EC2 instance in a public subnet with a security group allowing HTTPS and optional HTTP for redirect or certificate validation only. Restrict administrative access to approved operators. Keep database, broker, application and management ports unpublished. Use encrypted EBS for persistent volumes.
- Build React static assets for Nginx. Run the same modular monolith, MySQL and RabbitMQ via Compose. Use restart policies, log rotation and resource limits. Size the host from measured JVM, database, broker and transfer peaks. Host failure interrupts service. This proposal provides no high availability.
- Provision a dedicated private S3 bucket with Block Public Access, disabled ACLs, default encryption and TLS-only access. Use an unversioned bucket without object lock or replication for temporary data. Verify complete deletion. A lifecycle rule for old objects is only a fallback beyond maximum room lifetime. See [S3 access controls](https://docs.aws.amazon.com/AmazonS3/latest/userguide/Welcome.html).
- Use an [EC2 instance profile](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/iam-roles-for-amazon-ec2.html) and temporary credentials. Require IMDSv2. Test container access from the backend and block metadata access from unrelated containers. Scope ListBucket to the rooms prefix and GetObject, PutObject and DeleteObject to objects beneath it. Grant only needed telemetry writes. Keep deployment permissions separate.
- Use CloudFormation for network, compute, role, storage, alarms and retention settings. Review change sets and deletion policies before execution. Keep domains, TLS private keys and runtime secrets outside templates and build output.

## HTTPS and routing

Use a controlled DNS name and a trusted renewable certificate. Automate renewal with validation, expiry alarms and Nginx reload. Enable TLS 1.2 or newer. Redirect HTTP to HTTPS and enable HSTS after validation. Pass the original host and replace untrusted forwarded headers.

Route `/api/v1/` to Spring and `/ws` with HTTP/1.1 Upgrade and Connection headers. Set idle timeout above heartbeat tolerance. Never route failed API requests to the SPA fallback. Serve remaining application routes through index.html. Set the raw upload body cap to exactly 10,000,000 bytes, with smaller JSON limits. Disable request and response buffering and caching for transfers. Test cancellation, length forwarding and the exact boundary through Nginx.

## Delivery and operations

1. GitHub Actions should run locked frontend installation, type checks, React tests, Vite build, Maven verification and container integration tests with synthetic data. No AWS credentials in pull-request jobs.
2. Produce immutable release images tied to a reviewed revision. Validate Compose and CloudFormation offline. A separate approved deployment step reviews migration compatibility, updates services and verifies health, reconnect and cleanup. No automatic cloud apply on push.
3. Roll back to the previous image only if schema-compatible. Prefer additive migrations and a tested forward repair for incompatible schema changes. A restart loses live presence. Clients resubscribe and recover persisted history.
4. Collect CloudWatch host utilization, disk, application failure rate, active transfers, outbox lag, oldest expired room and DLQ depth. Alarm on sustained resource pressure, any dead letters and cleanup beyond 15 minutes. Keep short explicit log retention and low-cardinality dimensions.
5. Proposed demo retention excludes long-lived chat backups. Confirm database log, snapshot and volume retention before using real data. A restore must run expiration checks and cleanup before serving traffic. Loss of the only disk can lose active rooms.

## Cost controls and shutdown

Before approval, estimate regional instance hours, public IPv4, EBS, S3 requests and storage, egress, DNS, telemetry and snapshots. Agree a spending ceiling, alerts and teardown date. Alerts alone do not stop spending. Avoid idle load balancers, NAT gateways and extra hosts for this single-node demonstration.

Use local tests by default. For an approved teardown, block new rooms, let existing deadlines pass, drain cleanup and check bucket contents and retained volumes before authorized stack removal. Check for residual addresses, snapshots, buckets, logs and DNS charges. Stopping compute alone is insufficient. Never schedule shutdown that silently prevents required cleanup.
