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

### Every permission belongs to a controller group and a service

Every handler method is tied to a permission. `@PublicEndpoint` and `@SelfServiceEndpoint` are the only exceptions: no role can grant them, so they have no assignable permission. Every assignable permission has a two-level home that administrators use when assigning it:

| Level | Source | Example |
| --- | --- | --- |
| Service | The manifest's service code (`emhare.permissions.service-code`, or the application name) | `FINANCE` |
| Controller group | A class-level `@PermissionGroup(code, name)` on the controller | `FINANCE_FEE_STRUCTURES`, "Fee structures" |

`@PermissionGroup` is a label, not an authorization decision, so it is allowed at class level. Only a class-level `@PreAuthorize` is forbidden. Group codes start with the service's permission code prefix (for example `FINANCE_`, `ACADEMIC_`, `EXAMS_`). Two controllers may share a group when they serve the same resource, and then use the same name.

A permission belongs to every group whose controller uses it. Permissions are often shared (for example `ADMISSIONS_APPLICATION_REVIEW` guards seven Admissions controllers), so a "one permission, one group" rule would collapse a service into a single group; selecting a group instead gives a role everything that controller needs. A service publishes groups only for the permissions it owns. A controller that reuses another service's permission does not add that permission to its own group.

The manifest publishes each permission with its groups (code and name), and the manifest version changes when groups change. Core stores them on the capability (`permission_groups`, migration V17). "Roles and access" lists each capability's groups, and the role editor adds a whole service or one of its groups under a chosen scope. Permissions that cannot be bound to that scope are left out and reported, and permissions the role already holds are not duplicated.

Selecting a group copies its current permissions into the role version; it is not a standing grant. Permissions added to the group later are not granted until an administrator publishes a new role version, which keeps every grant visible in a published, approved version (ADR-0021). Re-adding the group to a new version picks up only the permissions the role does not hold yet. Flagging roles automatically when a group grows is deferred: many roles hold part of a group on purpose (for example only its reads), so a simple "partly held" check would be noisy.

`PermissionCoverageInspector` also fails the build when a controller with an assignable permission has no `@PermissionGroup`, when a group code is malformed or lacks the service prefix, or when one group code carries two names.

### Services publish their permissions automatically

At runtime each service builds its manifest from its annotations and serves it at `/internal/authorization/permission-manifest` (not routed by the gateway). Core collects every running service's manifest through service discovery on startup, every five minutes, and on demand from "Sync service manifests". A new annotated method therefore becomes assignable without a deployment step.

A manifest is registered only when the service declares `emhare.permissions.manifest-complete: true`. Registering a partial manifest would retire the service's capabilities that are not yet annotated and silently remove access people hold.

### Tokens carry role codes; services expand them

Permissions are synced to Keycloak as client roles on the bearer-only `emhare-permissions` client. Each published eMhare role is a client role on `emhare-authorization` and a composite of its permission roles. A role becomes a client role on `emhare-authorization` as soon as it is created, so administrators see it in Keycloak straight away. It gains its permission composites only when a version is published, and Core only assigns published roles, so a draft role grants nothing. "Sync to Keycloak" (`POST /api/core/authorization/keycloak-sync/resynchronize`, permission `CORE_AUTHORIZATION_SYNC`) queues the whole projection again: every assignable permission, every role, the composites of published roles and the mappings of active assignments. It sends events that already synchronized again, so it repairs roles deleted or changed by hand in Keycloak. The web client's token mappers include realm roles and `emhare-authorization` client roles only, so a token holds a few role codes regardless of how many permissions they contain.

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
- The admin portal shows a menu page only when the user holds the permissions behind its data. Every sidebar page has a rule mirroring the `@RequiresPermission` of the endpoints it loads (Academic Setup reads are public, so its pages use their manage permissions), and a test fails when a sidebar page has none. Legacy realm role codes no longer open a module. The route middleware applies the same rules, and the portal refreshes the Core profile on focus and every two minutes, so a role change reaches the sidebar without signing in again.
- `ADMISSIONS_OFFER_APPROVE` and `ADMISSIONS_OFFER_DISPATCH` were never enforced by any endpoint and are retired from the catalogue by the Admissions manifest.
- Core migration V16 publishes starter staff roles built from these permissions. Each role has its own area plus reads of the areas it works with, and Executive Viewer has every read permission. It only adds grants, and assignments move to the new versions. Administrators own the roles from then on. The migration selects permissions by code pattern as the catalogue stood when it ran, so later permissions join a role only through a new role version.
- Controller groups: `@PermissionGroup` in `libraries/service-foundation`, groups in the manifest and coverage inspector, Core migration V17 adding `permission_groups` to `authorization_capabilities` (and its audit table), all 55 controllers with assignable permissions annotated, and group selection in "Roles and access". Groups appear in Core after the next manifest collection.

### Keycloak checklist for shared environments

1. Create the bearer-only clients `emhare-authorization` and `emhare-permissions` in the `emhare` realm.
2. On `emhare-web`: remove the `roles` default client scope, add a realm-role mapper (`realm_access.roles`) and a client-role mapper limited to `emhare-authorization` (`resource_access.emhare-authorization.roles`).
3. Give the Core provisioner service account `manage-clients` (with the user-management roles it already has).

## Verification

- Library tests: templated enforcement, manifest scanning, role expansion and fallback, fail-closed resolution, coverage inspection.
- Core tests: incomplete manifests are not registered, self-approval only when enabled, permission-role and composite projection, strict maker-checker when disabled.
- Finance tests: every endpoint declares a permission; fee-structure read, create, and approve are separate.
- Coverage inspector tests: an assignable controller with no group, a group without the service prefix, and one group code with two names each fail the build. Manifest tests: a shared permission carries every group that uses it. Core tests: groups are stored and returned (PostgreSQL). Admin portal tests: adding a group skips incompatible scopes and existing grants.

## Revision history

| Version | Date | Changed by | Changes |
| --- | --- | --- | --- |
| 1.4 | 2026-12-03 | Tinashe K | Sidebar fully permission-driven: a rule for every page, no legacy role codes, route guard and profile refresh. |
| 1.3 | 2026-12-03 | Tinashe K | Roles are projected to Keycloak on creation, not only on publication; "Sync to Keycloak" re-sends the whole projection. |
| 1.2 | 2026-12-03 | Tinashe K | Every method tied to a permission; permissions grouped by controller (`@PermissionGroup`, a permission may sit in several groups) and service for assignment; group selection is a snapshot, not a standing grant; V16 starter staff roles and V17 group storage recorded. |
| 1.1 | 2026-12-01 | Tinashe D | All services converted; V14 cut-over; scope behaviour for Core versus other services; page-level menu rules for Admissions. |
| 1.0 | 2026-12-01 | Tinashe D | Initial decision; Finance converted as the first service. |
