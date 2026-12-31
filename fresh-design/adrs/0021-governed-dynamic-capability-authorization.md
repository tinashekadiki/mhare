# ADR-0021: Governed dynamic capability authorization and Keycloak projection

Author: Tinashe K

Editors: Tinashe D

## Status

Accepted. Amended by [ADR-0023](0023-method-level-permissions-and-role-token.md): permissions are declared per controller method and published automatically, tokens carry role codes only, and self-approval can be enabled.

## Context

The Release 1 access model stores fixed roles, permissions, and user assignments in Core Identity, while services also interpret Keycloak realm-role names. That is adequate for bootstrap roles but cannot safely support administrators composing mixed duties such as institution-wide Admissions review plus recommendations for one academic unit. Bundling raw HTTP paths would couple security policy to controller refactors, and treating Keycloak as the only policy store would lose application-owned scope, workflow, version, approval, and audit evidence.

The institution needs dynamic roles that remain understandable to administrators, enforce least privilege within each service, support users and groups, synchronize with Keycloak, and cannot be silently widened by a role editor or a failed identity-provider call.

## Decision

### Semantic capabilities are the contract

Each service owns a versioned manifest of stable business capabilities such as `ADMISSIONS_APPLICATION_REVIEW` and `ADMISSIONS_ACADEMIC_UNIT_RECOMMEND`. A capability declares its owning service, human-readable purpose, risk level, and valid scope types. Capabilities represent business actions, not URLs, controller methods, menu entries, or database tables.

Core Identity aggregates these manifests into the institution capability catalogue. Administrators may compose registered, assignable capabilities into roles but cannot invent capability codes or alter service-declared scope compatibility. Removing a capability from a newer manifest retires it for new role versions; it does not rewrite historical definitions.

### Roles are reusable, immutable versions

A role bundle has a stable code, name, and purpose. Its contents are held in numbered versions. A version contains:

- named scope slots such as `institution`, `faculty`, or `self`;
- capability grants, each bound to one compatible slot;
- a change summary and definition checksum.

Drafts are editable. Submission makes the definition immutable. A different administrator must approve it before Core publishes it. Publishing supersedes the previous version without changing historical assignments or audit evidence.

A role may deliberately mix scope types. For example, `FACULTY_ADMISSIONS` may grant institution-scoped application review and academic-unit-scoped recommendation. The concrete faculty is supplied when the role is assigned, not embedded in the reusable role definition.

### Assignments bind principals, versions, scopes, and time

Roles may be assigned to a Core user or a full Keycloak group path. An assignment supplies every required concrete scope, a start instant, an optional end instant, and one version policy:

- `FLOATING` follows the role bundle's current published version;
- `PINNED` retains one selected published version.

Assignments and revocations require maker-checker approval. The requesting administrator cannot decide the request. Effective access combines active direct-user assignments and active assignments for the user's asserted Keycloak groups. Duplicate grants do not widen their scopes.

Before requesting a user assignment, the administration UI can simulate the resulting application-owned access. The result explains role, capability, scope type, scope identifier, permission epoch, and segregation-of-duties conflicts. Conflict rules generate explicit warnings; maker-checker separation remains a server-enforced blocking invariant.

### Applications remain authoritative

Core Identity is the policy authority. It resolves effective grants from its audited PostgreSQL records. Each service authorizes the semantic capability and requested business scope at the point of use. Invalid or missing scope evidence fails closed. Keycloak realm or client roles alone never authorize a governed business action.

During migration, the fixed Release 1 roles, permissions, and assignments are converted to system-managed role bundles, version 1 grants, and assignments. The existing `system-admin` realm role remains a narrowly defined bootstrap and recovery bypass until two independently governed authorization administrators have been verified. It must not become the normal assignment mechanism.

### Keycloak is a downstream projection

Published role bundles are projected as client roles on the dedicated bearer-only `emhare-authorization` client. Approved user and group assignments add or remove those client-role mappings through the Keycloak Admin REST API. The projection supports identity lifecycle, group administration, external policy visibility, and operational reconciliation; it does not replace application policy evaluation.

Core writes an idempotent synchronization event in the same transaction that publishes or activates the authorization change. A background dispatcher retries transient failures with bounded backoff and records terminal failure details. Reconciliation pessimistically locks the oldest synchronized assignment batch, compares expected and observed mappings, marks drift for administrators to repair, and moves confirmed mappings to the back of the reconciliation rotation so no older assignment permanently falls outside drift detection. A Keycloak outage therefore delays the projection but cannot widen application access or roll back the approved application record.

Each user and group has a permission epoch. Role publication, assignment activation, and revocation advance the affected epoch so cached access can be invalidated without waiting for token expiry.

### Administration and audit

