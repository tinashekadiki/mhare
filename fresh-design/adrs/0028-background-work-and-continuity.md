# ADR 0028. Background processing and TEST service continuity

Author: Tinashe K

Status: Accepted

## Decision

The owning service accepts expensive report and assessment work, returns a job reference and executes the work in the background. The browser can leave the page. Status and results require the caller's permissions and job scope on each read. Bind work to the initiating identity, preserve the business audit and keep state transitions safe across concurrent workers. Recover interrupted claims and expire transient report data. Never repeat a write because a browser poll failed.

Show queued, working, finished and failed states in the shared portal. Display measured totals where known and use an indeterminate indicator otherwise. Expose changes to assistive technology. Fetch histories separately from record summaries and page them within their parent and permission scope.

## Catalogue imports

Academic Setup stores each accepted upload in its private PostgreSQL work queue. Keep the same 512 KiB upload and 2,000-row limits. Keep inputs and paged validation results for 24 hours after completion, then remove them. These are temporary processing records. The existing Envers histories remain authoritative for catalogue changes.

Check the dataset permission at submission and again on every status, results, skip or confirmation request. Bind the queue to the requesting audit user ID and carry only that ID into background auditing. Never store bearer credentials. A worker claims one job at a time with a renewable lease. Stale claims can be reclaimed. A lost claim must roll back its catalogue writes. Confirming a reviewed preview creates one apply job, even for simultaneous submissions. Commit the final job outcome and all catalogue changes together. A skipped-duplicates preview is a new review and requires separate confirmation.

Expose the user's tasks in the staff shell across navigation and reloads. Read summary counts without loading files or rows. Retrieve a requested page of results, errors or skipped records only on demand. During rollout retain the original upload endpoints for already open clients.

## Staff task history and downloads

Use a single Tasks drawer in the authenticated staff shell. Combine bounded pages of the caller's imports, admissions reports and exports, registration exports, offer-letter bundles and assessment calculations. Each service searches and pages its own history in descending request order, supplies an unfiltered active count and checks current permissions and ownership on every read. Only contact services the user can access. Show which history is unavailable if one service fails.

A completed report opens the exact saved snapshot. Generating a file requires export permission and a separate explicit action. Download through the gateway or request a fresh authorised document link at click time. Do not put file bytes, signed URLs or credentials in the task list or browser storage. Refreshes and navigation never submit work. Keep existing retention policies and show time limits for temporary outputs.

Student Records accepts the request before preparing the registration snapshot. Claim pending work transactionally and publish through the existing outbox. Documents and Reporting stores temporary merged offer-letter files in object storage, tracks progress and expiry in its private database and removes expired bundles after 24 hours. Retain the published originals and their audits.

## TEST release contract

Extend ADR 0025 for the College Compose resource. Its build must prepare a private set of workers outside the Compose project before Coolify replaces the project. Use the same service settings and database owners, unique discovery hostnames, immutable images, and no public ports. Gate removal on application readiness, registry membership and discovery propagation. Drain old registrations and retain serving capacity through the handoff. Repeat these checks for the final Compose workers before retiring the temporary set. If a check fails, keep the viable workers available and fail the release. Require backwards-compatible database and HTTP contracts during overlap. Keep the gateway, discovery server and storage outside this replacement.

Database claims, idempotency and ownership checks apply during overlap. This protects planned deployments. Hardware loss or simultaneous failure of the shared gateway and database requires separate recovery.
