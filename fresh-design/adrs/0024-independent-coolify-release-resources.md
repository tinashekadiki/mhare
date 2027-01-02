# ADR 0024. Independent Coolify release resources

Author: Tinashe K

## Decision

The eMhare Test deployment keeps its edge, backend, database and supporting services in separate Git-backed Raw Compose resources. Each joins a dedicated external Docker network on the Events host. PostgreSQL 18 runs in a manual database-only resource. ClamAV, Docling and eMhare's Eureka registry run in a separate manual resource. The twelve service databases retain their individual Flyway histories.

The Coolify server hosting UniAdmin supplies Keycloak, RabbitMQ and RustFS. eMhare uses its existing realm, a dedicated broker user and virtual host, and scoped credentials for its own buckets. Cross-host AMQP and S3 traffic uses a restricted encrypted private link. Local Docker DNS and bridge networks are host-specific. Registration-number searches use the Valkey store selected in ADR 0010. The College handoff maintains one private, password-protected Valkey on the backend network across worker replacements. Only the services with registration lookups mount its credential read-only. A handoff must establish the store before starting a new worker. Loss of the store blocks protected lookups while unrelated operations remain available.

## Consequences

A portal release can replace the edge without interrupting API processes, identity or storage. Replacing a single-replica resource still interrupts its own requests. Loss of the private link affects broker and object operations. The all-in-one deployment remains available during migration. Transfer ownership only after rehearsing restore, draining pending work and verifying the destination data.