The `/operations/authorization` workspace provides Roles and Approvals. Access settings retains paginated group assignments, Keycloak sync and the permission catalogue. The user record provides direct roles, a read-only Effective access tab and Audit. The role editor submits a numbered draft for approval and preserves per-scope permissions. The role name opens its history and any draft that still requires submission. SweetAlert confirmation is required for approval, rejection, assignment, and revocation actions. All business records use the standard audit columns, optimistic locking, soft deletion, and Envers tables. Approval snapshots and synchronization attempts retain readable operational evidence.

```mermaid
flowchart LR
    Manifest[Service capability manifest] --> Catalogue[Core capability catalogue]
    Catalogue --> Version[Immutable role version]
    Version --> Approval[Independent approval]
    Approval --> Assignment[Scoped user or group assignment]
    Assignment --> Policy[Application effective-access policy]
    Policy --> Admissions[Admissions business action]
    Approval --> Outbox[Keycloak sync outbox]
    Outbox --> Keycloak[Keycloak client-role projection]
    Keycloak -. groups claim .-> Policy
```

## Consequences

- Administrators can create mixed roles without a deployment, while services retain control of the actions and scopes they will enforce.
- Controller paths may change without rewriting role definitions.
- User and group assignments are reviewable, time-bound, explainable, and reversible.
- Keycloak and application policy can be reconciled without making Keycloak a single point of authorization failure.
- Every service must publish a capability manifest and replace hard-coded role-name authorization as its governed endpoints are adopted.
- Core Identity owns additional audited authorization tables, a projection worker, and operational drift monitoring.
- Emergency bootstrap access must be monitored and reduced after governed administrators are established.

## Implementation and migration

- Core Identity migration V10 adds capability, role-version, scope-slot, grant, assignment, approval, conflict, epoch, and Keycloak synchronization records and backfills the Release 1 access catalogue.
- Admissions publishes its first code-owned manifest and enforces application-owned effective capabilities for review and academic-unit recommendation, including the exact bound academic unit.
- Academic Setup publishes catalogue-read and registration-rule administration capabilities. Registration prerequisites, corequisites, capacity, timetable slots, and offering-policy versions remain Academic Setup facts even when Student Records consumes them during registration.
- Student Records publishes its code-owned manifest and enforces application-owned effective capabilities for student-profile read, lifecycle request/approval, identity-card management, conversion, registration, window preparation/approval, override request/approval, amendment request/approval, programme-transfer read/request/approval, curriculum usage, and reporting. The administration workspace synchronizes service manifests before administrators compose mixed roles.
- Programme-transfer authority is split into request, read, current/target department decision, current/target faculty decision, Registry credit evaluation, and Registry final execution capabilities. A mixed role may contain several capabilities, but the ordered domain route and requester/checker separation still apply.
- Finance publishes separate clearance-policy read, preparation, and approval capabilities. Student Records does not infer financial clearance from a Finance role or token claim; it consumes a signed, versioned Finance event.
- Documents and Reporting publishes `DOCUMENTS_OFFICIAL_READ` and `DOCUMENTS_OFFICIAL_MANAGE`. A student-card officer role normally combines `STUDENT_RECORDS_ID_CARD_MANAGE` with `DOCUMENTS_OFFICIAL_READ` without granting unrelated document administration.
- Domain maker-checker invariants remain blocking even when one mixed role accidentally contains both preparation and approval capabilities. Role composition determines who may attempt an action; the owning service still determines whether the same actor may complete that workflow transition.
- The Keycloak realm exports the `groups` claim, provisions the `emhare-authorization` client, and gives only the Core provisioner service account the management permissions required for projection.
- Core Identity, Admissions, Academic Setup, Finance, Student Records, and Documents and Reporting now publish code-owned manifests. Remaining services adopt the same manifest and semantic guard contract incrementally. Until an endpoint is migrated, its existing permission check remains a compatibility control and must not be represented as completed dynamic authorization.

## Verification

- Domain tests cover immutable versions, maker-checker separation, required scope bindings, floating and pinned policies, scope compatibility, and effective user/group grants.
- PostgreSQL tests validate the forward-only migration and effective-grant query.
- client and dispatcher tests cover idempotent role creation, user/group mapping, retry, and drift states;
- Admissions tests prove that an academic-unit capability authorizes only its bound unit and does not require a legacy realm role.
- Student Records tests prove that a dynamically composed capability works without the legacy Registry realm role, while the lifecycle requester and approver remain independently authorised.
- frontend unit and Playwright tests cover role composition, preview, submission, approval, assignment, revocation, and synchronization attention states.

## Supersedes and clarifies

This ADR supersedes the fixed-role interpretation of FR-ROLE-001 through FR-ROLE-004 while preserving their scope and multiple-assignment outcomes. It clarifies ADR-0010's “local RBAC” as application-owned semantic-capability policy with Keycloak projection, and extends ADR-0015's service contract standard to code-owned capability manifests and point-of-use authorization.

## Revision history

| Version | Date | Changed by | Changes |
| --- | --- | --- | --- |
| 1.1 | 2026-12-01 | Tinashe D | Marked as amended by ADR-0023. |
| 1.0 | — | Tinashe K | Accepted. |
