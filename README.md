# eMhare

Author: Tinashe K

eMhare is a higher-education administration platform for the full student lifecycle: institutional setup, admissions, student records, registration, finance, assessment, examinations, results, accommodation, dining, official documents, and notifications.

This repository contains the fresh split-service implementation. The CakePHP application in `sparse-emhare/` is a read-only requirements baseline, not the application to run or extend.

## Start here

Use this path when setting up a development environment for the first time:

1. [Install the prerequisites](#prerequisites).
2. [Configure and start the infrastructure](#1-configure-the-local-environment).
3. [Build and start the backend](#3-build-the-backend).
4. [Create the first system administrator](#5-create-the-first-system-administrator).
5. [Start the required portal](#6-start-the-frontends).
6. [Verify the environment](#7-verify-the-environment).

## Architecture at a glance

```text
Admin, applicant, and student browsers
                  |
          Nuxt applications
                  |
      API Gateway :8080 + Keycloak :8099
                  |
  +---------------+----------------+----------------+
  | Core | Academic | Admissions | Finance | Student |
  | Assessment | Exams | Accommodation | Dining      |
  | Documents/Reporting | Notifications              |
  +---------------+----------------+----------------+
                  |
  Service-owned PostgreSQL databases, RabbitMQ,
  Valkey, and S3-compatible RustFS object storage
```

Each service owns its database and Flyway migration history. Services exchange data through APIs and events; they must not write directly to another service's database.

## Prerequisites

Install the following tools:

| Tool | Required version | Purpose |
| --- | --- | --- |
| JDK | 21 | Spring Boot services and Maven tests |
| Maven | 3.9 or newer | Backend build and service startup |
| Node.js | 24.11.0 recommended | Nuxt applications and Nx workspace |
| npm | 11 or newer | Frontend dependencies and scripts |
| Docker Desktop or Docker Engine | Current supported release | PostgreSQL, Keycloak, RabbitMQ, Valkey, RustFS, and Testcontainers |
| Docker Compose | Compose v2 or newer | Local infrastructure orchestration |
| curl | Current release | Health checks |

The repository pins Node.js in `.nvmrc` and `.node-version`.

Confirm the toolchain before continuing:

```bash
java -version
mvn -version
node --version
npm --version
docker --version
docker compose version
```

`java -version` and the Java version reported by Maven must both be 21. On macOS, select JDK 21 with:

```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
export PATH="$JAVA_HOME/bin:$PATH"
```

If you use `nvm`, select the repository's Node.js version with:

```bash
nvm install
nvm use
```

## Local development tutorial

### 1. Configure the local environment

From the repository root, create the local environment file:

```bash
cp .env.example .env
```

The supplied values are development defaults only. Do not reuse them in a shared, test, staging, or production environment.

Docker Compose reads `.env` automatically. If you change values that are also consumed by a Spring service, export them in every terminal used to start that service:

```bash
set -a
source .env
set +a
```

### 2. Start PostgreSQL, Keycloak, RabbitMQ, Valkey, and RustFS

```bash
make infra-up
```

This also starts Prometheus on [127.0.0.1:19090](http://127.0.0.1:19090).
The host launcher and Docker services send Micrometer metrics over OTLP/HTTP.
Standalone JVMs default to the local receiver. To use a different metrics endpoint,
set `MANAGEMENT_OTLP_METRICS_EXPORT_URL` or `OTEL_EXPORTER_OTLP_METRICS_ENDPOINT`.
Spring Boot gives the OpenTelemetry endpoint precedence if both are set.
Maven test contexts do not push metrics.

Verify the containers:

```bash
docker compose ps
docker compose exec postgres pg_isready -U postgres -d emhare_admin
curl -fsS http://localhost:8099/realms/emhare/.well-known/openid-configuration
```

The PostgreSQL initialization script creates one private database for each service. It runs only when the PostgreSQL data volume is created for the first time.

### 3. Build the backend

Install the parent project and shared service library into the local Maven repository:

```bash
mvn -DskipTests install
```

Every business service validates its schema and applies its own pending Flyway migrations when it starts.

### 4. Start the backend services

For the smallest working admin environment, open three terminals and run:

```bash
# Terminal 1
mvn -f services/core-identity-service/pom.xml spring-boot:run
```

```bash
# Terminal 2
mvn -f services/api-gateway/pom.xml spring-boot:run
```

```bash
# Terminal 3
npm install
npm run admin:dev
```

You can now open [http://localhost:3000](http://localhost:3000). Continue with the first-operator setup below before signing in.

For complete end-to-end workflows, start every domain service in its own terminal. Start the API Gateway after the domain services:

```bash
mvn -f services/core-identity-service/pom.xml spring-boot:run
mvn -f services/academic-setup-service/pom.xml spring-boot:run
mvn -f services/admissions-service/pom.xml spring-boot:run
mvn -f services/finance-service/pom.xml spring-boot:run
mvn -f services/student-records-service/pom.xml spring-boot:run
mvn -f services/assessment-results-service/pom.xml spring-boot:run
mvn -f services/exams-timetabling-service/pom.xml spring-boot:run
mvn -f services/accommodation-service/pom.xml spring-boot:run
mvn -f services/dining-service/pom.xml spring-boot:run
mvn -f services/documents-reporting-service/pom.xml spring-boot:run
mvn -f services/notifications-service/pom.xml spring-boot:run
mvn -f services/api-gateway/pom.xml spring-boot:run
```

Do not paste that block into one terminal: each command is a long-running process.

### 5. Create the first system administrator

The imported `emhare` realm contains roles and clients but intentionally contains no personal user account.

1. Open [http://localhost:8099/admin](http://localhost:8099/admin).
2. Sign in with the local Keycloak bootstrap credentials from `.env`. The defaults are `admin` / `admin`.
3. Select the **emhare** realm.
4. Open **Users**, choose **Create new user**, and enter the operator's username and email.
5. Enable **Email verified** and save the user.
6. Open **Credentials**, set a password, and turn **Temporary** off.
7. Open **Role mapping**, choose **Assign role**, and assign the `system-admin` realm role.
8. Sign in at [http://localhost:3000](http://localhost:3000).

The first authenticated request to `/api/core/me` synchronizes the Keycloak identity into the Core Identity service. The `system-admin` realm role grants the initial operator access to governed setup screens. After changing a Keycloak role, sign out and sign in again so the new role is included in the access token.

### 6. Start the frontends

Install frontend dependencies once:

```bash
npm install
```

Run each required application in a separate terminal:

| Application | Command | URL |
| --- | --- | --- |
| Admin portal | `npm run admin:dev` | [http://localhost:3000](http://localhost:3000) |
| Applicant portal | `npm run applicant:dev` | [http://localhost:3001](http://localhost:3001) |
| Student portal | `npm run student:dev` | [http://localhost:3002](http://localhost:3002) |
| UI workbench | `npm run workbench:dev` | [http://localhost:3003](http://localhost:3003) |

All browser API traffic must go through the API Gateway at `http://localhost:8080`.

#### Signed-out navigation and Keycloak branding

Set `EMHARE_PUBLIC_ROOT_URL` to the full public gateway address for this environment, including the trailing slash. Use the gateway that serves **Choose your portal**. For a mounted installation the URL path must match the portal build's `VITE_EMHARE_MOUNT_PATH`. At the domain root leave the mount path empty. For separate development servers use the student portal origin from `.env.example` and set `VITE_EMHARE_STUDENT_PORTAL_URL` if its origin changes.

The public header uses the gateway path. Both applicant buttons keep the admissions page in browser history. Student and staff entry replace their sign-in redirect so Back returns to the gateway. Signed-in workspace links are unchanged.

Local Compose mounts the tracked theme. Set `EMHARE_PUBLIC_ROOT_URL` in `.env` before the first realm import. For an **existing** realm, update the client explicitly. Do not re-import the realm.

1. **Use a persistent theme source.** Local Compose already mounts the Git checkout read-only. For shared Keycloak, [UniAdmin image revision 0a7696a](https://github.com/uzaczw/uniadmin/commit/0a7696a7eb096c72d7bc2a197aec354b0428fb95) packages both `emhare` and `emhare-6c4da46780bb`. Both names contain the same tracked files. Follow the [shared image build and upgrade guide](https://github.com/uzaczw/uniadmin/blob/main/docs/deployment/ip-based-coolify-migration.md#shared-keycloak-image-and-emhare-branding) during approved maintenance. For another Keycloak installation, include the tracked directory in its image at `/opt/keycloak/themes/emhare` or mount it read-only at that path on every replica.
2. **Check the first replacement.** Build from the revision above or a later revision containing the theme before replacing a container that received a manual copy. Reusing an older image loses the copy. Once the image includes the selected theme, subsequent rebuilds and redeployments require no theme installation. Preserve the Keycloak database containing the client settings. Keep the previous working image and theme version for rollback.
3. **Configure the client once.** In the `emhare` realm open **Clients → emhare-web → Settings**. Record the previous Home URL and Login theme. Set **Home URL** (`baseUrl`) to the exact value of `EMHARE_PUBLIC_ROOT_URL`. Keep **Login theme** at `emhare-6c4da46780bb` for the current shared client. Fresh installations can use the realm default `emhare`. Save only this client. Existing callback URLs and web origins must allow this environment. A deployment with a different gateway needs its own client or realm. For rollback, ensure the previous theme is present before restoring the saved settings.
4. Export `EMHARE_PUBLIC_ROOT_URL`, `KEYCLOAK_URL` (Keycloak base address before `/realms`) and `EMHARE_REDIRECT_URI` (registered applicant callback). With dependencies and Playwright Chromium installed, run these checks from the repository root. The second command expects the mounted portals on one origin.

   ```bash
   npx playwright test --config infrastructure/keycloak --workers=1
   npx playwright test --config infrastructure/keycloak/navigation.config.ts
   ```

The checks require no account. They verify the theme, the crest destination, the guide download and browser Back. Password recovery is checked when enabled.

### 7. Verify the environment

Verify the gateway topology and all services:

```bash
make backend-health
```

Expected result: every service is `UP` on its canonical port and Gateway readiness is `UP`. The check explicitly reports a `MISROUTED` service when it is healthy on a common alternate port such as `18084` but the Gateway expects `8084`.

Then verify the browser flow:

1. Open the admin portal.
2. Sign in through Keycloak.
3. Confirm that the Operations workspace loads without a 401 or 403 error.
4. Open **Core Identity** and confirm the synchronized operator appears under **Users**.

## Tracing an eMhare TEST support request

Ask for the **Support reference**, the time with timezone, the portal and the action.
For a background task, ask for the task ID if available. Never ask for a token,
a signed download link, a card number, a document or a browser network dump.

1. In Coolify, open **eMhare Test → eMhare TEST backend on College → Logs**.
   Choose the service handling the action and search for the exact reference.
   Check **eMhare TEST portals on Events → Logs → edge** for the entry point.
   A signed-in portal error shown through the shared API formatter uses the
   response header, falling back to the API problem's correlation ID.
2. An authorised host operator can run this on College for the backend and
   Events for the edge. It reads current eMhare containers and local history,
   joins related request, job and RabbitMQ event IDs, and prints selected JSON
   fields in time order. It does not print raw log messages. Do not grant Docker
   or server access solely for troubleshooting.

   ```sh
   sudo python3 -I -B /var/lib/emhare-support/support_logs.py REFERENCE --since 2h
   ```

3. Follow the same `correlationId` from Events through the College gateway into
   the owning service. Check `service`, `revision`, `instance`, `route`, `status`
   and `durationMs`. The edge reports seconds. An unmatched route can mean
   authentication stopped the call before routing. A dependency status of zero
   means the client did not obtain an HTTP status. Look for `errorType`,
   `causeType` and `origin` on failures. Search the live Finance logs by
   `attemptId` for EcoCash provider outcomes.
4. Follow `background.job` by `jobId` and `messaging.outbox` by `eventId`.
   A pending event with failed attempts is retrying. DEAD needs intervention by
   the owning team. PUBLISHED records broker confirmation. A handled delivery
   can also be an idempotent duplicate. Verify the final business state in the
   owning screen or audit history before any replay or financial action.

| Symptom | First checks |
| --- | --- |
| 401 or 403 | Session expiry, then Core Identity access and scope. Check for permission lookup failures. |
| 400 or 409 | Validation, eligibility, payment clearance or a concurrent edit. Use the portal detail and the authorised case history. |
| 502, 503 or 504 | Edge upstream status, gateway target, dependency time and readiness at the incident time. |
| 500 or failed task | Record the reference, operation, revision and error location. Escalate to the owning service team. |

Each TEST host samples the previous three minutes every minute. The local
history keeps up to 24 hours or 32 MiB of selected diagnostic fields, whichever
limit comes first. It excludes free text and request data such as headers,
query strings and bodies. Identical events collapse into one row. Docker can
still lose the last minute on container removal or more during an outage.
Save relevant records promptly in the restricted incident record.

To check collection, use `systemctl status emhare-support-history.timer` and
`journalctl -u emhare-support-history.service --since "10 min ago"`.
For host setup, install `infrastructure/coolify/support_logs.py` in the
root-owned directory `/var/lib/emhare-support` with directory mode 0700
and file mode 0600. Install the matching `emhare-support-history.service`
and `.timer` in `/etc/systemd/system`. Run `systemctl daemon-reload`,
then `systemctl enable --now emhare-support-history.timer`. The timer runs
independently of application releases. Disabling it stops expiry as well
as collection.

Grafana shows metrics and readiness separately. A green readiness
probe alone cannot confirm payment, notification delivery or a successful write.

## Coolify test deployment at /mhare/

### Independent resources for normal releases

GitHub sends signed pushes to `https://cool.dots.co.zw/webhooks/source/github/events/manual`.
Both active TEST resources track `deploy-test` from the repository root. Set each
Coolify application's `watch_paths` to the **contents** of its file, one glob per
line. Coolify does not read the files automatically. For public Git sources the
dashboard may hide this field. Use the application PATCH API with only
`watch_paths`, then GET the same resource and compare the saved lines.

| TEST application | Raw Compose file | Watch paths |
| --- | --- | --- |
| eMhare TEST backend on College | `docker-compose.coolify.college.yml` | [College inputs](infrastructure/coolify/college.watch-paths) |
| eMhare TEST portals on Events | `docker-compose.coolify.portals.yml` | [Events inputs](infrastructure/coolify/portals.watch-paths) |

A portal-only push must leave all twelve College services running. A backend-only
push leaves Events running. Both builds use `.dockerignore`. Documentation and
top-level tests alone trigger neither. Keep foundation and retained infrastructure
on manual deployment. Verify the GitHub delivery response for each application.
The unmatched resource reports “Changed files do not match watch paths”.
Manual redeploys and pushes without a commit list bypass this protection.

### Reconcile legacy role assignments on TEST

Before deploying Core Identity, run the read-only [access check](infrastructure/coolify/verify-role-reconciliation.sql) against the TEST Core Identity database. Save the output. For example, with a configured PostgreSQL service entry, run `psql -X -v ON_ERROR_STOP=1 "service=emhare_test_core" -f infrastructure/coolify/verify-role-reconciliation.sql`.

The College handoff and managed worker both load `db/events-test` alongside `db/migration`. Flyway V20.1 runs once. It copies current grants for active, linked accounts only when the system role, scope and permission sets agree and no prior dynamic decision exists. It preserves the original assignment ID and dates, records an audit revision, advances permission epochs and queues eMhare client role synchronisation. Normal installs omit the TEST location. Keep that location enabled on subsequent TEST releases for Flyway validation.

Rerun the check after deployment. Compare account states, original records, direct permissions by user and scope, and pre-existing dynamic assignments. Investigate any changed digest before accepting the release. Check that the new projections reach `SYNCED`. Group memberships and interactive sessions are outside this report.

Compare unmatched roles in **Legacy access** and **Roles and access**. A different permission set or a prior decision, including expiry, requires individual review. Use the approval workflow for changes. Original grants remain effective during transition, so revoking a dynamic grant alone may leave legacy access. Do not delete original records or reset Flyway history during rollback.

### TEST monitoring

Each push to `deploy-test` starts **Verify TEST release** in GitHub Actions. It checks
eGate discovery, the public home response, the portal revision and the twelve
College registrations from outside College. Three consecutive passes are required.
Run `python3 infrastructure/coolify/verify_test_release.py` from a checkout with
full history for a single check. A previous revision is valid only if its watched
build inputs still match HEAD.

If the portals load but the API fails, pause releases. Check the latest GitHub
webhook delivery, eGate discovery and the College gateway before replacing
anything. If the gateway works locally, check the Events relay and both loopback
ports. The edge health check now includes the public API. The static
`/mhare/healthz` route checks NGINX alone. After connectivity recovers, confirm
no handoff is in progress and deploy only the latest missing revision for each
affected resource. Verify the public checks and the signed Admissions probe.

On College, place both monitoring Compose files and `infrastructure/monitoring`
in `/var/lib/emhare-college`. Keep the same project and both files on updates.
Run separately from application deployments. The Grafana password file must be
readable by container UID 472, group 0. It seeds the initial account only.

```sh
cd /var/lib/emhare-college
(umask 027; test -e settings/grafana-admin-password || openssl rand -hex 20 > settings/grafana-admin-password)
docker compose -p emhare-telemetry -f docker-compose.coolify.metrics.yml \
  -f docker-compose.coolify.grafana.yml up -d --wait
install -m 644 infrastructure/monitoring/emhare-grafana.yml /data/coolify/proxy/dynamic/emhare-grafana.yml
```

Sign in as `emhare-admin` at [Grafana](https://cool.dots.co.zw/emhare-grafana/).
Use the overview to open a service or select one on the detail dashboard.
Readiness is probed every 30 seconds independently of minute-by-minute OTLP
exports. Availability covers observed probe samples, including handoffs.
HTTP timing includes internal traffic and health checks. Route breakdowns
exclude Actuator. Provisioned panels are maintained in Git.

The receiver publishes no host port. It retains up to seven days of metrics with
a 1 GiB retention target plus space for active data and the write-ahead log.
For the former Events split deployment, set `EMHARE_METRICS_NETWORK=emhare-test-runtime`
on that host. The combined deployment includes the receiver.

College workers use `http://emhare-metrics:9090/api/v1/otlp/v1/metrics` by default.
Older foundation images using Java directly need that URL in
`MANAGEMENT_OTLP_METRICS_EXPORT_URL` in their service environment files.
After two publication intervals, check for 14 jobs with fresh JVM samples.
During handoff, the same job can have multiple instances.

```sh
docker exec emhare-college-api-gateway-1 curl -fsSG http://emhare-metrics:9090/api/v1/query \
  --data-urlencode 'query=count by (job) (last_over_time(jvm_memory_used_bytes[2m]))'
```

### Events portal standby

Host NGINX owns ports 80 and 443. The primary portal uses `127.0.0.1:18085`.
On a healthy Events installation, confirm port 18086 is free before initial setup. Run
`sh infrastructure/coolify/publish-portals.sh RESOURCE_UUID` on Events with
the portals Compose project UUID. Verify the release manifests on 18085 and 18086 match and check the public
API through both ports. Back up the host configuration. In the existing
`emhare_release_edge` upstream use these entries, keeping the existing routing,
headers and other sites intact.

```nginx
zone emhare_test 64k;
server 127.0.0.1:18085 max_fails=1 fail_timeout=2s;
server 127.0.0.1:18086 backup;
```

Use `proxy_connect_timeout 1s` in the eMhare location. Preserve the default
retry policy for connection errors and timeouts. Never enable retries of
non-idempotent requests. Validate with `nginx -t` before a graceful reload.
Check public traffic again. Restore the previous configuration and reload if checks fail.

Once the standby is verified, use this Events **Custom Build Command** so the
running image can serve requests while Coolify replaces the primary. Keep the
existing Compose start command. The script validates the full commit in the Coolify-generated
image tag and passes it explicitly to the build. The standby uses the current image ID and the
existing private gateway and storage relays. A failed check aborts the build
before replacement. For first installation or disaster recovery with no healthy
primary, use the normal Compose build to bring the primary up first.

```sh
sh infrastructure/coolify/publish-portals.sh RESOURCE_UUID --build-edge
```

Rehearse failure and recovery locally with `infrastructure/coolify/test-portal-failover.sh`.
This checks all three portals with disposable Docker fixtures. It does not stop TEST.

### Historical Events-only deployment

The December 2026 cutover kept the running PostgreSQL 18, ClamAV, Docling and Eureka containers under `emhare-retained-infrastructure` with Auto Deploy off. Their original volumes remain attached. The local RabbitMQ, RustFS and Valkey containers are stopped and their volumes are retained. College now serves eMhare messaging and object storage over the restricted private connection.

For a **new installation**, register four separate Coolify Git applications using branch `deploy-test`, base directory `/`, Raw Compose and the locations below. Assign each a different resource UUID and create the bridge once with `docker network create emhare-test-runtime`. On the existing server, introducing the database or foundation manifest requires a planned transfer from the current owner. PostgreSQL must have exclusive access to its data volume.

| Compose location | What it owns | Release trigger |
| --- | --- | --- |
| `/docker-compose.coolify.database.yml` | PostgreSQL 18 and the existing twelve databases | Deploy once. Auto Deploy off. Manual database maintenance only. |
| `/docker-compose.coolify.foundation.yml` | ClamAV, Docling and eMhare Eureka | Auto Deploy off. Manual scanner, OCR or discovery maintenance. |
| `/docker-compose.coolify.backend.yml` | Gateway and twelve business services | Backend source, shared Java libraries, parent POM, backend Dockerfile or this manifest. |
| `/docker-compose.coolify.edge.yml` | Edge and the three static portals | Portal source, portal packages, npm manifests, edge Dockerfile, NGINX template or this manifest. |

Use the College and Events filters above for current TEST releases.

**Service connections.** Use UniAdmin's persistent Keycloak at the existing realm issuer. Point `EMHARE_RABBITMQ_HOST` and `EMHARE_RABBITMQ_PORT` at the Coolify host's encrypted private link. Use `EMHARE_RABBITMQ_USER`, `RABBITMQ_PASSWORD` and `EMHARE_RABBITMQ_VHOST` (default `emhare`) for a user restricted to that vhost. Set the same `EMHARE_S3_AUTHORITY` (private DNS name or IPv4 address and port, e.g. `storage.internal:9000`, without a scheme or path) on backend and edge. Both use HTTP inside the encrypted link so the proxy preserves the exact signed host and object key. Set `EMHARE_S3_ACCESS_KEY` and `EMHARE_S3_SECRET_KEY` on the backend for the `emhare-official-documents` and `emhare-communications` buckets. Retain the existing application credentials, issuer, Eureka password, DB password and SMTP settings where referenced. The platform currently has no Redis client to reconnect, so the split runs without an eMhare Valkey container.

**First handover.** Disable automatic deployment of the old combined resource first. Confirm both hosts can communicate over the approved private link. From a container on the Events bridge verify AMQP login to the dedicated vhost and S3 object access with the scoped key. On the Events host inspect the live mounts and copy the exact Docker volume names to `EMHARE_POSTGRES_VOLUME` and `EMHARE_CLAMAV_VOLUME`. Keep the original PostgreSQL 18 and scanner images for the handover. Set the recorded official PostgreSQL 18 base-image digest in `EMHARE_POSTGRES_BASE_IMAGE` and scanner digest in `EMHARE_CLAMAV_IMAGE` before deployment. Make the PostgreSQL base-image reference available at build time. For a genuinely empty install, create both named volumes explicitly.

1. Take recoverable database and object backups, record broker queues including dead letters, verify restore and compare Flyway histories. Pre-copy both eMhare buckets to shared RustFS, preserving object keys and metadata.
2. In the switch window quiesce writers, scheduled publishers and consumers in order, drain or explicitly transfer pending messages, run a final object sync and compare key counts and checksums. Stop the old resource while retaining its volumes. Wait for its PostgreSQL process to exit before giving the existing volume to the database resource.
3. Start database, foundation, backend, then edge. Verify the twelve existing databases and migration histories, Eureka registrations, the public API, all three portal sign-ins, a signed download, upload scan/OCR and a broker event. The edge binds to loopback port 18081. Set `EMHARE_EDGE_PORT` for a rehearsal on an alternate loopback port. Run the browser verification below.
4. Record the database and foundation container IDs and start times. Redeploy the edge, then check the same IDs, start times and health. This tests process continuity as well as persistence.

For rollback, quiesce both ends and stop the split resources before starting the recorded combined revision with its original mounts and secrets. Reconcile messages, objects and database writes accepted after the switch first. Keep a compatible database restore point for migrations that the previous release cannot read. Retain the old object and broker volumes until acceptance.

### Releasing the academic catalogue importer

1. Use the previously deployed TEST revision for `QUALITY_BASE_REF` and run `npm run quality` against the isolated acceptance stack. The catalogue browser test signs in as synthetic staff, previews an invalid and a valid CSV, confirms the import and looks up the saved code. The Academic Setup database tests exercise all eight published Excel templates, permissions and transaction rollback.
2. Push the verified commit to `deploy-test`. Check the webhook results for both applications. Check each matching deployment for that revision in Coolify. The importer uses the existing Academic Setup schema and requires no separate database change.
3. Match the Events portal SHA at [the shared TEST release manifest](https://events.uz.ac.zw/mhare/release.json) to the push. Open the [staff guide](https://events.uz.ac.zw/mhare/staff/college-setup-guide/guide.html), check its illustrations and download a workbook. These checks verify portal assets.
4. Sign in with a staff role that can create the chosen dataset and open the appropriate register under **Academic Setup** and use its import action. Preview an unused synthetic code and confirm the page says no records were saved. Check the catalogue independently. Exercising **Import records** creates audited data, so use the isolated acceptance stack for repeatable commit and rollback checks.

### Original combined resource and build settings

The combined resource below is the pre-cutover configuration. Use the split resources above for independent releases.

On the **eMhare Test** server, create a Git-backed Docker Compose application for branch `deploy-test`. Set **Base Directory** to `/` and **Docker Compose Location** to `/docker-compose.coolify.yml`. This resource has its own persistent volumes. PostgreSQL initializes the twelve service databases when its volume is empty.

Set the eight service credentials to **Available at Runtime** and clear **Available at Buildtime**. In **Custom Build Command**, enter the following with the application's Coolify UUID in place of `RESOURCE_UUID`. Compose reads harmless values while parsing the build. The default start command reads the real credentials from Coolify.

```sh
docker compose --env-file infrastructure/coolify/compose-build.env --env-file /artifacts/build-time.env --project-name RESOURCE_UUID build --pull
```

Assign the domain **only to the `edge` service**. The Events host runs Nginx on ports 80 and 443. In the existing HTTPS server for `events.uz.ac.zw`, redirect the exact path `/mhare` to `/mhare/` and proxy `/mhare/` to `http://127.0.0.1:18081`. Preserve the full request URI by omitting the trailing slash on `proxy_pass`. The Compose file binds the edge port to loopback so only the host can reach it directly. The existing `/` location serves the UZ Events landing page.

The existing Keycloak realm issuer is `https://egate.uz.ac.zw/realms/emhare`. The public client defaults to `emhare-web`. Register the exact HTTPS sign-in redirects under `https://events.uz.ac.zw` for `/mhare/auth/callback`, `/mhare/applicant/auth/callback` and `/mhare/staff/auth/callback`. The web origin is `https://events.uz.ac.zw` and the post-logout redirect is `https://events.uz.ac.zw/mhare/`. The Compose resource uses the external realm. It starts no Keycloak instance and imports no realm data.

Set the following runtime values in Coolify's environment settings before deploying. Keep secrets out of Git.

| Variables | Purpose |
| --- | --- |
| `POSTGRES_ADMIN_PASSWORD`, `EMHARE_SERVICE_DB_PASSWORD` | Separate PostgreSQL administrator and application credentials for this resource. |
| `RABBITMQ_PASSWORD`, `EUREKA_PASSWORD` | Internal messaging and discovery. Use a URL-safe random value for Eureka. |
| `RUSTFS_ACCESS_KEY`, `RUSTFS_SECRET_KEY` | Private object storage. Signed document downloads use the scoped HTTP proxy under `/mhare/storage/`. |
| `CORE_IDENTITY_KEYCLOAK_CLIENT_SECRET`, `ADMISSIONS_SERVICE_CLIENT_SECRET` | Existing confidential-client secrets. Defaults for the corresponding IDs are `emhare-core-identity-provisioner` and `emhare-admissions-service`. Override their IDs in Compose environment settings if the realm uses different names. |
| `SMTP_*`, `NOTIFICATIONS_DELIVERY_PROVIDER` | Optional outbound notifications. Set the provider to `smtp` and supply the approved test mail server to deliver mail. Keycloak manages its own email settings. |

The three static portals are compiled for the same origin. If overriding `EMHARE_OIDC_ISSUER` or `EMHARE_WEB_CLIENT_ID`, make the public values available at build time and rebuild the edge image. Allow capacity for fourteen JVMs, the database, ClamAV, and Docling, as well as the initial image builds.

**Database compatibility.** The fresh test history applies Admissions' intake-year migration at V11 and Core Identity's institution-profile read permission at V12. The earlier conflicting SQL files are retained byte-for-byte under each service's `src/main/flyway-history/`. Before attaching any pre-existing volumes, compare their Flyway descriptions and checksums with this branch. Do not run Flyway repair or reset an existing application volume to force a match.

After deployment, verify the existing landing page at `/`, then check `/mhare/healthz` (edge) and `/mhare/api/communications/public/home` (gateway and Communications). Run the browser check from a checkout with dependencies and Chromium installed:

```sh
node infrastructure/coolify/verify-portals.mjs https://events.uz.ac.zw/mhare/
```

It checks the public home, API, and the PKCE requests generated by all three portals. Complete one sign-in with a test account to verify token exchange and the return to the original portal. For rollback, redeploy a known compatible commit of this resource and retain its volumes. Schema rollback requires a compatible database backup.

## Run everything in Docker

As an alternative to host processes, run the infrastructure, every backend service, and all three portals as containers:

```bash
make up-docker
```

This stops any Make-managed host processes, starts the infrastructure, applies database migrations, builds the images defined in `docker-compose.services.yml`, waits for every container to become healthy and for the gateway to see every service in Eureka (up to 30 seconds after the last service starts), and runs `make backend-health` and `make frontend-health`. It uses the same host ports as `make up` (admin portal on `3100`), so run one workflow at a time. Only Docker is required on the host; JDK and Node.js are not.

| Command | Purpose |
| --- | --- |
| `make up-docker` | Build and start the complete platform in Docker |
| `make rebuild-docker SERVICE=admissions-service` | Rebuild and restart one container after a code change, without restarting its dependencies |
| `make db-migrate-docker SERVICE=admissions-service` | Apply Flyway migrations with the Flyway image (no host JDK); omit `SERVICE` for all |
| `make status-docker` | Show container status |
| `make logs-docker SERVICE=core-identity-service` | Follow one container's logs; omit `SERVICE` for all |
| `make down-docker` | Stop every container and preserve volumes |

Allocate at least 12 GB of memory to Docker Desktop (**Settings > Resources**). The platform runs fourteen JVMs plus Keycloak, ClamAV, and Docling; with 8 GB the Docker VM runs out of memory and kills containers, especially while images rebuild. Each JVM is capped at a 256 MB heap; override this with `EMHARE_DOCKER_JAVA_OPTIONS`.

Containers reach each other by Compose service name, while browser-facing URLs stay on `localhost`. Services accept tokens issued at `http://localhost:8099` but fetch signing keys from `http://keycloak:8080`. RustFS is also reachable as `rustfs.localhost` so presigned download URLs open in the browser.

If another local project already uses port `8090`, set `DOCUMENTS_REPORTING_HOST_PORT` in `.env` to publish Documents and Reporting on a different host port. The gateway is unaffected, and `make backend-health` checks the configured port.

ClamAV is supervised in this runtime: if the kernel kills `clamd` under memory pressure, the container exits and Docker restarts it, usually within about a minute. Uploads fail with "The malware scanner is unavailable" until then.

### Keycloak email

Keycloak (registration, email verification, password reset) and the Notifications service both send mail with the `SMTP_*` settings in `.env`, and Notifications delivers email when `NOTIFICATIONS_DELIVERY_PROVIDER=smtp`. The defaults deliver to Mailpit; read messages at http://localhost:8025. Containers cannot reach the host as `localhost`, so a `localhost` `SMTP_HOST` is rewritten to the `mailpit` service for Keycloak and, under `make up-docker`, for every backend container; any other host, such as `smtp.gmail.com`, is used as written. `make up` and `make up-docker` apply the settings to the realm; after changing them, run `make keycloak-provisioner-config`, then `make rebuild-docker SERVICE=notifications-service` when running in Docker. Set `KEYCLOAK_SMTP_*` (for example `KEYCLOAK_SMTP_FROM`) only to give Keycloak different values.

### Background service credentials

Calls made without a signed-in user, such as the Admissions workflow advance triggered when the last document is verified, authenticate with Keycloak client credentials (ADR 0015). `make keycloak-provisioner-config` creates the `emhare-admissions-service` client from `ADMISSIONS_SERVICE_CLIENT_SECRET` in `.env`, and `make up-docker` enables it for the `academic-setup-background` client group. Keycloak pins its frontend hostname to `http://localhost:8099` (`KEYCLOAK_PUBLIC_URL`), so tokens that containers request from `http://keycloak:8080` carry the same issuer as browser tokens. To use it under `make up`, set `EMHARE_CLIENT_CREDENTIALS_ENABLED=true` and `EMHARE_CLIENT_CREDENTIALS_GROUP_NAMES=academic-setup-background` for the Admissions service only. Without it, fully verified applications stay at "Review starts automatically".

The admissions user manual and test record is in [docs/admissions/ADMISSIONS-USER-MANUAL.md](docs/admissions/ADMISSIONS-USER-MANUAL.md).

## Service reference

### Backend services

| Port | Service | Database |
| --- | --- | --- |
| 8080 | API Gateway | None |
| 8081 | Core Identity | `emhare_core_identity` |
| 8082 | Academic Setup | `emhare_academic_setup` |
| 8083 | Admissions | `emhare_admissions` |
| 8084 | Finance | `emhare_finance` |
| 8085 | Student Records and Registration | `emhare_student_records` |
| 8086 | Assessment and Results | `emhare_assessment_results` |
| 8087 | Exams and Timetabling | `emhare_exams_timetabling` |
| 8088 | Accommodation | `emhare_accommodation` |
| 8089 | Dining | `emhare_dining` |
| 8090 | Documents and Reporting | `emhare_documents_reporting` |
| 8091 | Notifications | `emhare_notifications` |
| 8092 | Communications | `emhare_communications` |

### Infrastructure

| Port | Component | Local purpose |
| --- | --- | --- |
| 5433 | PostgreSQL 18 | Service-owned databases (remapped from 5432 to avoid clashing with any native/host Postgres) |
| 5672 | RabbitMQ | Integration events and background work |
| 15672 | RabbitMQ management | Local queue inspection; default `guest` / `guest` |
| 6379 | Valkey | Cache and rate-limit foundation |
| 8099 | Keycloak | `emhare` realm and administration console |
| 9000 | RustFS | S3-compatible object API |
| 9001 | RustFS console | Local object-storage administration |

## Database migrations

Database changes are service-owned and migration-only:

- Never edit an existing migration.
- Run `flyway:info` against the target service before creating a migration.
- Add a new, sequentially numbered `V<version>__<description>.sql` file under that service's `src/main/resources/db/migration/` directory.
- Include the required audit fields, optimistic-lock version, soft-delete fields, and matching Envers audit table for every business table.
- Run the target service's migration and integration tests before handing off the change.

Example for Core Identity using the local defaults:

```bash
mvn -f services/core-identity-service/pom.xml flyway:info \
  -Dflyway.url=jdbc:postgresql://localhost:5433/emhare_core_identity \
  -Dflyway.user=emhare_service \
  -Dflyway.password=emhare_dev_password
```

After adding a migration, verify the target module and its dependencies:

```bash
mvn -pl services/core-identity-service -am test
```

## Tests and quality checks

### Backend

The backend test suite uses JUnit 5 and PostgreSQL 18 Testcontainers. Docker must be running.

```bash
mvn test
```

Run one service and its required reactor dependencies with:

```bash
mvn -pl services/student-records-service -am test
```

OpenAPI is generated from each business service's live MVC mappings at `/v3/api-docs`; Swagger UI is available at `/swagger-ui.html`. Both require the `system-admin` role.

### Frontend

```bash
npm run frontend:typecheck
npm run frontend:build
```

Run the complete handoff gate, including backend tests, changed-file Java/Vue formatting, frontend unit coverage, type checks, production builds, changed-code coverage, and Playwright:

```bash
npm run quality
```

Target one application when iterating:

```bash
npm run admin:typecheck
npm run admin:build
```

### Browser tests

Install the Chromium browser once:

```bash
npx playwright install chromium
```

With the infrastructure and backend services running, execute:

```bash
npm run e2e
```

Playwright starts or reuses the admin portal, student portal, and UI workbench. Failed tests retain screenshots, video, and traces under `test-results/`.

### Live workflow verifiers

The scripts in `infrastructure/test/` exercise cross-service workflows and retain local evidence. Their historical default PostgreSQL container name is `emhare-flyway-postgres`; when using this README's Docker Compose stack, override it explicitly:

```bash
POSTGRES_CONTAINER=emhare-postgres \
  ./infrastructure/test/verify_student_self_service.sh
```

Run these scripts only against disposable local development data. Several verifiers intentionally create and retain workflow records for inspection.

## Common development tasks

### Stop the local infrastructure

```bash
make infra-down
```

This stops and removes the containers but preserves the named data volumes.

### Reset all local infrastructure data

```bash
docker compose down -v
```

**Warning:** this permanently deletes the local PostgreSQL databases, Keycloak data, RabbitMQ state, Valkey data, and RustFS objects managed by this Compose project. Use it only when a full local reset is intended.

### Use non-default frontend endpoints

The shared portal shell reads public environment variables directly. Set them before starting a portal:

```bash
export NUXT_PUBLIC_API_BASE=http://localhost:8080
export NUXT_PUBLIC_OIDC_ISSUER=http://localhost:8099/realms/emhare
export NUXT_PUBLIC_OIDC_CLIENT_ID=emhare-web
npm run admin:dev
```

## Troubleshooting

### Maven reports `release version 21 not supported`

Maven is using an older JDK. Check both commands:

```bash
java -version
mvn -version
```

Select JDK 21 and rerun the build.

### The portal shows `/api/core/me: 401`

- Confirm Keycloak is available at `http://localhost:8099`.
- Confirm the API Gateway is available at `http://localhost:8080/actuator/health`.
- Sign out, clear the stale local session if necessary, and sign in again.
- Confirm the portal issuer is `http://localhost:8099/realms/emhare`.

The application must redirect unauthenticated users to Keycloak; a 401 must not be treated as a generic server failure.

### A system administrator receives 403 responses

- Open the user's Keycloak **Role mapping** page in the `emhare` realm.
- Confirm the `system-admin` realm role is assigned.
- Sign out and sign in again to obtain a token containing the role.
- Confirm Core Identity is running on port 8081 and accessible through the gateway.

### PostgreSQL rejects the configured password

The initialization script creates database roles only on the first initialization of the PostgreSQL volume. Changing `.env` later does not change passwords already stored in PostgreSQL.

Either restore the credentials used to create the volume, update the development role deliberately, or reset the local volumes after reviewing the destructive warning above.

### A port is already in use or PostgreSQL reports too many clients

Each domain service uses a bounded Hikari connection pool with a default maximum of `5` connections and `1` minimum idle connection. Override the `EMHARE_DATABASE_*` values from `.env.example` only after sizing PostgreSQL for the combined connection budget of every concurrently running service.

Check for duplicate backend processes before starting another copy:

```bash
lsof -nP -iTCP -sTCP:LISTEN | grep -E ':(300[0-3]|808[0-9]|8090|8091|8099)\b'
```

Stop only the duplicate process. Do not delete databases or volumes to solve a process conflict.

If the portal reports a generic 500 while a service appears healthy, verify the complete route topology:

```bash
make backend-health
```

A `MISROUTED` result means the service was started on a port that differs from the API Gateway route. Stop that one service cleanly and restart it without a `SERVER_PORT` override, or set the matching `<SERVICE>_SERVICE_URL` before starting the Gateway. Do not run a second copy merely to occupy the expected port.

### Keycloak does not reflect a changed realm export

`--import-realm` does not overwrite an existing realm in the Keycloak database. Apply ordinary development changes through the administration console. For a complete disposable reset, remove the Compose volumes only after accepting the data-loss warning above.

### A newly created record is not visible

Registers are paginated. Clear active search/status filters or use the pagination controls. Create and update workflows normally focus the saved record automatically.

## Repository layout

```text
apps/                    Nuxt admin, applicant, student, and UI workbench apps
packages/portal-shell/   Shared UI, authentication, API, and operational components
libraries/service-foundation/Shared Spring security, web, and operational service configuration
libraries/persistence-audit/Shared JPA and Envers audit infrastructure
libraries/integration-contracts/Versioned cross-service event contracts
services/                Independently owned Spring Boot services
infrastructure/          Compose initialization, Keycloak realm, and live verifiers
tests/e2e/               Desktop and mobile Playwright workflows
fresh-design/            Binding requirements, data model, and ADRs
sparse-emhare/           Read-only CakePHP legacy requirements baseline
```

## Engineering rules

- Use `Module`, not `Course`, in new user-facing surfaces.
- Keep transaction base currency in USD. A ZWG transaction requires the effective exchange rate; without one it remains unrated.
- Use Keycloak for authentication and local RBAC/workflow permissions for authorization.
- Send browser API traffic through the API Gateway.
- Use common portal-shell components for tables, pagination, drawers, status display, errors, and confirmation flows.
- Use SweetAlert instead of browser `alert` or `confirm` dialogs.
- Store official outputs as governed documents in S3-compatible storage.
- Preserve audit history, workflow evidence, ownership checks, and optimistic locking.
- Keep commits capability-scoped and stage explicit paths so migrations, contracts, implementation, and verification remain traceable; do not commit unless explicitly requested.
- Do not commit generated secrets, local `.env` files, build output, or test evidence.
- Do not change an accepted architecture decision without a superseding ADR.

## Design and requirements

- [Architecture Decision Records](fresh-design/adrs/README.md)
- [Functional requirements](fresh-design/new-emhare-functional-requirements.md)
- [Core and Admissions data model](fresh-design/core-and-admissions-data-model.md)
- [Legacy requirements and data-model extraction](fresh-design/legacy-requirements-and-data-model.md)

## Maintaining business process help

Sign in before following **Business process help** in any portal. The original college and intake bookmarks open the protected reader. The Documents service authenticates requests for article text, images and printable files. Staff content also requires Core operational access. The private referee invitation remains separate. Staff can browse all topics. Applicants, referees and students see the topics for their portal. A topic can be bookmarked as `/help?topic=intakes`. Add an article anchor such as `#intake` to share a particular task.

Edit the shared catalogue in `services/documents-reporting-service/src/main/resources/handbook/business-help.json`. Each topic names the team responsible for its guidance, the date the instructions were checked against the product, and what to do if the workflow is blocked. Each process has a stable ID, a task title, steps, a completion check and a safe workspace entry point. For private referee invitations and case-specific links, describe how to reach them from the original invitation or register. Never include real invitation tokens, identity data or private documents.

After changing process IDs or workspace routes, run `node scripts/update-business-help-routes.mjs` to refresh the navigation index. It contains route identifiers only. The guides and their media are packaged in Documents outside all public web roots. This protects access through eMhare on TEST. Repository visibility is managed separately.

When a workflow, prerequisite, permission, status or button changes, update its article in the same change. The responsible business team should compare the steps and expected result with a training case and update the review date. Refresh any affected illustrated guide with synthetic or redacted screenshots. A review date records when the guidance was checked and does not imply formal business sign-off. Keep existing topic and process IDs stable so bookmarks continue to work.

The unit suite compares the catalogue with every business page in all three portals and with staff sidebar destinations. Add a help entry for a new workspace, or link a detail route to its existing article. A new step inside an existing screen still needs editorial review. Run `npm run quality` to check the catalogue, search, links and desktop and mobile browser journeys.

Every guide has an HTML reading path. The topic directory lists the step-by-step guides alongside the shorter process articles. Update journey HTML and its approved training screenshots in the relevant handbook folder. Use stable section IDs and keep the contents, previous and next links aligned with their headings. The intake PDF is an optional companion. For the four staff manuals maintained in `docs/guides/*.md`, edit the source and run `python3 scripts/render-business-help-manuals.py` with Pandoc installed. The content test flags a manual whose HTML no longer matches its source revision.
