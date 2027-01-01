# Dynamic role administration guide

Author: Tinashe K

Editors: Tinashe D

## Revision history

| Version | Date | Changed by | Changes |
|---|---|---|---|
| 1.3 | 31 Dec 2026 | Tinashe K | Use published roles when creating accounts and managing existing users. Distinguish direct assignments from legacy grants. |
| 1.2 | 3 Dec 2026 | Tinashe K | Sysadmin overrides for maker-checker decisions (ADR-0026). |
| 1.1 | 1 Dec 2026 | Tinashe D | ADR-0023: every endpoint has its own permission; **Sync service manifests** collects all services automatically; one administrator may approve their own change (`allow-self-approval`); changes apply within 30 seconds; provisioning a user creates governed assignments; the classic RBAC tab is read-only. |
| 1.0 | — | Tinashe K | First edition (ADR-0021). |

## Purpose

Use the Roles and access workspace to compose institution roles from service-owned business capabilities, assign them to users or Keycloak groups, and independently approve every access change. The application database is authoritative; Keycloak receives a synchronized client-role projection.

Do not create a role from endpoint paths. Select capabilities by the business work they permit and bind the smallest practical scope.

## Concepts administrators need

- **Capability:** one service-owned business action, for example `ADMISSIONS_APPLICATION_REVIEW`.
- **Role bundle:** a reusable named collection of capabilities.
- **Role version:** an immutable numbered definition submitted by one administrator and approved by another.
- **Scope slot:** a reusable placeholder such as `institution`, `faculty`, or `self`.
- **Scope binding:** the concrete value supplied during assignment, such as Faculty of Computer Engineering.
- **Floating assignment:** follows future approved versions of the role bundle.
- **Pinned assignment:** stays on one published version.
- **Permission epoch:** changes whenever effective access changes and lets caches invalidate old access.
- **Keycloak projection:** a client-role mapping used for identity integration and reconciliation; it is not the application policy source.

## Initial bootstrap

1. Sign in with the monitored Keycloak `system-admin` bootstrap account.
2. Open **Core and Identity → Roles and access**.
3. Open **Capability catalogue** and select **Sync service manifests**. Core collects every running service's permissions (it also does this on startup and every five minutes).
4. Confirm that the capabilities show their owning service, risk, allowed scope, and manifest version.
5. Establish at least two named authorization administrators: one with role/assignment maker capabilities and another with approval capability. A Sysadmin can approve or reject their own request. The decision records the override and the Sysadmin’s identity. The provisioning setting `emhare.authorization.allow-self-approval` controls automatic approval when a Sysadmin provisions a user.
6. Verify both through **Effective access**, then reserve the bootstrap account for recovery.

The first migration converts existing Release 1 roles and assignments into system-managed role bundles. Keep those available during transition; use new governed bundles for future access design.

## Create and publish a mixed role

Example goal: allow a Faculty Admissions officer to review institution-wide submitted applications and make academic recommendations only for their own faculty.

1. Open **Roles** and select **Create role bundle**.
2. Enter a stable code such as `FACULTY_ADMISSIONS`, a plain-language name, purpose, and change summary.
3. Keep the `institution` slot with scope type **Institution**.
4. Add a `faculty` slot with scope type **Academic unit**.
5. Add `ADMISSIONS_APPLICATION_REVIEW` and bind it to `institution`.
6. Add `ADMISSIONS_ACADEMIC_UNIT_RECOMMEND` and bind it to `faculty`.
7. Create the draft and inspect the displayed scopes and capabilities.
8. Select **Submit for approval**. Submission freezes that version.
9. Sign in as an authorised checker (a Sysadmin may stay signed in to decide their own submission), open **Approvals**, inspect the complete snapshot, and approve or reject it.

Creating the role already queues the `emhare-role-faculty-admissions` Keycloak client role, with no permissions. Approval publishes version 1 and queues its permission composites. To change the role later, select **Create next version**, edit the copied definition, and repeat submission and approval. Existing floating assignments follow the new published version; pinned assignments do not.

For registration operations, keep preparation and approval capabilities visibly separate even when roles are dynamically composed. Typical bundles are window preparer/checker, Finance-clearance policy preparer/checker, override requester/checker, amendment requester/checker, department transfer reviewer, faculty transfer approver, Registry credit evaluator, and Registry transfer executor. The owning service still rejects the original requester at every transfer stage and enforces stage order if an administrator mistakenly assigns both sides to the same person. A student-card officer normally combines `STUDENT_RECORDS_ID_CARD_MANAGE` with `DOCUMENTS_OFFICIAL_READ`, not the broader official-document management capability.

