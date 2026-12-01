# Service capability authorization guide

Author: Tinashe K

## Purpose

This guide is for service developers adopting ADR-0021. A service declares stable business capabilities, consumes Core Identity effective access, and enforces the capability plus concrete business scope at the use-case boundary. Keycloak token roles are authentication/projection context, not the authorization decision.

Admissions is the scoped academic-unit reference implementation. Core Identity, Academic Setup, Finance, Student Records, and Documents and Reporting also publish manifests for their governed endpoints. Other services remain on their existing permission checks until their endpoints are explicitly migrated and tested.

## 1. Define a code-owned manifest

Publish an internal endpoint protected by the central capability-catalogue synchronization permission under the service authorization context. Bootstrap system administrators retain recovery access through Core's guard. Return a stable service code, manifest version, and complete capability list:

```json
{
  "serviceCode": "ADMISSIONS",
  "manifestVersion": "2026.09.01",
  "capabilities": [
    {
      "code": "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
      "name": "Record academic-unit recommendations",
      "description": "Claim and recommend applications only for the bound academic unit.",
      "riskLevel": "ELEVATED",
      "allowedScopeTypes": ["ACADEMIC_UNIT"]
    }
  ]
}
```

Rules:

- use `{SERVICE}_{RESOURCE}_{ACTION}` codes;
- describe business authority, not a screen or URL;
- keep existing codes stable across controller refactors;
- use `INSTITUTION`, `ACADEMIC_UNIT`, or `SELF` only;
- mark money overrides, final approvals, access administration, and comparable authority `CRITICAL`;
- publish the full current manifest; omission retires a capability for future role definitions;
- never accept administrator-authored capabilities from the browser as service definitions.

Register each manifest through `POST /api/core/authorization/capability-manifests`, or use the administration workspace synchronization action. Add a contract test that asserts every exposed capability, risk, and allowed scope.

Related endpoints do not require one coarse capability. Separate read, prepare, approve, and execute actions when they carry materially different risk. The Student Records transfer API, for example, has request/read, department-decision, faculty-decision, credit-evaluation, and final-execution capabilities even though all endpoints share one resource path.

## 2. Consume effective access from Core

Core `/api/core/me` includes `authorizationAccess`, containing resolved grants, conflicts, and permission epoch. Internal clients may also use `/api/core/authorization/effective-access/{userId}` when authorised for administration.

Preserve user and group context:

- link the Keycloak subject to a Core user UUID;
- relay current-user bearer tokens on synchronous current-user calls;
- include the Keycloak `groups` claim when Core resolves group assignments;
- do not convert a missing Core profile, missing grant, unknown scope, or dependency failure into permission.

Short-lived effective-access caches must key by Core user and permission epoch. Evict immediately when the observed epoch changes.

## 3. Enforce at the business boundary

Check the semantic action in the controller/application guard and check the concrete record scope before mutation. Admissions uses the dynamic guard for institution actions and exact academic-unit ownership:

```java
if (!admissionsRbacGuard.has(authentication, "ADMISSIONS_APPLICATION_REVIEW")) {
  throw new AccessDeniedException("Admissions review access is required.");
}

CoreCurrentUserProfile profile = coreIdentityClient.syncCurrentUser(authentication);
if (!profile
    .academicUnitScopes("ADMISSIONS_ACADEMIC_UNIT_RECOMMEND")
    .contains(academicUnitId)) {
  throw new AccessDeniedException("The academic review belongs to another academic unit.");
}
```

The method names may vary by service, but these rules do not:

- UI visibility is not enforcement;
- an institution grant may satisfy an institution action but an academic-unit grant only satisfies the matching UUID;
- never interpret a missing scope as institution-wide;
- load authoritative record ownership before authorizing a mutation;
- recheck authorization for approve/reject/dispatch endpoints, not only the page load;
- background consumers use an explicit service capability or trusted event contract, never a fabricated user role.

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

- manifest endpoint and contract test added;
- catalogue synchronized in the Roles and access workspace;
- legacy action mapped to one or more semantic capabilities;
- point-of-use guard checks exact business scope;
- user/group effective access is consumed fail-closed;
- dynamic role and assignment tested through maker/checker approval;
- out-of-scope browser journey denied;
- Keycloak projection and drift state verified;
- old role-name branch removed or explicitly retained as a time-bounded compatibility control;
- ADR/requirements/API documentation updated for any new security behavior.
