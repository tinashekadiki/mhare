# Service capability authorization guide

Author: Tinashe K

Editors: Tinashe D

## Revision history

| Version | Date | Changed by | Changes |
|---|---|---|---|
| 1.1 | 1 Dec 2026 | Tinashe D | ADR-0023: permissions are declared per controller method and published automatically; services read permissions from Core through the shared library instead of per-service guards; sections 1–3 and the checklist rewritten. |
| 1.0 | — | Tinashe K | First edition (ADR-0021). |

## Purpose

This guide is for service developers adopting ADR-0021. A service declares stable business capabilities, consumes Core Identity effective access, and enforces the capability plus concrete business scope at the use-case boundary. Keycloak token roles are authentication/projection context, not the authorization decision.

Since [ADR-0023](../../fresh-design/adrs/0023-method-level-permissions-and-role-token.md) every service declares its permissions on its controller methods; there are no hand-written manifests or per-service permission guards for ordinary checks.

## 1. Declare a permission on every controller method

Each handler method carries exactly one decision (never a class-level `@PreAuthorize`):

```java
@GetMapping
@RequiresPermission(value = "FINANCE_FEE_STRUCTURE_READ", name = "View fee structures")
public StructureRegister register() { ... }

@PostMapping("/{id}/{action:activate|retire}")
@RequiresPermission(
    value = "FINANCE_FEE_STRUCTURE_APPROVE",
    name = "Activate or retire fee structures",
    risk = PermissionRisk.CRITICAL)
public StructureSummary move(...) { ... }
```

| Annotation | Use it when |
|---|---|
| `@RequiresPermission(value, name, risk, scopes)` | Staff need an assignable permission. Enforced as `hasAuthority('PERM_<value>')`. |
| `@ScopedPermission(...)` + own `@PreAuthorize` | The permission is bound to a scope (one academic unit) that must be checked against the record. |
| `@PreAuthorize("hasAuthority('PERM_A') or hasAuthority('PERM_B')")` + `@DeclaresPermissions({"A", "B"})` | The rule combines permissions. |
| `@SelfServiceEndpoint` (+ own rule) | Applicants or students act on their own record. |
| `@PublicEndpoint("reason")` | No assignable permission is needed (reference data, gateway callbacks, token links). |

Rules:

- use `{SERVICE}_{RESOURCE}_{ACTION}` codes; keep existing codes stable across refactors;
- separate read, prepare and approve/execute when they carry different risk;
- mark money overrides, final approvals and access administration `CRITICAL`;
- `scopes` only `INSTITUTION`, `ACADEMIC_UNIT` or `SELF`.

Add the coverage test (`PermissionCoverageInspector.violations("<base package>")` must be empty). It fails the build when a new endpoint has no decision. Once every method is annotated, set `emhare.permissions.manifest-complete: true` (and `code-prefixes` when the codes don't start with the service code). Core registers only complete manifests, because a partial one would retire capabilities that are still in use.

The service serves its manifest at `/internal/authorization/permission-manifest`. Core collects it on startup, every five minutes, and from **Sync service manifests**, so new permissions are assignable without any further step.

## 2. How permissions reach a request

The shared `EmhareSecurityConfiguration` turns the caller's token into `PERM_*` authorities:

- tokens carry eMhare role codes (`emhare-authorization` client roles); the library expands them with Core's role → permission map;
- when a token carries no eMhare roles, the library asks Core for the caller's effective permissions;
- answers are cached for 30 seconds (`emhare.permissions.cache-ttl`); when Core can't answer and nothing usable is cached, the caller gets no permissions (fail closed);
- the `system-admin` realm role is the bootstrap bypass and receives every permission the service declares.

Other services receive grants at any scope (they filter records by scope themselves, as before); Core's own checks count institution-wide grants only. Suspended users get no permissions.

## 3. Enforce the record scope where it matters

A permission lets a caller attempt an action; scoped work still checks the record. For academic-unit work, load the record's owning unit and compare it with the caller's scoped grants before changing anything:

```java
CoreCurrentUserProfile profile = coreIdentityClient.syncCurrentUser(authentication);
if (!profile
    .academicUnitScopes("ADMISSIONS_ACADEMIC_UNIT_RECOMMEND")
    .contains(academicUnitId)) {
  throw new AccessDeniedException("The academic review belongs to another academic unit.");
}
```

- UI visibility is not enforcement;
- never interpret a missing scope as institution-wide;
- recheck authorization on approve/reject/dispatch endpoints, not only on page load;
- background consumers use an explicit service identity or trusted event contract, never a fabricated user role.

## 4. Keep role names out of service logic

Do not add checks such as `hasRole("ACADEMIC_UNIT_STAFF")` to governed paths. Role bundles are administrator-defined and change independently. Service code knows capabilities and scopes only.

Temporary compatibility checks must be isolated, documented, and covered by a migration test. Remove them when the corresponding legacy assignments have been backfilled and verified.

## 5. Test the contract

Minimum coverage for each migrated business action:

1. unit test: capability allows the intended action without a legacy role name;
2. negative unit test: missing capability denies;
3. scope test: a grant for academic unit A denies unit B;
4. integration test: Core effective-access response is mapped without dropping groups, scope, or epoch;
5. controller test: protected endpoint returns forbidden without the governed action;
6. Playwright test: permitted controls appear for a valid assignment and disappear or fail for an out-of-scope account;
7. outage test: unavailable or malformed policy data fails closed;
8. manifest contract test: registered capability metadata matches the code-owned manifest.

Do not call a successful unit test full authorization E2E. End-to-end acceptance requires role publication, independent assignment approval, application action inside scope, denial outside scope, visible effective access, and Keycloak projection evidence.

## 6. Keycloak projection boundaries

Core alone writes the dedicated `emhare-authorization` client roles and user/group mappings. Services must not call the Keycloak Admin API for authorization assignment. They may consume standard OIDC identity claims, including `groups`.

The synchronization register is a rotating reconciliation queue, not a newest-only activity list. Each reconciliation run locks the oldest synchronized assignment batch; confirmed mappings move to the back of the rotation, while mismatches become `DRIFTED` and are eligible for repair. This ensures long-lived assignments continue to be checked even after more than 100 newer authorization changes.

The projection role name is derived from the stable bundle code, for example `emhare-role-faculty-admissions`. Never parse that projected role to reconstruct capabilities; query Core policy instead.

## 7. Adoption checklist

- every controller method annotated; coverage test passes;
- `manifest-complete: true` set (plus `code-prefixes` if needed);
- a Core migration publishes new versions of the system roles that previously reached the endpoints, so nobody loses access at cut-over;
- tests that call controllers set `PERM_*` authorities (MockMvc `jwt()` bypasses the token converter) and register `AnnotationTemplateExpressionDefaults`;
- permissions appear in **Roles and access → Capability catalogue** after the service starts;
- a role using them is published, assigned, and the action works for the assignee and fails (403) for others;
- scoped actions denied outside the bound academic unit;
- ADR/requirements/API documentation updated for any new security behavior.