For example, a Registry registration role can combine `STUDENT_RECORDS_REGISTRATION_MANAGE`, `STUDENT_RECORDS_TRANSFER_READ`, `STUDENT_RECORDS_TRANSFER_CREDIT_EVALUATE`, and `STUDENT_RECORDS_REPORT_READ` without receiving Finance policy approval or Academic Setup rule-editing authority. Add `STUDENT_RECORDS_TRANSFER_EXECUTE` only to the smaller final-decision role.

## Which roles are used

**Create user** and **Roles and access → Assignments** both list published roles. This includes the roles supplied with eMhare, such as Admissions Officer, Faculty Administrator and Registry Officer, and roles published by the institution. Inspect the permissions of the published version before choosing a role. Draft and retired roles are unavailable for new assignments.

**Core Identity → Legacy access** shows older records for reference. These grants can still contribute permissions. Revoking a published assignment does not remove a separate legacy grant or group membership. Check both before confirming that access has ended. The Assignments tab lists direct requests for the selected user or group. **My profile** includes roles from effective grants, including group membership.

## Create a user with roles

1. Open **Core Identity → Users → Create user**. The administrator needs both `CORE_USER_MANAGE` and `CORE_AUTHORIZATION_ASSIGN`.
2. Enter the person's email and display name. Select **Continue to access**.
3. Search for a role and expand **View permissions**. Select each required academic unit. Institution and own-record scopes are filled in automatically.
4. Use **Add another role** for a different role or the same role in a different faculty.
5. Select **Review profile**, check the email, roles and scopes, then select **Create user and request access**.
6. Check whether access is active or awaiting approval. The account can exist while its requests are pending. Only approved assignments confer the requested permissions.

## Assign a role to an existing user

1. In **Core Identity → Users**, select **Manage roles** on the person's row. Alternatively, open **Roles and access → Assignments** and select a user. **Edit profile** only changes account details and status.
2. Check the displayed assignments and their status before requesting another role.
3. Select a published role and complete its required academic units.
4. Open **Version and dates** for temporary access or to pin an approved version. The default follows future published versions.
5. Select **Preview effective access**. Review the capabilities, scopes and any segregation-of-duties warnings.
6. Select **Request assignment**. An authorised checker reviews the request in **Approvals**. A Sysadmin can decide their own request under the audited override.

After approval, the assignment becomes effective within its scheduled dates. Services refresh their permission caches within 30 seconds. The Keycloak mapping follows asynchronously.

## Assign a role to a Keycloak group

1. Open **Assignments** and choose **Keycloak group**.
2. Enter the full realm group path, for example `/faculties/computer-engineering/admissions`.
3. Select **Review assignments** to check existing access. Choose the role, version policy, dates and scopes.
4. Request the assignment and have an authorised checker approve it. A Sysadmin may approve their own assignment request.
5. Inspect a group member under **Effective access** after their next login supplies the `groups` claim.

Renaming or moving a Keycloak group changes its full path. Treat that as an access change: create the new group assignment, verify it, then revoke the old path.

## Inspect, troubleshoot, and revoke

Use **Effective access** to answer “Why can this user do this?” It lists the exact role, capability, scope type, scope identifier, conflict warning, and permission epoch used by the application.

Use **Keycloak sync** for projection operations:

- `PENDING` or `PROCESSING`: no action unless the event is stale.
- `SYNCED`: expected mapping was observed.
- `FAILED`: inspect the error, repair connectivity/credentials/principal mapping, then select **Retry**.
- `DRIFTED`: the application record and Keycloak mapping differ; confirm the application assignment is correct, then retry its projection. Do not edit application policy to match an unauthorised Keycloak change.

Select **Sync to Keycloak** to send every permission, role, published role's permissions and active assignment to Keycloak again, for example after Keycloak was restored or a role was deleted there by hand. Access in eMhare does not change.

To remove access, load the principal's assignments, select **Request revocation**, and have an authorised checker approve it. A Sysadmin may decide their own revocation request. Core ends application access and advances the permission epoch in the approval transaction, then queues removal of the Keycloak client role.

## Operational checks

Before closing an access request, retain evidence that:

- the role purpose and change summary are meaningful;
- every capability is required for the person's work;
- academic-unit bindings match the person's actual responsibility;
- start/end dates are appropriate;
- the maker and checker are different users;
- effective-access preview has no unexplained conflict;
- the application action works only inside the bound scope;
- the Keycloak projection reaches `SYNCED`, or a tracked infrastructure incident explains the delay.

## Recovery rule

If Core Identity is unavailable, governed authorization fails closed. Do not widen Keycloak roles as a workaround. Restore Core, inspect the audited assignment and synchronization outbox, and retry projection. Use the bootstrap `system-admin` only for a documented recovery operation.
