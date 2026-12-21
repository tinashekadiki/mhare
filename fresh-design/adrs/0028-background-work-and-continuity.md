# ADR 0028. Background processing and TEST service continuity

Author: Tinashe K

Status: Accepted

## Decision

The owning service accepts expensive report and assessment work, returns a job reference and executes the work in the background. The browser can leave the page. Status and results require the caller's permissions and job scope on each read. Bind work to the initiating identity, preserve the business audit and keep state transitions safe across concurrent workers. Recover interrupted claims and expire transient report data. Never repeat a write because a browser poll failed.

Show queued, working, finished and failed states in the shared portal. Display measured totals where known and use an indeterminate indicator otherwise. Expose changes to assistive technology. Fetch histories separately from record summaries and page them within their parent and permission scope.

## TEST release contract

Extend ADR 0025 for the College Compose resource. Its build must prepare a private set of workers outside the Compose project before Coolify replaces the project. Use the same service settings and database owners, unique discovery hostnames, immutable images, and no public ports. Gate removal on application readiness, registry membership and discovery propagation. Drain old registrations and retain serving capacity through the handoff. Repeat these checks for the final Compose workers before retiring the temporary set. If a check fails, keep the viable workers available and fail the release. Require backwards-compatible database and HTTP contracts during overlap. Keep the gateway, discovery server and storage outside this replacement.

Database claims, idempotency and ownership checks apply during overlap. This protects planned deployments. Hardware loss or simultaneous failure of the shared gateway and database requires separate recovery.
