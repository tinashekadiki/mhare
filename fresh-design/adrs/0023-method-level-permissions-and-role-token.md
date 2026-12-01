# ADR-0023: Method-level assignable permissions and role-only tokens

Author: Tinashe K

Editors: Tinashe D

## Status

Accepted. Amends [ADR-0021](0021-governed-dynamic-capability-authorization.md).

## Context

ADR-0021 introduced governed roles composed from service capabilities. In practice access was still decided three ways:

- many controllers checked fixed Keycloak realm roles (`hasAnyAuthority('ROLE_finance-officer')`), so a system administrator could not grant, for example, "view and create fee structures" to Admissions officers without a code change;
- several services checked capabilities whose codes were never in Core's catalogue, so only the `system-admin` bypass passed them;
- Core kept two grant stores: the classic roles and permissions tab (instant, no approval, free-text codes) and the governed "Roles and access" bundles.

The institution wants every endpoint to carry an assignable permission, roles built from those permissions by the system administrator, new endpoints to become assignable automatically, permissions synced to Keycloak, and access tokens that stay small. With about 475 endpoints, a token that lists every permission would be 12–19 KB and break request-header limits.

## Decision

### Every controller method declares its permission

Each handler method carries exactly one decision, never a class-level `@PreAuthorize`:

| Annotation | Meaning |
| --- | --- |
| `@RequiresPermission("<SERVICE>_<RESOURCE>_<ACTION>")` | The caller needs this assignable permission. Enforced through Spring's templated `@PreAuthorize("hasAuthority('PERM_{value}')")`. |
| `@ScopedPermission(...)` | An assignable permission bound to a scope such as one academic unit. The method keeps its own Core-checked `@PreAuthorize` because a token cannot carry scope. |
| `@SelfServiceEndpoint` | Applicants or students acting on their own record; authorized by identity. |
| `@PublicEndpoint("reason")` | Deliberately needs no assignable permission (published content, gateway callbacks, price lookups). |

Viewing, preparing, and approving are separate permissions (for example `FINANCE_FEE_STRUCTURE_READ`, `_CREATE`, `_APPROVE`) so an administrator can grant preparation without activation. Domain maker-checker rules still apply inside each service.

`PermissionCoverageInspector` runs in each converted service's tests and fails the build when a handler method makes no decision or a class-level `@PreAuthorize` remains.

### Services publish their permissions automatically

At runtime each service builds its manifest from its annotations and serves it at `/internal/authorization/permission-manifest` (not routed by the gateway). Core collects every running service's manifest through service discovery on startup, every five minutes, and on demand from "Sync service manifests". A new annotated method therefore becomes assignable without a deployment step.

A manifest is registered only when the service declares `emhare.permissions.manifest-complete: true`. Registering a partial manifest would retire the service's capabilities that are not yet annotated and silently remove access people hold.

### Tokens carry role codes; services expand them

Permissions are synced to Keycloak as client roles on the bearer-only `emhare-permissions` client. Each published eMhare role is a client role on `emhare-authorization` and a composite of its permission roles. The web client's token mappers include realm roles and `emhare-authorization` client roles only, so a token holds a few role codes regardless of how many permissions they contain.

The shared security library expands the token's role codes into `PERM_*` authorities using Core's role → permission map (`GET /api/core/authorization/role-permission-map`), cached for 30 seconds. If a token carries no eMhare roles (for example while the Keycloak projection is unavailable), the library asks Core for the caller's effective permissions (`GET /api/core/authorization/effective-permissions`), also cached. When Core cannot answer and nothing usable is cached, the caller receives no permissions (fail closed). Role and permission changes therefore take effect within the cache period without signing in again.

Core Identity remains the policy authority (ADR-0021): it computes the map and effective permissions from its audited records. Keycloak holds a projection for visibility and identity administration.

### One place to grant access; optional self-approval

"Roles and access" is the only place to compose, approve, and assign roles. The classic roles and permissions tab is read-only. Provisioning a user turns the chosen roles into governed assignments.

`emhare.authorization.allow-self-approval` (default `true`) lets a single administrator approve their own role version, assignment, and revocation. The approval record still shows who requested and who approved; when they are the same person the self-approval is visible in the evidence. Set it to `false` to restore ADR-0021's two-person rule once two authorization administrators exist.

## Consequences

- Administrators grant any endpoint's permission to any role without a code change.
- Tokens stay small and constant in size; permission changes do not require a new token.
- Each service makes at most one Core call per user (or per role map) per cache period.
- Every service must be converted; until then its existing checks remain compatibility controls (ADR-0021).
- Keycloak environments need the `emhare-permissions` client, the web token mappers, and `manage-clients` for the Core provisioner so the projection can maintain client roles and composites.

## Implementation and migration

- `libraries/service-foundation`: annotations, manifest scanner and endpoint, permission resolver and cache, token converter, coverage inspector.
- Core Identity: local permission source, `role-permission-map` and `effective-permissions` endpoints, manifest collector, self-approval flag, Keycloak permission roles and composites, governed assignments on provisioning.
- Core migration V13 registers the Finance permissions, publishes new versions of `FINANCE_OFFICER`, `SYSTEM_ADMIN`, and `ADMISSIONS_OFFICER` that keep exactly the Finance access each had through realm roles, and gives classic-only users matching governed assignments.
- All twelve services are converted: every controller method declares its decision and every service publishes a complete manifest. Hand-written manifest endpoints were removed.
- Core migration V14 registers the new permissions of Academic Setup, Assessment, Exams, Communications, Accommodation, Dining, Notifications and Documents, and publishes new versions of `ACADEMIC_ADMIN`, `ADMISSIONS_OFFICER`, `COMMUNICATIONS_AUTHOR`, `COMMUNICATIONS_APPROVER` and `SYSTEM_ADMIN` that keep exactly the access each had through realm roles.
- Core answers other services with grants at any scope (their former guards did, and they filter records by scope); Core's own checks count institution-wide grants only. Suspended users receive no permissions.
- The admin portal shows a menu page only when the user holds the permissions behind its data (Core, Finance and Admissions pages have page-level rules; other modules use their group rule).
- `ADMISSIONS_OFFER_APPROVE` and `ADMISSIONS_OFFER_DISPATCH` were never enforced by any endpoint and are retired from the catalogue by the Admissions manifest.

### Keycloak checklist for shared environments

1. Create the bearer-only clients `emhare-authorization` and `emhare-permissions` in the `emhare` realm.
2. On `emhare-web`: remove the `roles` default client scope, add a realm-role mapper (`realm_access.roles`) and a client-role mapper limited to `emhare-authorization` (`resource_access.emhare-authorization.roles`).
3. Give the Core provisioner service account `manage-clients` (with the user-management roles it already has).

## Verification

- Library tests: templated enforcement, manifest scanning, role expansion and fallback, fail-closed resolution, coverage inspection.
- Core tests: incomplete manifests are not registered, self-approval only when enabled, permission-role and composite projection, strict maker-checker when disabled.
- Finance tests: every endpoint declares a permission; fee-structure read, create, and approve are separate.

## Revision history

| Version | Date | Changed by | Changes |
| --- | --- | --- | --- |
| 1.1 | 2026-12-01 | Tinashe D | All services converted; V14 cut-over; scope behaviour for Core versus other services; page-level menu rules for Admissions. |
| 1.0 | 2026-12-01 | Tinashe D | Initial decision; Finance converted as the first service. |
