# New eMhare Functional Requirements Document

Author: Tinashe K

Version: 0.5
Date: 2026-12-08
Status: Refined Release 1 acceptance baseline

## 1. Purpose

This Functional Requirements Document defines the required behaviour for the new eMhare system. It uses the legacy `emhare_2_9` application as the baseline for what existed, then reshapes those requirements for a fresh, cleaner, auditable, modular platform.

The first implementation focus is:

1. Core platform foundation.
2. Academic setup.
3. Admissions and applicant-to-student conversion.

The document also captures future modules from the legacy system so the new design can support student records, registration, finance, assessment, exams, results, accommodation, dining, awards, reporting, and audit without later structural rewrites.

## 2. Product Scope

eMhare shall be a higher-education administration platform for managing the full student lifecycle, starting from applicant registration and ending with student records, finance, academic progression, and official outputs.

The new system shall not be a direct copy of the CakePHP legacy application. It shall preserve the business workflows while improving the model, terminology, workflow controls, auditability, identity integration, and reporting foundation.

## 3. Core Design Principles

- The system shall use `Module` terminology in all new UI, API, documentation, and data model surfaces.
- Legacy `Course` references shall only appear in migration mappings, compatibility fields, and source extraction notes.
- The system shall use migrations for every database change.
- The system shall be single-institution by design for eMhare. It shall keep one institution profile for configuration and branding, but shall not implement multi-tenancy or tenant isolation.
- The system shall support configurable academic structures instead of hardcoded Faculty and Department assumptions.
- The system shall store workflow history and status events, not only the current status.
- The system shall preserve applicant academic evidence as historical snapshots.
- The system shall store official generated documents instead of relying on browser print output.
- The system shall use USD as transaction base currency.
- ZWG transactions shall use an available effective exchange rate; if none exists, the transaction shall remain unrated until a rate is captured.
- The system shall expose operationally complete workflows, not isolated CRUD screens.
- The system shall be split into services rather than built as one modular monolith.
- Applicants shall sign up or log in before they can start an application.
- Applicants shall pay the configured application fee unless the route is fee-free or an authorised waiver or override applies.
- Admissions requirement rules shall support structured relational rules plus a small expression/rules JSON for advanced local cases.
- Enhancements shall preserve the original legacy-baseline requirements unless a requirement is explicitly superseded with a replacement requirement and rationale.

## 4. Architecture Decision Records

The accepted architecture decisions are recorded in [fresh-design/adrs](adrs/README.md). Implementation must follow these ADRs unless a later ADR supersedes them.

## 5. Service Architecture

**FR-ARCH-001:** The system shall be implemented as split services with clear ownership boundaries.

**FR-ARCH-002:** The service split shall include Core/Identity, Academic Setup, Admissions, Finance, Student Records/Registration, Assessment/Results, Exams/Timetabling, Accommodation, Dining, Documents/Reporting, and Notifications.

**FR-ARCH-003:** Each service shall own its database migrations for the tables in its boundary.

**FR-ARCH-004:** Cross-service communication shall use explicit APIs or events, not direct writes into another service's tables.

**FR-ARCH-005:** Admissions shall call Finance to create or verify application-fee payment state, and shall not implement full finance ledger posting itself.

**FR-ARCH-006:** Admissions shall call Core/Identity for applicant account identity and shall not create anonymous applications.

**FR-ARCH-007:** Admissions shall call Documents/Reporting for generated offer letters and official documents.

**FR-ARCH-008:** Services shall preserve idempotency for commands that may be retried, including payment confirmation, offer response, and applicant-to-student conversion.

**FR-ARCH-009:** Exams/Timetabling shall be an explicit service boundary responsible for exam sessions, venues, durations, module exam requirements, master timetables, student timetables, and timetable generation runs.

**FR-ARCH-010:** Accommodation shall be an explicit service boundary responsible for premises, halls, rooms, facilities, rates, applications, waiting lists, allocation rules, room allocations, room events, damages, and blacklists.

## 6. Users And Roles

### 6.1 Primary User Groups

The institution shall be able to assign the following duties through the governed role editor. Names such as Dean, Chair and Warden describe jobs. Each assignment carries the permissions and scope needed for the work. Each service shall also check the staff member's assignment to the particular offering, residence or dining operation when that duty requires it. Duties in later modules become acceptance criteria in the release that delivers that module (section 32). [Original roles and duties](../FUNCTIONAL_REQUIREMENTS.md#3-user-roles-and-permissions)

| Role or duty | Work the role must be able to complete | Access boundary |
| --- | --- | --- |
| System Administrator | Configure the institution, catalogues, users, role assignments and workflow settings. Oversee database maintenance, backup and restore through the authorised operations process. | Perform all Admissions staff operations across academic units under FR-ROLE-018. A self-decision follows FR-ROLE-011. Other business decisions require the relevant decision permission. |
| Internal Auditor | Inspect privileged-action and login logs, financial transactions and reconciliation, admission decisions, accommodation allocations and compliance evidence across the authorised audit mandate. | Read-only inspection. Export requires a distinct grant and records who exported what. |
| Admissions Officer | Assist an authenticated applicant with capture, verify documents, references and qualifications, review eligibility exceptions, record authorised decisions, issue offers and track delivery and responses. | Assign capture, verification, final decision, publication and correction separately. A confirmation clerk can verify without acquiring decision powers. |
| Admissions Manager | Manage application types, reviewer coverage and queues, monitor special admissions and postgraduate research cases, authorise corrections and review admissions reports. | Committee coordination uses staff assignments at the responsible academic unit. Each choice follows the recommendation and Admissions decision in section 14. |
| Faculty Dean or academic-unit staff | Oversee programmes, unit configuration, results review and approvals. For Admissions, review the assigned case and recommend admission or rejection, including proposed offer conditions. | Admissions recommendations require active assignment directly at the snapshotted highest unit. Admissions owns the final decision. |
| Department Head or Chair | Approve Modules within the unit, assign teaching staff, manage deadlines and monitor student progression. | Assigned unit and programmes. An appointment at a descendant unit alone confers no faculty-level admissions recommendation. |
| Lecturer or Module Instructor | View teaching assignments and enrolment lists, manage Module materials, enter marks and submit corrections to results. | Assigned Module offerings and students. Post-submission changes use the assessment amendment workflow. |
| Registration or Registry Officer (including delegated Deputy Registrar duties) | Configure registration windows, process assisted registration, manage Module enrolment, issue class lists and reconcile returning-student identity at conversion. | Student Records owns registration and post-conversion lifecycle decisions. |
| Examination Officer | Set up sessions, schedule examinations, allocate venues and invigilators, and publish approved results. | Assigned examinations and publication permissions. Moderation and approval precede publication. |
| Finance Manager | Define and approve fee structures, oversee invoices, authorise payment processing and inspect financial reports. | Finance governs pricing and financial decisions under FR-ROLE-011. |
| Accounts Staff | Process payments and receipts, reconcile bank and provider references, manage the general ledger and process approved refunds. | Finance payment evidence and postings. A posted correction uses a reversal or credit note. |
| Billing Officer | Issue invoices and payment references, manage student accounts and payment plans, record payment evidence against an application fee, prepare waiver requests and follow up outstanding fees. | Accounts reconciles the evidence. Waiver approval requires the Finance decision grant. |
| Accommodation Officer | Manage residences, facilities, waiting lists, room allocations, moves, check-in and check-out. | Assigned accommodation operations and resident records. |
| Hostel Warden | Manage daily resident lists, check residents in and out, inspect rooms, assess damage and record or refer welfare concerns. | Assigned residences and residents. Finance owns resulting charges. |
| Dining Services Staff or Dining Officer | Plan meals and service times, manage facilities and hall assignments, record dietary requirements and check attendance. | Assigned dining operations. A meal attendant may record attendance without administering the hall. |
| Student | View own academic records, timetable, financial statements and dining assignment, update contact details and apply for accommodation. | Own student record and published outputs. |
| Applicant | Create and resume an application, provide evidence, nominate referees, review assisted entries, submit, track progress and respond to offers or request a correction. | Own applications, declarations and responses. Confidential referee content is restricted. |
| Referee | Submit a confidential response and any required letter for a nominated applicant. | Only the invitation issued to that referee for that application. |
| Reporting Officer or executive reader (including Vice-Chancellor reports) | Run authorised operational or aggregate reports, including programme demand, outcomes, intake moves and accepted versus registered. | Read or export within the assigned reporting scope. Executive summaries can be granted without access to individual case files. |

### 6.2 Role Requirements

**FR-ROLE-001:** The system shall support roles scoped at system and academic-unit level.

**FR-ROLE-002:** The system shall allow one user to hold multiple active role assignments.

**FR-ROLE-003:** The system shall support time-bound role assignments with start and end dates.

**FR-ROLE-004:** The system shall prevent users from accessing academic-unit records outside their assigned role scope unless they hold an explicit system-wide role.

**FR-ROLE-005:** The system shall record the acting user for all workflow decisions, financial transactions, academic changes, and document verification actions.

**FR-ROLE-006:** Each service shall publish a versioned catalogue of semantic business capabilities with an owning service, human-readable purpose, risk level, and allowed scope types. Capability definitions shall not be raw HTTP paths, menu entries, or controller names.

**FR-ROLE-007:** System administrators shall be able to compose registered capabilities into reusable role bundles without a service deployment. Administrators shall not be able to invent a capability or bind it to a scope type the owning service has not allowed.

**FR-ROLE-008:** A role definition shall support multiple named scope slots and may combine institution, academic-unit, and self-scoped capabilities in one role.

**FR-ROLE-009:** Role definitions shall be numbered and immutable after submission. An authorised checker shall approve or reject a submitted version under the separation rule in FR-ROLE-011 before it is published, and publishing a new version shall preserve every prior definition and assignment decision.

**FR-ROLE-010:** Role assignments shall support Core users and full Keycloak group paths, required concrete scope bindings, start and end instants, and either a floating policy that follows the published role version or a pinned policy that retains one version.

**FR-ROLE-011:** Creating, approving, rejecting, and revoking a role assignment shall retain the maker, checker, decision time, comment, and request snapshot. Across maker-checker workflows, only an authenticated Sysadmin with decision access may approve or reject their own record. Each such decision shall identify the override and its actor.

**FR-ROLE-012:** Effective access shall combine current direct-user and asserted-group assignments, resolve the exact capability and business scope, expose segregation-of-duties conflicts, and fail closed for missing or invalid scope evidence.

**FR-ROLE-013:** An authorised administrator shall be able to simulate a proposed user assignment before submitting it and inspect the resulting roles, capabilities, scopes, conflicts, and permission epoch without activating access.

**FR-ROLE-014:** Core Identity's audited authorization records shall be the runtime policy authority. Keycloak roles alone shall not authorize a governed business action. The Admissions exception in FR-ROLE-018 requires an active operational profile from Core Identity.

**FR-ROLE-015:** Published roles and approved user or group assignments shall synchronize to a dedicated Keycloak client through an idempotent durable outbox with retry and drift detection. A Keycloak outage or stale projection shall not widen application access.

**FR-ROLE-016:** Role publication, assignment activation, and revocation shall advance the affected user or group permission epoch so cached authorization can be invalidated independently of token expiry.

**FR-ROLE-017:** The system-administration UI shall provide paginated role, assignment, approval, effective-access, capability-catalogue, and Keycloak synchronization views, including clear recovery actions for failed or drifted projections.

**FR-ROLE-018:** Normal governed access shall use approved application-owned assignments. The Keycloak `system-admin` realm role permits audited bootstrap, recovery and the authorised self-decision exception in FR-ROLE-011 (ADR-0026). In Admissions, an active, identified user with operational access and this realm role confirmed by Core Identity shall have all staff permissions across academic units without separate duty or unit assignments. Applicant ownership, review claims, business validations and audit requirements still apply.

**FR-ROLE-019:** Administrators shall be able to grant applicant-register and case viewing independently of profile correction, verification, academic recommendation, final decision, offer publication, exception approval and export. Services shall enforce the same distinctions for portal and API access. A read-only auditor shall be able to inspect the authorised case history with every mutation denied. Grant creation, amendment and retirement separately wherever the business record permits those actions.

**FR-ROLE-020:** When mapping legacy groups, administrators shall record the source group and action, the duty in section 6.1, its permitted scope and the successor capability or superseding decision. Reconcile inherited and direct grants against authorised business duties before activating an assignment. A menu entry or numeric group ID alone is insufficient evidence of entitlement. Verify access with an allowed action and a denied action or out-of-scope record for each role. This preserves the action-level and hierarchical controls in legacy section 3.2 under ADR-0021 and ADR-0023.

**FR-ROLE-021:** In Roles and access, an administrator shall be able to start with a named duty, preview what the assignee can do and where, and reuse the approved bundle for another person. A confirmation clerk needs verification and case lookup. A research admissions clerk can be limited to MPhil/DPhil cases for those same duties. A reporting reader can be limited to a named summary. Enforce these limits in searches, case details, actions, reports and downloads. The effective-access preview shall identify which assignment grants each duty.

## 7. System Modules

The new eMhare shall be organised into these product modules:

1. Core Platform
2. Academic Setup
3. Admissions
4. Student Records
5. Registration
6. Finance
7. Assessment
8. Exams and Timetabling
9. Results and Progression
10. Accommodation
11. Dining
12. Staff and Teaching Assignment
13. Awards and Graduate Tracing
14. Reporting and Generated Documents
15. Audit and Administration

## 8. Core Platform Requirements

### 8.1 Institution Profile

**FR-CORE-001:** The system shall allow system administrators to maintain the eMhare institution profile.

**FR-CORE-002:** The institution profile shall have a code, name, legal name, country, timezone, and default currency.

**FR-CORE-003:** The institution profile shall support branding, contact details, official document header data, and operational settings.

**FR-CORE-004:** The system shall not include multi-institution tenant switching or tenant data isolation.

### 8.2 Identity And Access

**FR-CORE-010:** The system shall maintain users independently from applicant, student, and staff profiles.

**FR-CORE-011:** The system shall support linking users to external identity providers such as Keycloak.

**FR-CORE-012:** The system shall support username, email, display name, phone number, and account status.

**FR-CORE-013:** The system shall support account states including invited, active, locked, and disabled.

**FR-CORE-014:** The system shall record login events for audit and security reporting.

**FR-CORE-015:** The system shall allow applicant accounts to later become student accounts without losing applicant history.

### 8.3 Reference Data

**FR-CORE-020:** The system shall provide managed lookup sets for titles, genders, marital statuses, applicant categories, disability statuses, sponsor types, delivery methods, document types, and workflow reason codes.

**FR-CORE-021:** Lookup values shall support active/inactive status and display ordering.

**FR-CORE-022:** Lookup values shall be configurable for the eMhare institution.

**FR-CORE-023:** Global reference data such as countries and nationalities shall be reusable across modules.

**FR-CORE-024:** Applicant and student reference-number formats shall be configurable without code changes. The default applicant reference shall be `A` followed by six digits. The default permanent student/registration number shall use `R` for local students or `FR` for foreign students, followed by the final two digits of the cohort year, four random digits, and a random non-ambiguous letter. Database constraints shall remain the final uniqueness authority.

### 8.4 Documents

**FR-CORE-030:** The system shall support document upload for applicants, students, staff, finance records, and academic workflows.

**FR-CORE-031:** Uploaded documents shall store file name, storage key, MIME type, size, checksum, owner type, owner ID, uploader, and upload timestamp.

**FR-CORE-032:** Documents shall support verification statuses of pending, verified, and rejected.

**FR-CORE-033:** Document verification shall record verifier, verification timestamp, and rejection reason where applicable.

**FR-CORE-034:** The system shall prevent official generated documents from being overwritten after publication.

**FR-CORE-035:** Every active staff member assigned directly to the highest academic unit immediately below the institution shall be able to view the consolidated application and all documents for programme choices owned by any descendant academic unit. Staff assigned only to a lower descendant unit shall not receive this recommendation scope unless they also hold an active assignment at the highest unit.

### 8.5 Workflow

**FR-CORE-040:** The system shall provide a generic workflow engine for review and approval processes.

**FR-CORE-041:** Workflow instances shall reference a subject type and subject ID.

**FR-CORE-042:** Workflow tasks shall support assignment by role, user, institution, and academic unit.

**FR-CORE-043:** Workflow decisions shall record decision, comment, actor, and timestamp.

**FR-CORE-044:** The system shall expose pending tasks to authorised users by role and scope.

### 8.6 Audit

**FR-CORE-050:** The system shall record audit events for create, update, delete, workflow decision, status change, document verification, and financial posting actions.

**FR-CORE-051:** Audit events shall include actor, event type, subject type, subject ID, summary, before state, after state, and timestamp.

**FR-CORE-052:** Audit records shall be immutable to ordinary users.

**FR-CORE-053:** Every business entity shall be audited with Hibernate Envers.

**FR-CORE-054:** Every business table shall include `created_by_user_id`, `modified_by_user_id`, `deleted_at`, `deleted_by_user_id`, and `version`.

**FR-CORE-055:** The `version` column shall be used for optimistic locking.

**FR-CORE-056:** Every business table shall have a matching Envers audit table named `<table_name>_aud`.

**FR-CORE-057:** Envers revision metadata shall capture revision ID, timestamp, actor user ID, service name, request/correlation ID, and optional reason/comment where available.

**FR-CORE-058:** Soft-deleted rows shall populate both `deleted_at` and `deleted_by_user_id`.

**FR-CORE-059:** Active rows shall keep both `deleted_at` and `deleted_by_user_id` null.

**FR-CORE-060:** New enhancement requirements shall be additive to the extracted legacy baseline unless the FRD explicitly marks a legacy requirement as superseded.

## 9. Academic Setup Requirements

### 9.1 Academic Unit Structure

**FR-ACAD-001:** The system shall allow eMhare administrators to define academic unit types.

**FR-ACAD-002:** Academic unit types shall support ordering to represent hierarchy depth.

**FR-ACAD-003:** The system shall allow academic units to form a parent-child tree.

**FR-ACAD-004:** Programmes and modules shall be owned by leaf academic units.

**FR-ACAD-005:** The system shall prevent a unit that owns programmes or modules from receiving child units.

**FR-ACAD-006:** The system shall preserve legacy faculty and department codes during migration.

### 9.2 Academic Calendar

**FR-ACAD-010:** The system shall allow administrators to create and update academic years with overlapping dates and keep multiple such years open at the same time.

**FR-ACAD-011:** The system shall allow administrators to define academic period types such as semester, term, block, or session.

**FR-ACAD-012:** Academic periods shall belong to academic years and period types.

**FR-ACAD-013:** The system shall allow intakes to be linked to academic years and date ranges.

**FR-ACAD-014:** Admissions, registration, finance, exams, and accommodation shall reference the shared academic calendar.

**FR-ACAD-015:** Every intake shall target one or more programme levels, such as undergraduate or postgraduate.

**FR-ACAD-016:** An intake may optionally restrict eligibility to specific active programmes within its selected programme levels. When no specific programmes are selected, every active programme in the selected programme levels shall be eligible.

**FR-ACAD-017:** Programme eligibility may be changed only while an intake is in draft status. An intake shall not be opened without at least one selected programme level.

### 9.3 Programme Management

**FR-ACAD-020:** The system shall allow authorised users to create and maintain programmes.

**FR-ACAD-021:** A programme shall have a unique code, name, owning academic unit, programme type, programme level, award name, minimum duration, maximum duration, and status.

**FR-ACAD-022:** Programme changes that affect curriculum shall be versioned.

**FR-ACAD-023:** Programme versions shall support draft, approved, and retired states.

**FR-ACAD-024:** Approved programme versions shall record approver and approval timestamp.

**FR-ACAD-025:** New programme codes entered manually shall not exceed 5 characters. Catalogue imports may retain codes of up to 12 characters from the previous system, including when `legacyProgrammeCode` is blank. Edits may preserve an imported code. Replacement codes shall not exceed 5 characters. Programme codes are an internal identifier and are not reported to ZIMCHE, so no external code-format constraint applies.

**FR-ACAD-026:** Programme files use minimumDurationYears and maximumDurationYears in half-year steps. Store two periods per year. Staff with programme update permission may preview an original period-header file whose values were years and confirm audited duration corrections for matching records. Never automatically convert all existing records.

**FR-ACAD-027:** Authorised staff shall be able to activate a programme without creating or approving a curriculum version. Activation shall leave existing curriculum versions unchanged. An eligible active programme shall be available for applications, selection, offers and student conversion even if it has no approved curriculum. Only approved, effective versions may supply entry options.

### 9.4 Module Management

**FR-ACAD-030:** The system shall allow authorised users to create and maintain modules.

**FR-ACAD-031:** A module shall have a unique code, name, description, credit value, level, owning academic unit, and status.

**FR-ACAD-032:** The system shall maintain legacy module mappings from old course codes where applicable.

**FR-ACAD-033:** Modules shall be reusable across programme versions where institution policy allows.

### 9.5 Curriculum Management

**FR-ACAD-040:** The system shall allow modules to be attached to programme versions through curriculum module records.

**FR-ACAD-041:** Curriculum modules shall define period placement, requirement type, credits, sort order, and optional pass rules.

**FR-ACAD-042:** Requirement type shall support compulsory, elective, and optional modules.

**FR-ACAD-043:** Curriculum changes shall not mutate already approved historical programme versions.

### 9.6 Academic catalogue imports

**FR-ACAD-050:** Authorised staff shall be able to create hierarchy levels, academic units, programme levels, programme types, Modules, programmes, programme versions and curriculum Module placements from downloadable UTF-8 CSV and Excel templates. Each dataset shall require the same create permission and enforce the same business rules as its individual entry form.

**FR-ACAD-051:** Staff shall be able to preview a file without saving any records. Validation shall check every row, resolve references by code and identify the failing row when a record is invalid. Staff shall be shown the validated row count and a sample before confirmation.

**FR-ACAD-052:** Confirmation shall be bound to the previewed file and dataset. The system shall revalidate on confirmation and save either every record in that file or none. Existing catalogue records shall not be overwritten. Activation and approval shall remain separate authorised actions.

**FR-ACAD-053:** Every catalogue preview and confirmed import runs in the background. Staff may navigate elsewhere, reopen their tasks from the staff header, review validation errors and skip eligible existing entries without uploading the same file again. Keep results accessible to the authorised requester for 24 hours after completion.

## 10. Admissions Setup Requirements

### 10.1 Admissions Intakes

**FR-ADM-001:** Academic Setup intakes shall be the only administrator-managed and applicant-visible admissions windows. The system shall not require a separate admission cycle.

**FR-ADM-002:** Every intake shall belong to an academic year and shall directly scope applications, requirements, quotas, and offers. Per ADR-0014, admissions processing (verification, eligibility, academic review, admission decision) is scoped directly to the application and programme choice, not to an intake-scoped selection round.

**FR-ADM-003:** Intake start and end dates shall define the application window. The window may span academic years or fall outside the selected academic year without changing the intake’s academic year.

**FR-ADM-004:** Intakes shall support draft, open, closed, and archived statuses. Per ADR-0014, selection and offer lifecycle states shall belong to academic reviews, academic recommendations, programme choice decisions, and offers — not to selection rounds or offer batches, which are retired and preserved only as historical records.

**FR-ADM-005:** The system shall prevent application creation and submission outside an open intake unless an authorised override is recorded.

**FR-ADM-006:** Application types shall be independently activated, while intake programme-level and programme targets determine which routes and programmes are available in that intake.

**FR-ADM-007:** Archiving an intake shall preserve application and outcome statistics for reporting without deleting historical admissions records.

### 10.2 Application Types And Routes

**FR-ADM-010:** The system shall maintain application types such as undergraduate, postgraduate, transfer, mature entry, RPL, HEXCO, and foreign equivalence.

**FR-ADM-011:** Application types shall define required sections, required documents, required referees, employment-history requirements, and fee rules.

**FR-ADM-012:** Application types shall be independently activated or deactivated.

**FR-ADM-013:** The first-class routes shall be `UNDERGRAD`, `POSTGRAD`, `MBA`, and `EDUCATION`. Diploma programmes belong to `UNDERGRAD`. Administrators may select programme levels, programme types and academic units by ID. An active programme qualifies when it matches any selection, including a descendant of a selected unit, or has an explicit inclusion. An individual exclusion always takes priority. With no group selected, only explicit inclusions qualify. No rule shall be inferred from a route name or legacy faculty code.

**FR-ADM-014:** Route activation shall be atomic and shall require at least one matching active programme, internally consistent governed sections, required document definitions, an explicit fee structure or audited fee-free decision, and the route reference threshold. `POSTGRAD` requires employment history and two completed confidential references; `MBA` requires prior-UZ and professional-achievement declarations, employment history, and three references; `EDUCATION` requires employment history and three references; `UNDERGRAD` requires no references by default.

**FR-ADM-015:** An applicant shall only see route/intake combinations whose current programme scope intersects the intake catalogue. Only programmes in that intersection may be selected, including for explicit inclusions. Draft creation shall snapshot the eligible programmes and entry options, governed sections, documents, fee policy, and thresholds so later setup changes cannot mutate the draft.

**FR-ADM-016:** Administrators shall configure a route once and reuse it across intakes. Show programmes, sections, documents, reference thresholds and Finance fee policy together. Display the mandatory settings in FR-ADM-014 as locked values with their reasons. On the intake setup screen, show inherited settings, any missing prerequisite, the responsible role and the action to resolve it. Opening a new intake shall reuse the published route without silently changing it for another intake.

**FR-ADM-017:** Undergraduate, postgraduate, MBA and Education applications shall use the same case workflow. Transfer, special admissions (SAR), MPhil and DPhil cases shall be identifiable through programme and entry-route configuration, with their required evidence, reviewer and letter terms visible to the responsible staff.

### 10.3 Fees And Quotas

**FR-ADM-020:** Finance shall own effective-dated application-fee structures. At application draft creation, the system shall resolve exactly one active fee using the configured application route, the route's programme level, the applicant category, and the effective instant. A category-specific fee shall take precedence over a category-neutral fee for the same programme level. A missing or equally applicable fee shall fail closed and prevent the draft from being priced; Admissions shall not bypass scope or effectivity checks by reading a linked fee-structure ID directly.

**FR-ADM-021:** Per ADR-0014 and ADR-0020, the system shall retain admission quotas by intake, programme, quota type, capacity, and reserved capacity. Quotas remain planning and reporting data except that an explicit `GENERAL` quota shall govern capacity-aware routing after an approved programme-choice rejection. Quotas shall not change eligibility outcomes, academic recommendations, or the merits of admission decisions.

**FR-ADM-022:** Where retained, quotas shall support local categories such as disability, sport, staff dependent, international, or institution-defined categories, for reporting purposes only.

**FR-ADM-023:** Application-route activation shall require an unambiguous Finance fee policy for every applicant category and programme level admitted by that route, or an audited fee-free decision. Admissions shall snapshot the resolved Finance fee-structure ID, code, amount, transaction currency, effective instant, and applicant category on the application so later catalogue changes do not alter an existing draft.

**FR-ADM-024:** Intake setup shall distinguish application readiness from reassignment capacity. Staff may open an otherwise ready intake with programmes that have no general capacity configured. Identify those programmes as unavailable for automatic reassignment. A missing or exhausted capacity shall never be treated as a free place (FR-SEL-037).

### 10.4 Subject And Grade Setup

**FR-ADM-030:** The system shall maintain exam bodies such as ZIMSEC, Cambridge, and other recognised bodies.

**FR-ADM-031:** The system shall maintain a managed subject catalogue for O Level, A Level, and other qualification levels.

**FR-ADM-032:** Subject catalogue entries shall support code, name, level, group, independent Science, Mathematics, and English classifications, status, and legacy source codes. O Level and A Level subjects shall be maintained as level-specific reference data.

**FR-ADM-033:** The system shall maintain grading scales and grade-to-point mappings. The ZIMSEC A Level baseline shall award A = 5, B = 4, C = 3, D = 2, and E = 1 point.

**FR-ADM-034:** Grading scales shall be effective-dated.

## 11. Applicant Portal Requirements

### 11.1 Applicant Account

**FR-APP-001:** The system shall allow applicants to create an account using email and secure credentials.

**FR-APP-002:** The system shall require applicants to log in before they can start, resume, edit, submit, or respond to an application.

**FR-APP-003:** The system shall allow authenticated applicants to resume incomplete applications.

**FR-APP-004:** The system shall show applicants their active application status and required next actions.

**FR-APP-005:** The system shall prevent one applicant from accessing another applicant's records.

**FR-APP-006:** After submission, ordinary editing shall close. Applicants may replace rejected evidence under FR-APP-032 or request a change under FR-CHOICE-013 or FR-SEL-039. A staff-authorised return to draft under FR-APP-026 restores editing.

### 11.2 Applicant Profile

**FR-APP-010:** The system shall capture applicant personal details including title, first name, middle names, last name, date of birth, gender, marital status, national ID, passport number, place of birth, nationality, disability status, sponsor type, email, phone number, postal address, and residential address.

The applicant's first and last name shall initially be prefilled from the authenticated account registration. While the application is a draft, the applicant may use document details and amend the application names before saving. The login identity remains unchanged; each application retains its own name snapshot (ADR-0018).

**FR-APP-011:** The system shall capture next of kin details including full name, relationship, phone number, email, and address.

**FR-APP-012:** The system shall support applicant categories including local, SADC, international, and CLE.

**FR-APP-013:** The system shall validate required fields based on application type and applicant category.

**FR-APP-014:** Show age calculated from date of birth as of the relevant application date. Capture special needs separately from disability status. Where applicable, record the staff sponsor or staff-dependant relationship and employee number. Reports shall use the recorded relationship to identify staff dependants.

**FR-APP-015:** Applicants shall be able to record each school attended, country and attendance period, including a school where they did not sit an examination. Capture the current employer and previous employment with position, dates, responsibilities, professional achievements and supporting work-experience documents when the route requires them. Admissions shall be able to verify that evidence.

**FR-APP-016:** An authorised Admissions officer shall be able to enter or correct profile, qualification and choice data on an applicant-owned draft. Record the operator and source of each assisted change. The applicant shall review the saved data and make their own declaration, submission and offer response. Verification shall record its own actor, time and outcome.

### 11.3 Application Draft

**FR-APP-020:** The system shall create an application draft before final submission.

**FR-APP-021:** The application draft shall track completion of required sections.

**FR-APP-022:** Applicants shall be able to save and return to each section before submission.

**FR-APP-023:** Submission shall require the applicant's declaration and complete required sections. For a fee-required application, a pending or verified proof of payment on its Finance reference shall satisfy the submission step, as shall confirmed payment or an authorised waiver or override. Missing or rejected evidence, a pending provider attempt or a browser return alone shall not satisfy this step. Admissions review still requires clearance under FR-PAY-009. An approved fee-free route shall skip the payment step.

**FR-APP-024:** The system shall use the applicant's national ID number as a natural key to detect duplicate applications.

**FR-APP-025:** Each applicant may have one non-deleted application per intake across all application types. A draft counts as an application. An applicant may apply again in a different open intake. Check the applicant account and national ID for duplicates in the selected intake, including when moving an application. Keep previous applications and their application numbers available.

**FR-APP-026:** Authorised admissions staff shall be able to return a submitted or under-review application to draft, with a recorded correction reason, before an eligibility evaluation is recorded. The applicant shall then be able to edit and resubmit the application.

### 11.4 Documents

**FR-APP-030:** The system shall allow applicants to upload required supporting documents.

**FR-APP-031:** The system shall show missing, pending, verified, and rejected documents.

**FR-APP-032:** Applicants shall be able to replace rejected documents before the application deadline.

**FR-APP-033:** Staff document decisions shall be auditable.

**FR-APP-034:** Identity evidence shall be captured in Personal Details before the corresponding editable fields: Local applicants require National ID and Birth Certificate evidence, while SADC and International applicants require Passport evidence. Application-category evidence rules are snapshotted when the draft is created and the applicant category is then read-only.

**FR-APP-035:** Selecting or dropping a valid PDF, JPEG, or PNG document shall immediately start its upload. A valid stored document remains usable when OCR is unavailable or fails, and the applicant shall be able to continue with manual entry after receiving a warning.

**FR-APP-036:** OCR output shall be presented only as editable proposals. The system shall not persist extracted personal or qualification values into Admissions until the applicant explicitly saves the corresponding form.

**FR-APP-037:** When identity-document first or last names differ from the authenticated registration identity, the system shall keep the registered names unchanged and show a persistent side-by-side mismatch panel. The applicant shall be able to replace pending evidence while the application is a draft, correct the document reading, or explicitly copy document names into editable application fields. Saving updates the current application name snapshot and Admissions applicant profile without requesting staff approval or changing the login identity (ADR-0018).

**FR-APP-038:** Authorised Admissions staff shall be able to approve or reject an official-name correction with a reason. Approval shall idempotently synchronize the application official-name snapshot, applicant profile, Core account profile, and Keycloak name; both the original and approved values, source application, source document, applicant request, and staff decision shall remain auditable.

### 11.5 Confidential References

**FR-REF-001:** Applicants shall nominate distinct referees by name, title, organisation, position, relationship and area of expertise. Capture email and the applicable postal address, mobile and work telephone numbers. Check for duplicate nominees by normalised email and supplied phone numbers within the application. The portal shall show the number required, invitations sent, completed responses and any replacement required. A replacement shall invalidate the earlier invitation for completion counting.

**FR-REF-002:** A referee shall be able to submit a confidential written response and upload a reference letter through their own invitation. Route setup shall specify whether a letter is required in addition to the response. Only completed current responses satisfying that rule count towards FR-ADM-014. Authorised Admissions staff shall be able to verify, reject with a reason or follow up, with the decision and time recorded. A rejected reference shall cease to satisfy the requirement until a valid replacement is completed. The applicant may see the status and next action only.

## 12. Qualification Requirements

### 12.1 Qualification Sittings

**FR-QUAL-001:** The system shall allow applicants to record O Level sittings.

**FR-QUAL-002:** The system shall allow applicants to record A Level sittings.

**FR-QUAL-003:** The system shall allow applicants to record diplomas, degrees, certificates, professional qualifications, and other academic records.

**FR-QUAL-004:** Qualification sittings shall capture qualification level, exam body, institution or school, centre number, candidate number, year, country, and supporting document.

**FR-QUAL-005:** The system shall support multiple sittings for one applicant.

**FR-QUAL-006:** Applicant qualification capture shall be evidence-first and aggregate: one supporting document, the sitting or award metadata, and its subject results shall be saved in one transaction. Applicant workflows shall not persist a header-only sitting.

**FR-QUAL-007:** A new O Level aggregate shall initially provide eight editable subject rows and a new A Level aggregate three. Applicants may add rows up to twenty or remove rows down to one; OCR may propose additional rows within that limit.

**FR-QUAL-008:** Non-school evidence shall support Diploma, Certificate, Degree, Masters, Professional, and Other award types, including qualification title, institution, country, year, and duration. Masters uses the Degree eligibility level and Certificate uses the Other eligibility level without losing its award type.

### 12.2 Qualification Results

**FR-QUAL-010:** The system shall allow applicants to enter one or more subject results per sitting.

**FR-QUAL-011:** Each result shall capture a managed subject, a system-derived subject name snapshot, grade, and principal/subsidiary indicator where applicable.

**FR-QUAL-012:** The system shall validate new subject selection against the managed subject catalogue.

**FR-QUAL-013:** The system shall preserve the applicant-entered subject snapshot for historical readability.

**FR-QUAL-014:** The system shall prevent duplicate subject results within the same sitting unless a staff override records the reason.

**FR-QUAL-015:** Applicants and admissions staff shall not manually capture marks or points for O Level or A Level subject results. Points and pass status shall be calculated from the applicable grading scale.

**FR-QUAL-016:** For A Level points, count each managed subject once across all sittings. Use the most recently recorded active attempt for that subject, as the legacy calculator did. Preserve the recorded order on migration, including the legacy row order where necessary. Select the attempt before applying its grading scale. A failing or ungraded latest attempt contributes zero. Retain every attempt and show which one counted and why. Submission, evaluation and reassignment shall use the same calculation.

### 12.3 Qualification Verification

**FR-QUAL-020:** Admissions staff shall be able to verify or reject qualification sittings and results.

**FR-QUAL-021:** Verification decisions shall record verifier, timestamp, decision, and reason.

**FR-QUAL-022:** Rejected qualification evidence shall remain visible in audit history.

## 13. Programme Choice Requirements

**FR-CHOICE-001:** Applicants shall be able to choose programmes for an application.

**FR-CHOICE-002:** The number of programme choices shall be configurable per intake.

**FR-CHOICE-003:** Each programme choice shall have a rank.

**FR-CHOICE-004:** The system shall prevent duplicate ranks within one application.

**FR-CHOICE-005:** The system shall prevent the same programme from being selected more than once in one application.

**FR-CHOICE-006:** Staff shall be able to amend programme choices before selection if they have permission and record a reason.

**FR-CHOICE-007:** Programme choices shall carry independent evaluation and decision statuses.

**FR-CHOICE-008:** Programme choice options presented to an applicant shall be limited to programmes marked as on offer for the applicable intake and application type (for example, only current Masters programmes on offer shall be selectable for postgraduate applications).

**FR-CHOICE-009:** Programme choice selection shall support lookup by programme code.

**FR-CHOICE-010:** The applicant portal shall allow applicants to download the current list of programmes on offer.

**FR-CHOICE-011:** A programme choice shall capture ranked entry-option or specialization preferences from its versioned Academic Setup catalogue and enforce the configured minimum and maximum selections. These preferences are conversion evidence and do not automatically assign a curriculum or register Modules.

**FR-CHOICE-012:** The applicant shall be able to find offered programmes by academic unit and express unit preferences through their ordered choices. Support first, second and third choices when the intake permits three. Record the owning unit with each submitted choice so reports can reproduce the preference after a hierarchy change.

**FR-CHOICE-013:** Admissions shall be able to configure a choice-change period on an intake for confirmed, undecided cases. During that period the applicant may request a revised set of eligible, unique choices. Authorised staff shall review it in the case workspace, preserve both sets of choices and the reason, and repeat the affected checks before academic review resumes. End the ordinary change path once a choice has an admission decision. Subsequent errors follow FR-SEL-040.

## 14. Eligibility And Selection Requirements

### 14.1 Requirement Sets

**FR-SEL-001:** The system shall allow authorised users to define admission requirement sets by programme, application type, intake scope and effective date.

**FR-SEL-002:** Requirement sets shall support draft, approved, and retired states. Approving a replacement shall retire any overlapping approved version for the same programme, application type, and intake before activating the replacement.

**FR-SEL-003:** Requirement sets shall support minimum total points, gender-specific cutoffs where used, independently configurable English, Mathematics, and Science pass requirements, subject requirements selected from level-specific reference data, subject groups, and alternative-route rules. Historical approved Mathematics-or-Science rules remain valid under their recorded version. Points totals are computed only from A Level results; O Level results carry a grade but no points and shall not contribute to `total_points`.

**FR-SEL-004:** Requirement changes shall not alter historical evaluation results.

**FR-SEL-005:** Requirement sets shall support a small versioned expression/rules JSON for advanced local rules that cannot be represented cleanly by relational subject and points rules.

**FR-SEL-006:** The rules JSON shall be treated as configuration data, stored with the approved requirement-set version, and included in evaluation audit output.

**FR-SEL-007:** Relational qualification groups shall express alternatives by qualification level, minimum count, optional minimum points, and minimum satisfied items. `advanced_rules_v1` shall allow only `all`, `any`, `not`, and allow-listed fact/operator conditions; it shall never execute dynamic code. Supported facts cover applicant category, qualification counts, employment duration, professional-achievement count, prior-UZ history, and entry-option count.

**FR-SEL-008:** Requirement-set approval shall reject malformed or unsupported rules. Every relational and advanced condition shall persist machine-readable evidence, including missing facts and failed conditions.

**FR-SEL-009:** Authorised administrators shall set ordinary programme rules using labelled fields for subjects, minimum grades, total points and alternative qualifications. They shall be able to reuse their academic unit’s common criteria across its programmes and see any programme-specific changes before approving a version. The preview shall explain which facts satisfy each rule using a sample case. Where the institution needs the original programme-specific subject weightings, show the weighted score and its inputs separately for reporting. The recorded A Level total follows FR-QUAL-016. Admission decisions follow FR-SEL-022.

### 14.2 Evaluation

**FR-SEL-010:** The system shall evaluate each programme choice against the applicable requirement set.

**FR-SEL-011:** Evaluation outcomes shall include eligible, conditionally eligible, not eligible, and requires review.

**FR-SEL-012:** Evaluation results shall store total points, rank score, missing requirements, rule results, evaluated timestamp, and evaluator where manual review occurs.

**FR-SEL-013:** The system shall expose missing subject, missing pass, missing points, and missing document reasons in machine-readable form.

**FR-SEL-014:** Alternative routes such as HEXCO, RPL, mature entry, and foreign equivalence shall be supported as route-level eligibility rules with review notes.

**FR-SEL-015:** Eligibility evaluation shall only consider subject results with a passing grade under the applicable grading scale; failed or ungraded results shall be excluded from points and requirement calculations. ZIMSEC is the baseline grading scale; results from other exam bodies (FR-ADM-030) shall be evaluated against the applicable grading scale for that exam body and level (mapping mechanism to the ZIMSEC baseline is an open question — see section 34).

**FR-SEL-016:** Final application submission shall calculate and persist the applicant's total points and calculation timestamp from captured qualification results. Eligibility officers shall use this server-calculated value and shall not enter or override total points manually.

### 14.3 Rolling Admissions Processing

**FR-SEL-020:** Per ADR-0014, the system shall process each submitted, payment-cleared programme choice individually, including after its submission window closes, through Verification, Eligibility, Academic review, Admission decision, Offer, and Response stages. There is no administrator-opened selection round gating this processing.

**FR-SEL-021:** *(Superseded by FR-SEL-020 and ADR-0014. Selection-round draft/open/approved/closed states are retained only on historical `selection_rounds` records and are not used by new processing.)*

**FR-SEL-022:** Eligibility evaluation shall determine whether a programme choice is eligible, conditionally eligible, not eligible, or requires review, using the applicable requirement set. Ranking, quota category, and other institution-defined comparative criteria shall not determine an eligibility outcome or an admission decision.

**FR-SEL-023:** Active staff assigned directly to the programme's highest academic-unit ancestor immediately below the institution shall be able to record an advisory `Recommend admission` or `Recommend rejection` for programme choices owned anywhere in that unit's descendant tree.

**FR-SEL-024:** Academic recommendations and admission decisions shall record the acting user and timestamp, and a reason where the outcome is a rejection or an override of the recommendation.

**FR-SEL-025:** *(Superseded by FR-SEL-020 and ADR-0014. There is no batch review or approval step; each programme choice reaches its own admission decision independently.)*

**FR-SEL-026:** Admissions shall verify Finance's recorded clearance for a fee-required application, or the snapshotted fee-free policy, alongside required sections, documents, qualifications and duplicate checks. Record the result in the audited application clearance while retaining the internal under-review status.

**FR-SEL-027:** The system shall automatically create an academic review for the highest-ranked eligible, unblocked programme choice as soon as it becomes eligible, and shall resolve its recommendation unit from the programme-owning leaf to the root academic unit whose parent is null. This creation is automatic, not a manual "release" action, and does not depend on an open selection round.

**FR-SEL-028:** The academic review shall snapshot the owning leaf, resolved highest academic unit, and full ancestor path so later hierarchy changes do not silently move active work.

**FR-SEL-029:** Recommendation authority shall belong to every active staff member assigned directly to the snapshotted highest academic unit and to System Administrators under FR-ROLE-018. A recommendation shall remain advisory and shall neither admit the application nor create an offer.

**FR-SEL-030:** Admissions shall approve admission or reject each programme choice directly against its academic recommendation, recording a mandatory reason for a rejection or for any override of the recommendation. Only this admission decision creates the record that can generate an offer.

**FR-SEL-031:** Programme choices shall be processed sequentially by applicant preference rank. An open academic review or an admitted decision on a choice shall block lower-ranked choices. After Admissions approves a rejection, the system shall open the next lower-ranked eligible choice with available `GENERAL` capacity. If none exists, it shall search automatically eligible intake programmes with capacity by academic proximity, then descending minimum-points requirement and programme code. If no candidate exists, the application shall be rejected.

**FR-SEL-032:** Spreadsheet export shall be an audited reporting option and shall not serve as a workflow handoff or application status.

**FR-SEL-033:** Every Admissions workflow stage shall show the applicant’s full display name and application number, with a direct action to open the consolidated applicant profile. The application number is the only Admissions reference shown to staff and applicants on screens, in search results, reports, exports, letters and notifications. The applicant number is internal and must never be displayed, even when there is no application number. Academic-unit access to that profile shall remain read-only and scoped to an active assignment at the exact snapshotted highest academic unit.

**FR-SEL-034:** The consolidated applicant profile shall show a vertical six-stage workflow tracker for Verification, Eligibility, Academic review, Admission decision, Offer, and Response. Each stage shall derive its completed, current, pending, or not-applicable state from the persisted workflow records and show the relevant programme, academic unit, outcome, and event timestamp where available.

**FR-SEL-035:** The admin portal shall present a single compact Admissions table with columns for Applicant, Application, Intake/type, Programme, Points, Payment, Stage, Updated, and Open, supporting server-side search, pagination, and filters for stage, intake, application type, programme, and outcome. Separate pages for verification, evaluation, selection, academic release, recommendations, decisions, and offers are retired; their routes redirect to this table filtered to the equivalent stage.

**FR-SEL-036:** An institution-wide alternative shall be appended as an `ADMISSIONS_REASSIGNMENT` choice without rewriting submitted applicant preferences or consuming the configured applicant-choice maximum. The system shall snapshot its catalogue and eligibility evidence before opening academic review.

**FR-SEL-037:** Reassignment capacity shall be reserved while a choice is in academic review and remain occupied while it is admitted, offered, or converted. The system shall lock the intake's `GENERAL` programme quotas while selecting a candidate so concurrent decisions cannot allocate the same last place. A missing `GENERAL` quota shall make a programme unavailable for automatic reassignment.

**FR-SEL-038:** Every approved rejection shall persist an audited reassignment event containing the rejected choice, selected choice where present, routing outcome, actor, timestamp, and machine-readable eligibility, capacity, academic-proximity, ordering, and exhaustion evidence.

### 14.4 Withdrawals, intake moves and corrections

**FR-SEL-039:** Before conversion, an applicant may request withdrawal of their own application. Authorised Admissions staff shall action the request or record an institutional withdrawal with the reason and supporting authority. Preserve the application and choices, close outstanding reviews, withdraw any current offer, release its place once and notify the applicant. A decline applies to one offer. A withdrawal applies to the application. After conversion, Registry owns student withdrawal.

**FR-SEL-040:** Admissions shall be able to request and approve a reasoned correction of a confirmation, admission, rejection or acceptance recorded in error, under FR-ROLE-011. Record the original decision, the evidence, decision maker and effective time. Supersede affected outcomes, reconcile reserved places, withdraw or reissue the affected letter and notify the applicant. Only the applicant may give a fresh acceptance. After conversion, Registry shall decide changes to enrolment or registration and Finance shall decide any financial correction. Show the case as pending until the affected services confirm the outcome. Preserve the original response, student identity and posted transactions.

**FR-SEL-041:** Authorised Admissions staff shall be able to move an undecided applicant, or an accepted applicant who has not registered, to another eligible intake with a reason. Check registration with Student Records, destination availability and eligibility, and the disposition of the existing fee with Finance. Record origin and destination, retain the original choices, offer and payment references, and show any fresh review or applicant response required. An accepted applicant moved back to undecided shall receive the revised outcome and must respond to any new offer. Registry shall govern any change to an already converted enrolment. Repeat requests shall have one recorded effect. The same rule applies to an individual or an authorised list of eligible cases, with a result for each case.

## 15. Application Payment Requirements

**FR-PAY-001:** The system shall generate a payment reference for application fees.

**FR-PAY-002:** Payment references shall include application, amount due, currency, base currency, exchange rate if available, and status.

**FR-PAY-003:** The system shall accept payment confirmations from configured providers.

**FR-PAY-004:** Provider transaction references shall be unique per provider.

**FR-PAY-005:** Confirmed application payments shall be available for finance reconciliation.

**FR-PAY-006:** ZWG payments shall be converted to USD base amount only when an effective rate exists.

**FR-PAY-007:** If no effective exchange rate exists, the payment shall remain unrated and require finance review.

**FR-PAY-008:** Finance shall issue or link a receipt for each confirmed application payment. The applicant shall be able to retrieve their receipt, and authorised Accounts staff shall be able to look it up by the application or payment reference.

**FR-PAY-009:** Applications that require a fee shall not enter admissions review, eligibility evaluation, or academic review until payment is confirmed or an authorised waiver/override is recorded.

**FR-PAY-010:** The applicant portal shall show the fee amount, payment reference, payment status, and next action before submission.

**FR-PAY-011:** A payment confirmation, waiver, or override shall clear the Admissions payment gate only through an idempotent, auditable contract. A browser return, uploaded payment evidence, or applicant-visible success message shall not clear the gate by itself.

**FR-PAY-012:** Finance shall support the legacy mobile-money workflow using the direct EcoCash Online Payments contract. Where enabled, the applicant initiates payment against their existing fee reference, completes it on their device and can check a pending attempt without starting another debit. Finance shall distinguish pending, failed and confirmed outcomes, reconcile the provider reference and issue or link one receipt. A repeat enquiry or confirmation shall preserve the original attempt and receipt. Bank evidence and hosted card remain available according to ADR-0013. Provider enablement, supported currencies and live acceptance are Finance decisions.

## 16. Offer Requirements

### 16.1 Offer Generation

**FR-OFFER-001:** Per ADR-0014, the system shall generate one offer directly from an approved admission decision on a programme choice, without an offer batch.

**FR-OFFER-002:** Offers shall include application, selected programme choice, programme, intake, offer type, conditions, registration date, orientation date, commencement date, and acceptance deadline.

**FR-OFFER-003:** Offer types shall include firm and conditional.

**FR-OFFER-004:** Offers shall support draft, approved, sent, accepted, declined, expired, withdrawn, and converted states.

**FR-OFFER-005:** Offer numbers shall be unique.

**FR-OFFER-006:** The stored letter shall identify the programme, intake and academic year, conditions, required registration documents or actions, applicable dates, Finance fee summary and acceptance deadline. Admissions shall be able to select approved wording for local, international, postgraduate research and transfer cases using a common template. For a conditional offer, record each condition and its evidence, due date and fulfilment decision.

**FR-OFFER-007:** Authorised calendar staff shall set registration, orientation and commencement dates once for an intake. They may set a programme exception for any date that differs. Before publication, Admissions shall see each effective date and its source. A programme exception takes precedence over the intake default for that date. Store the resolved dates with the letter version. Changes to the calendar apply to future letters.

### 16.2 Offer Batches (Retired)

**FR-OFFER-010:** *(Superseded by ADR-0014. Offer batches are retired as an active concept; the system no longer supports creating, approving, or dispatching an offer batch.)*

**FR-OFFER-011:** *(Superseded by ADR-0014.)*

**FR-OFFER-012:** *(Superseded by ADR-0014.)* Historical `offer_batches` records remain visible in audit and case history only.

### 16.3 Offer Documents And Dispatch

**FR-OFFER-020:** The system shall generate offer letters as stored generated documents.

**FR-OFFER-020A:** Offer creation shall request document generation through the versioned integration event contract. Offer approval and dispatch shall remain blocked until Documents and Reporting confirms that the generated PDF is stored in S3-compatible object storage.

**FR-OFFER-021:** The system shall support dispatch by email and other configured delivery methods.

**FR-OFFER-022:** Dispatch records shall include delivery method, recipient, sent timestamp, provider message ID where available, and status.

**FR-OFFER-023:** When postal delivery is configured, authorised Admissions staff shall be able to record dispatch of the published letter with its document version, recipient address, date sent, operator and tracking reference where available. Show generation, portal publication, email attempts, postal dispatch and applicant response as separate events. A postage entry shall leave the applicant's response unchanged.

### 16.4 Offer Response

**FR-OFFER-030:** Applicants shall be able to accept or decline an offer before the deadline.

**FR-OFFER-031:** Offer response shall record response, timestamp, actor, and notes.

**FR-OFFER-032:** Only accepted offers shall be eligible for student conversion.

**FR-OFFER-033:** Declined offers shall release the occupied place according to institution rules.

### 16.5 Programme Offer-Letter Export

**FR-OFFER-040:** The Admissions table shall provide a `Print offer letters` action that opens a modal requiring an intake and a programme before export.

**FR-OFFER-041:** The export modal shall show the number of eligible published letters for the selected intake and programme before download.

**FR-OFFER-042:** Export shall include only the latest published document version for each current offer in the selected intake and programme. Drafts, generating or failed documents, withdrawn offers, superseded document versions, and deleted records shall be excluded.

**FR-OFFER-043:** Sent, accepted, declined, expired, and converted offers shall be treated as published records for export purposes. Email delivery failure shall not exclude an otherwise portal-published offer.

**FR-OFFER-044:** The system shall support exporting the selected offer letters as one merged, print-ready PDF ordered by applicant name and application number, or as one ZIP containing the individual PDFs with entries named using the application and offer numbers.

**FR-OFFER-045:** Programme offer-letter export is a read-only reporting operation. It shall never create, approve, decide, or dispatch an offer, change an offer or application status, publish a document, send an email, or introduce a batch lifecycle.

**FR-OFFER-046:** Every export shall record the requesting user, intake, programme, format, included document count, and timestamp as audit evidence.

**FR-OFFER-047:** Documents and Reporting shall maintain a programme, intake, publication timestamp, applicant ownership, and latest-version projection from an offer-publication event, so exports can be served without querying Admissions directly.

## 17. Applicant-To-Student Conversion Requirements

**FR-CONV-001:** The system shall convert accepted offers into student records through a controlled service.

**FR-CONV-002:** Conversion shall be transactional.

**FR-CONV-003:** Conversion shall be idempotent so repeated requests do not create duplicate students.

**FR-CONV-004:** For a first-time student, Student Records shall reserve a unique permanent registration number when preparing the letter or, for older offers, at dispatch. Display it in parentheses after the name on the official letter and published portal offer. Conversion reuses it (ADR-0033). By default, local numbers shall use `RYY####C` and foreign numbers shall use `FRYY####C`, where `YY` is the final two digits of the cohort year and `C` is selected from configured letters that exclude characters easily confused with numbers. Draw the four digits and final letter together using a cryptographically secure random generator. Keep the allocation sequence internal and exclude all previously assigned or reserved numbers. The final letter is random and does not validate the digits.

**FR-CONV-005:** Conversion shall link the source applicant and accepted offer to the verified existing student profile or create one for a first-time student.

**FR-CONV-006:** Conversion shall create an initial student programme enrolment.

**FR-CONV-007:** Conversion shall provision or ensure a student finance account.

**FR-CONV-008:** Conversion shall provision student portal access according to the configured identity workflow.

**FR-CONV-009:** Conversion shall mark the application, offer, and programme choice as converted.

**FR-CONV-010:** Conversion shall preserve the full applicant and admissions history.

**FR-CONV-011:** For an accepted returning student, Registry shall be able to verify the previous registration number against the historical identity and link the new enrolment to that student and permanent number. An ambiguous match shall pause conversion for Registry review. A retry shall reuse the same student, enrolment and Finance account. FR-APP-025 still governs application creation. A returning student with a historical student record can use this workflow on an accepted case. A returning applicant may start an application for a different open intake.

## 18. Student Records Requirements

These requirements preserve the Functional Requirements 4.2 baseline and define the complete Student Records operator and student journeys. Delivery may be incremental, but no requirement is removed unless an accepted ADR names the superseded outcome.

**FR-STU-001:** The system shall maintain student profiles with student number, identity link, source applicant, demographic details, contact details, disability status, sponsor information, and status.

**FR-STU-002:** The system shall maintain student status history.

**FR-STU-003:** The system shall support student programme enrolments.

**FR-STU-004:** The system shall support programme changes, transfers, deferments, suspensions, withdrawals, and reactivations with workflow approval.

**FR-STU-005:** The system shall preserve historical student programme assignments.

**FR-STU-006:** The system shall maintain governed student types including regular, part-time, block-release, distance, occasional, winter-school, and exchange classifications.

**FR-STU-007:** The student status lifecycle shall support provisioning, active, suspended, deferred, withdrawn, graduated, deceased, expelled, and inactive states with effective dates and an append-only status history.

**FR-STU-008:** Students shall be able to maintain their permitted phone, postal and residential addresses, emergency contact, next-of-kin, and relevant medical/wellbeing information without being able to edit their official identity, student number, status, or student type.

**FR-STU-009:** Authorised staff shall have a paginated student register showing profile, status, student type, contact, and lifecycle history. Access shall use Student Records semantic capabilities and shall not depend on a fixed Keycloak realm-role name.

**FR-STU-010:** Student status and student-type changes shall record a reason and requester and require a decision by a different authorised staff member. Approval shall atomically update the profile and append the corresponding lifecycle evidence; rejection shall leave the profile unchanged.

**FR-STU-011:** Programme transfer and change requests shall preserve the source enrolment, approved target programme/version, source and target hierarchy snapshots, credit or equivalence evidence, decisions, and effective date. The ordered route shall contain current department, target department, current faculty, target faculty, Registry credit-evaluation, and Registry final-approval stages, skipping only a redundant target unit or faculty stage. Rejection at any stage shall leave the source unchanged; only Registry final approval shall close it as transferred and create a new enrolment rather than rewriting history.

**FR-STU-012:** Student identity cards shall be versioned official generated documents with photo, programme and academic-unit snapshots, barcode payload, issue and expiry dates, and append-only issue, replacement, lost/stolen, expiry, and cancellation events.

**FR-STU-013:** Student Records staff actions shall be divided into service-owned semantic capabilities for profile read, lifecycle request, lifecycle approval, conversion, registration management, academic compatibility review, curriculum-usage read, and reporting. Core Identity shall compose and assign those capabilities under ADR-0021 and project approved roles to Keycloak.

## 19. Registration Requirements

**FR-REG-001:** The system shall support student registration sessions by academic period.

**FR-REG-002:** Students and authorised staff shall register Modules only from an approved curriculum. If an enrolment has no assigned version, Academic Setup shall resolve the approved version effective on the academic period start date. Previewing the catalogue shall leave the enrolment unchanged. Creating the first registration draft shall assign the resolved version atomically. Without an applicable approved version, registration shall remain blocked.

**FR-REG-003:** The system shall automatically include compulsory modules where institution rules require it.

**FR-REG-004:** The system shall support elective selection, carry modules, repeat modules, late registration, and registration amendments.

**FR-REG-005:** Per ADR-0019, successful final registration completion shall automatically confirm registration without separate academic-unit or Registry approval. Completion shall require the student's declaration, ownership, active student/enrolment, and current approved curriculum validation. Authorised Registry-assisted completion shall use the same validation. Historical pending sessions may be completed explicitly; rejected and cancelled sessions shall not be automatically approved. The transition, audit history, and downstream outbox events shall be atomic and safe to retry.

**FR-REG-006:** Confirmed registration shall be available to finance for billing and to assessment/exams for operational planning.

**FR-REG-007:** The permanent student number shall also be the registration number. Registration sessions shall reuse it and shall not generate a separate `REG-` identifier. The system shall prevent duplicate registration records for the same student, academic period, and programme version.

**FR-REG-008:** Academic periods shall expose governed normal, late, add/drop, and amendment registration windows. Applicability may be narrowed by programme level, programme, academic unit, student type, or study stage, and overlapping equally specific active windows shall fail closed.

**FR-REG-009:** Completion shall validate prerequisites, corequisites, timetable compatibility, Module capacity, progression and prior-stage completion, financial clearance where configured, and minimum/maximum Module and credit limits against authoritative service projections.

**FR-REG-010:** Compulsory, required carry, and required repeat Modules shall be included automatically. The system shall distinguish normal, elective, carry, and repeat selection sources and publish repeat/late billing facts without calculating Finance-owned charges.

**FR-REG-011:** Every bypassed completion rule shall require a reasoned, scoped, time-bound override requested and approved by different authorised staff members. An expired, wrong-scope, already-consumed, or unapproved override shall fail closed.

**FR-REG-012:** A confirmed registration shall be immutable. Add/drop and other corrections shall create a versioned amendment containing before/after Module snapshots, reason, requester, decision where required, application evidence, and downstream outbox facts.

**FR-REG-013:** Normal-window amendments that satisfy all rules may apply automatically. A closed-window amendment or rule bypass shall require an approved override or independent amendment approval according to the configured policy.

**FR-REG-014:** Module-capacity reservation and final registration confirmation shall be concurrency safe and shall not oversubscribe a governed capacity under simultaneous requests.

**FR-REG-015:** Student Records shall expose scoped operational registers and export requests for enrolment, class lists, registration progress, lifecycle changes, late registrations, amendments, capacity exceptions, and override usage.

**FR-REG-016:** When the applicable registration policy requires Finance clearance, Student Records shall request it through an idempotent versioned event and shall fail closed until a current Finance-owned USD-base evaluation is projected. The student or authorised staff may request a fresh evaluation; neither may capture or override the Finance result directly.

**FR-REG-017:** Academic Setup shall remain authoritative for prerequisite, corequisite, capacity, timetable, and offering-policy versions. Assessment and Results shall remain authoritative for published Module results and progression decisions. Superseded source evidence shall not remain eligible for registration.

**FR-REG-018:** Registration exports shall snapshot the selected type, scope, columns, rows, requester, and output format before asynchronous generation. Documents and Reporting shall store PDF, UTF-8 CSV, and XLSX outputs as official documents, return completion or terminal failure through an idempotent event, and authorize downloads to the requesting user.

## 20. Finance Requirements

**FR-FIN-001:** The system shall maintain student finance accounts.

**FR-FIN-001A:** A student finance account shall use the permanent student/registration number as its account number. Finance shall not allocate a separate student-account identifier.

**FR-FIN-002:** The system shall support fee catalogues for application fees, programme fees, module fees, accommodation fees, dining fees, graduation fees, and institution-defined charges.

**FR-FIN-003:** The system shall generate invoices and invoice lines from approved billing events.

**FR-FIN-004:** The system shall record payments, receipts, allocations, reversals, and adjustments.

**FR-FIN-005:** Posted finance records shall be immutable; corrections shall use reversals or credit notes.

**FR-FIN-006:** The system shall support cashbook, bank reconciliation, payment suspense, and GL postings in later finance phases.

**FR-FIN-007:** All finance posting shall preserve USD base currency and rate-source evidence for foreign or ZWG transactions.

**FR-FIN-008:** Finance officers shall be able to configure an application fee as a draft with programme level, optional applicant category, amount, transaction currency, effective-from instant, and optional effective-until instant; activation shall require complete rated pricing and the maker-checker decision in FR-ROLE-011.

**FR-FIN-009:** Finance shall expose one application-fee resolution contract that evaluates fee context, programme level, applicant category, and effective instant, rejects ambiguous matches, and returns the resolved structure and total transaction amount. Admissions shall use this contract when pricing a new application.

## 21. Assessment Requirements

**FR-ASMT-001:** The system shall allow assessment schemes to be defined for module offerings.

**FR-ASMT-002:** Assessment schemes shall support components such as coursework, practical, in-class test, and final exam.

**FR-ASMT-003:** Components shall support weights, maximum marks, capture windows, and approval status.

**FR-ASMT-004:** Authorised instructors shall be able to capture and upload assessment marks.

**FR-ASMT-005:** The system shall calculate aggregate coursework and component totals from approved rules.

**FR-ASMT-006:** Mark changes after submission shall require amendment workflow and audit.

## 22. Exams And Timetabling Requirements

**FR-EXAM-001:** The system shall support exam sessions by academic period, test type, and date range.

**FR-EXAM-002:** The system shall maintain exam venues, venue types, capacity, and availability.

**FR-EXAM-003:** The system shall maintain module exam requirements and durations.

**FR-EXAM-004:** The system shall generate master timetable entries from registered students, module requirements, venues, and slots.

**FR-EXAM-005:** The system shall detect student timetable clashes.

**FR-EXAM-006:** The system shall generate student exam timetables from approved master timetable entries.

**FR-EXAM-007:** Exam timetable changes shall be auditable.

## 23. Results And Progression Requirements

**FR-RES-001:** The system shall maintain module results with coursework, exam mark, final mark, grade, remark, and status.

**FR-RES-002:** The system shall support result calculation runs.

**FR-RES-003:** The system shall support moderation and approval workflow before publication.

**FR-RES-004:** The system shall support programme progression decisions based on approved rules.

**FR-RES-005:** The system shall publish approved results in controlled batches.

**FR-RES-006:** Published results shall not be overwritten; corrections shall use amendment records.

**FR-RES-007:** Official result slips, transcripts, certificates, and statements shall be generated and stored as generated documents.

## 24. Accommodation Requirements

**FR-ACC-001:** The system shall maintain accommodation premises, halls, rooms, facilities, room types, rates, and allocation periods.

**FR-ACC-002:** Students shall be able to apply for accommodation when an application period is open.

**FR-ACC-003:** The system shall support allocation groups and rules based on disability, gender, programme, sponsor, level, location, payment state, and institution-defined priorities.

**FR-ACC-004:** The system shall support waiting lists, allocations, room moves, swaps, withdrawals, blacklists, damages, check-in, and check-out.

**FR-ACC-005:** Accommodation billing events shall integrate with finance.

**FR-ACC-006:** Accommodation staff shall have operational reports for occupancy, allocation, unpaid students, gender, disability, country, and priority groups.

## 25. Dining Requirements

**FR-DINE-001:** The system shall maintain dining halls, meal options, meal service times, and attendants.

**FR-DINE-002:** The system shall assign students to dining halls or dining plans.

**FR-DINE-003:** The system shall capture meal attendance events.

**FR-DINE-004:** The system shall maintain student dietary requirements.

**FR-DINE-005:** Dining reports shall support statistics by dining hall, meal, period, and student group.

## 26. Staff And Teaching Assignment Requirements

**FR-STAFF-001:** The system shall maintain staff profiles with staff number, department or academic-unit assignment, contact details, and status.

**FR-STAFF-002:** Staff profiles may be linked to system users.

**FR-STAFF-003:** The system shall support teaching assignments by module offering.

**FR-STAFF-004:** The system shall support academic-unit leadership terms and nominations where configured.

**FR-STAFF-005:** The system shall support staff service assignments such as dining attendants or exam invigilators in later phases.

## 27. Awards And Graduate Tracing Requirements

**FR-AWARD-001:** The system shall maintain award definitions.

**FR-AWARD-002:** The system shall maintain award sponsors.

**FR-AWARD-003:** The system shall support award nominations and student award records.

**FR-AWARD-004:** The system shall support graduate tracer records for alumni follow-up.

## 28. Reporting And Generated Documents

**FR-RPT-001:** The system shall provide operational reports for admissions, student records, finance, registration, exams, results, accommodation, dining, and audit.

**FR-RPT-002:** Reports shall respect institution and role scope.

**FR-RPT-003:** Reports shall support export where authorised.

**FR-RPT-004:** Official outputs shall be generated as stored generated documents.

**FR-RPT-005:** Generated documents shall record template, input parameters, owner, generated by, generated at, storage key, checksum, and publication status.

**FR-RPT-006:** The system shall support preview and download of generated documents through controlled access.

**FR-RPT-007:** Admissions and authorised readers shall be able to report demand by choice rank, programme and academic unit, applicant status registers, offers, acceptances versus registrations, intake moves, SAR and research-degree schedules, and schools attended by accepted students. Provide breakdowns by gender, disability and staff-dependant status and the Education applicant and outcome lists. Support intake, year and unit filters and authorised spreadsheet or PDF export. Count applicants separately from choices. Historical reports retain the original decision labels. Current reports use the rolling stages. Access to an aggregate shall be assignable independently of access to named registers, contact details and exports.

**FR-RPT-008:** Approved admissions schedules and letters shall take office holders and signatories from effective institution and academic-unit assignments. Legacy outputs name the Dean, Deputy Registrar (Academic) and Vice-Chancellor. An office holder appearing on a document shall gain decision access only through an explicit assignment under section 6.

**FR-RPT-009:** Staff shall be able to leave an import, calculation, report or export running, find their tasks in one searchable history from any staff workspace and reopen results or download completed files within their current permissions and the applicable retention period.

## 29. Notifications

**FR-NOTIF-001:** The system shall send notifications for application submission, missing documents, payment confirmation, verification decisions, offer dispatch, offer response, conversion, registration actions, and workflow tasks.

**FR-NOTIF-002:** Notification events shall be recorded with recipient, channel, status, and provider reference where available.

**FR-NOTIF-003:** Failed notification delivery shall not silently change business state.

**FR-NOTIF-004:** Offer dispatch shall email an attachment-free notification to the applicant's primary registered email only. Only authorised staff can preview or download the official letter.

**FR-NOTIF-005:** Email delivery status shall be tracked as Queued, Sent, Failed, or Bounced, and shall be visible to Admissions staff on the offer.

**FR-NOTIF-006:** The offer and response actions shall remain available in the applicant portal even if email delivery fails.

**FR-NOTIF-007:** Admissions staff shall be able to retry a failed or bounced offer email through a controlled retry action, and the retry shall be recorded as separate delivery evidence.

**FR-NOTIF-008:** Publishing and sending an offer shall be idempotent: retrying the publish-and-send action after a partial failure shall not create a duplicate publication, a duplicate email, or a duplicate audit record for a delivery that already succeeded.

## 30. Migration Requirements

**FR-MIG-001:** The system shall preserve legacy identifiers in dedicated legacy mapping fields or mapping tables.

**FR-MIG-002:** Legacy applicant records shall migrate into separate applicant and application records.

**FR-MIG-003:** Legacy O Level and A Level result records shall migrate into qualification sittings and qualification results.

**FR-MIG-004:** Legacy Faculty and Department records shall migrate into configurable academic units.

**FR-MIG-005:** Legacy Course records shall migrate into Module records.

**FR-MIG-006:** Legacy programme choices shall be deduplicated before enforcing new uniqueness constraints.

**FR-MIG-007:** Migration shall not overwrite official historical records.

**FR-MIG-008:** Migration and redesign shall preserve fulfilment of the extracted original legacy requirements unless a requirement is explicitly superseded.

**FR-MIG-009:** Reconcile each in-scope legacy admissions action and report to a current requirement, an equivalent configured duty, or a named superseding decision before cutover. Use the legacy group menus, controllers and actual group assignments where available. A narrower duty such as research admissions, confirmation only or reporting only must have a successor with the same business scope. Include any local group absent from section 6.1, and have the business owner resolve unmapped duties before enabling its replacement. Retain unresolved entries with the source evidence, owner and pending decision. Retain the original group and action references for audit.

## 31. Non-Functional Requirements

### 31.1 Security

**NFR-SEC-001:** The system shall enforce authentication for all non-public operations.

**NFR-SEC-002:** The system shall enforce role and academic-unit scope authorisation on protected resources.

**NFR-SEC-003:** Sensitive actions shall be auditable.

**NFR-SEC-004:** Uploaded files shall be validated for allowed type and size.

**NFR-SEC-005:** Authorization shall be evaluated at the point of the business action against a semantic capability and concrete scope. Route visibility and client-side controls shall not be treated as enforcement.

**NFR-SEC-006:** Invalid, retired, unknown, or unscoped capability grants shall fail closed and shall never broaden access through a default institution scope.

**NFR-SEC-007:** Critical authorization publication, assignment, and revocation changes shall enforce the maker-checker rule and the Sysadmin exception in ADR-0026 on the server and retain an immutable decision snapshot.

**NFR-SEC-008:** Keycloak synchronization credentials shall be limited to the dedicated authorization client and required user/group mapping operations; they shall not be exposed to the browser.

**NFR-SEC-009:** Registration-number verification shall check only the profile for the applicant under review. Unknown numbers and identity mismatches shall return the same status and message. Protect every registration-number search, including Finance account aliases, register filters and report requests, with the shared `@RegistrationNumberLookup` limit. Maintain one rolling budget per authenticated subject across workers, endpoints and token refreshes. Default to 20 searches per minute and five verification attempts per five minutes. Charge a new search when filters change. Keep existing permissions and data scopes. Deny excess requests with HTTP 429 and `Retry-After`. If the limit store is unavailable, return HTTP 503 before querying records.

### 31.2 Data Integrity

**NFR-DATA-001:** The system shall enforce database constraints for natural uniqueness rules such as application number, student number, programme choice rank, provider transaction reference, and one application per intake per national ID.

**NFR-DATA-002:** The system shall use transactional boundaries for applicant submission, offer response, conversion, billing, and result publication.

**NFR-DATA-003:** The system shall use append-only histories for status changes where audit matters.

**NFR-DATA-004:** Every business table migration shall add `created_by_user_id`, `modified_by_user_id`, `deleted_at`, `deleted_by_user_id`, `version`, and the Hibernate Envers audit table.

**NFR-DATA-005:** Services shall reject stale updates when the submitted entity version does not match the current row version.

### 31.3 Performance

**NFR-PERF-001:** Applicant application pages shall load within an acceptable operational time under normal admission traffic.

**NFR-PERF-002:** Selection and evaluation jobs shall support batch processing.

**NFR-PERF-003:** Reports with large datasets shall run asynchronously where synchronous execution would degrade user experience.

### 31.4 Availability And Recovery

**NFR-OPS-001:** Critical workflows shall avoid partial state after failures.

**NFR-OPS-002:** The system shall support retryable background jobs for notifications, document generation, and batch evaluations.

**NFR-OPS-003:** The system shall record job failures with enough context for operational support.

**NFR-OPS-004:** Documents and Reporting shall run self-hosted OCR asynchronously after malware scanning and durable S3-compatible storage, retry transient failures no more than three times, and never log extracted document text or personal values.

### 31.5 Usability

**NFR-UX-001:** Applicant and staff workflows shall show clear status, required actions, and validation feedback.

**NFR-UX-002:** The system shall use modal confirmation patterns suitable for the frontend, with SweetAlert preferred over browser alert or confirm dialogs.

**NFR-UX-003:** User-facing academic text shall use Module terminology.

**NFR-UX-004:** Each operational page shall serve one primary user goal, expose one visually clear primary action for that goal, use plain task-oriented labels, and show the current status and next required action without requiring the user to infer the workflow from internal status codes.

**NFR-UX-005:** Release 1 applicant and staff workflows shall be keyboard operable, expose accessible names for interactive controls, preserve visible focus, and avoid page-level horizontal scrolling at viewport widths from 390 pixels upward. Data tables may use a labelled, intentionally scrollable region where a compact alternative would hide essential information.

**NFR-UX-006:** Before Release 1 acceptance, representative users from applicant, Admissions, Finance, and system-administration roles shall complete the scripted acceptance journeys without coaching. At least 90 percent of tasks shall be completed successfully, no participant shall encounter a release-blocking usability defect, and all observed confusion or facilitator intervention shall be recorded as acceptance evidence.

**NFR-UX-007:** A form shall use a dedicated main-content workspace inside the authenticated application shell when it contains seven or more data-entry fields, two or more semantic form sections, a step-by-step journey, or a repeatable collection whose size is controlled by the user. The system sidebar and global top bar shall remain visible and usable; opening the form shall replace the register or detail content, not launch a full-screen overlay outside the system skin. Side panels shall be limited to short contextual edits and read-only supporting detail. Large-form workspaces shall provide a clear title, purpose, back or cancel path, one primary completion action, and a mobile layout that does not introduce nested horizontal scrolling.

## 32. Release Scope Recommendation

### Release 1: Core, Admissions, And Application-Fee Finance

Release 1 should include:

- Institution profile setup.
- Split service boundaries for Core/Identity, Academic Setup, Admissions, Finance, Student Records/Registration, Assessment/Results, Exams/Timetabling, Accommodation, Dining, Documents/Reporting, and Notifications.
- Governed dynamic roles, scoped user/group assignments, effective-access simulation, and Keycloak projection.
- Academic-unit setup.
- Academic calendar and intakes.
- Programme and Module setup.
- Intake-owned admissions windows.
- Application types and route readiness.
- Finance-owned application-fee catalogue, effective pricing, route linkage, payment references, payment confirmation, waiver, reconciliation evidence, and receipts.
- Subject catalogue and grading scales.
- Applicant portal.
- Qualification capture.
- Programme choices.
- Application payment reference and confirmation.
- Staff verification.
- Eligibility evaluation.
- Rolling per-applicant academic review and admission decisions (ADR-0014).
- Offer generation, response, and programme offer-letter export.
- Applicant-to-student conversion.
- Generated offer documents.
- Audit events and core reports.

### Release 2: Student Registration And Full Student Finance

Release 2 should include:

- Student records.
- Programme enrolment management.
- Registration sessions.
- Module registration.
- Student accounts.
- Invoices.
- Payments, receipts, allocations, reversals.
- Registration billing.

### Release 3: Assessment, Exams, Results

Release 3 should include:

- Assessment schemes.
- Mark capture.
- Exam sessions and timetables.
- Module results.
- Progression decisions.
- Official result outputs.

### Release 4: Student Services

Release 4 should include:

- Accommodation.
- Dining.
- Awards.
- Graduate tracing.

## 33. Acceptance Criteria For Release 1

Release 1 shall be accepted only when:

1. The eMhare institution profile can be configured with academic units, periods, intakes, programmes, and modules.
2. A system administrator can manage users, governed capability-based role versions, scoped user/group assignments, independent authorization approvals, effective-access simulation, Keycloak projection status, reference data, workflows, login events, audit events, and the Core operational report from the administration workspaces.
3. An intake can be opened as the application window only after its programme targets, route mappings, required sections, documents, references, and fee or fee-free policy are ready.
4. A Finance officer can draft an application fee by programme level and applicant category, with currency and effective dates. A second authorised Finance operator can activate a complete, rated price. An ordinary maker's self-approval is denied. A Sysadmin with the same decision permission can use the audited exception in FR-ROLE-011 and must satisfy the same pricing checks.
5. Application creation resolves the one applicable active Finance fee by route, programme level, applicant category, and effective instant; a missing, expired, future, category-mismatched, or ambiguous fee prevents pricing and exposes a clear corrective action.
6. An applicant can sign in, complete the required sections, upload evidence, select unique ordered choices and see the amount, reference, status and next action. For a fee-required case, the applicant can submit with uploaded proof pending verification. Admissions review waits for Finance clearance or an authorised waiver or override. An applicant on a fee-free route can submit without a payment reference.
7. A fee-required application cannot enter verification, eligibility, or academic review until Finance confirms payment or an authorised waiver/override is recorded; neither uploaded evidence nor a hosted-payment browser return clears the gate by itself.
8. Admissions staff can inspect one consolidated case workspace, verify required sections, documents, qualifications, duplicate-check evidence, and payment clearance, and confirm or invalidate the clearance with an audit reason.
9. On confirmed clearance, the system automatically evaluates each programme choice and shows the eligible, conditionally eligible, not eligible, or requires-review outcome with the rule evidence used.
10. For the highest-ranked open eligible choice, the system automatically creates an academic review at the resolved highest academic unit; authorised staff can recommend admit or reject, and Admissions can approve admission, reject, or return the recommendation with the required reason. No selection round, academic release, quota gate, or offer batch is required.
11. After Admissions approves a rejection, routing considers lower choices with available general capacity, then qualifying alternatives under FR-SEL-031. With no candidate it records rejection. An open review or admitted decision blocks lower choices.
12. An approved admission decision can generate, publish, and dispatch one official offer letter that is stored as a versioned generated document.
13. Applicants can accept or decline published offers, and duplicate or conflicting responses are rejected idempotently.
14. An accepted offer can be converted once into a student profile and programme enrolment, with idempotent finance-account and student-portal-access provisioning hooks and no duplicate student.
15. Major status changes, administrative corrections, payment decisions, workflow decisions, offer actions, and conversion actions are queryable as immutable audit evidence with actor, timestamp, subject, and reason where required.
16. Database constraints reject duplicate programme ranks and duplicate programmes within one application.
17. ZWG pricing or payment remains unrated when no effective rate exists and never substitutes a 1:1 USD rate.
18. The Release 1 scripted browser journeys pass at desktop and 390-pixel mobile widths without unexpected page-level horizontal scrolling, inaccessible primary controls, browser alert/confirm dialogs, unclear next actions, or a form that violates the in-shell workspace rule in NFR-UX-007.
19. Focused backend, contract, frontend unit, and Playwright suites for changed Release 1 behaviour pass, changed executable code meets the project coverage threshold, and the full repository quality gate has no unresolved Release 1 failure.
20. Representative-user usability acceptance satisfies NFR-UX-006 and its observations are retained with the release evidence.
21. A maker can create and submit a mixed-scope role and request a scoped user or group assignment; a different checker can approve it; the application immediately enforces the resolved capability and exact scope; Keycloak projection status is visible and retryable; revocation removes application access and advances the permission epoch.

22. With a read-only audit assignment, an auditor can inspect a permitted case and its history but cannot correct it, decide it or export without a separate grant. A confirmation clerk can verify without admitting. An academic reviewer can recommend only for the assigned highest unit. Billing can prepare a waiver while only the authorised Finance decision maker can clear it. Exercise the same boundaries in the portal and API.
23. One assisted postgraduate case demonstrates school attendance without an exam, staff-dependant evidence, employment documents and confidential references. An unanswered expired invitation, a replaced invitation or a rejected reference does not satisfy the threshold. The applicant sees status only, reviews assisted entries and submits personally.
24. Given only A Level Mathematics recorded first as B and then as A under the ZIMSEC scale, submission and evaluation both give five points. A later failing attempt gives zero for Mathematics. Both attempts remain visible. An O Level pass or an additional diploma may satisfy a separate entry requirement without increasing the A Level total.
25. In separate cases, exercise an in-window choice amendment, an out-of-window refusal, withdrawal, a move of an undecided applicant, a move of an accepted but unregistered applicant and a correction of an erroneous decision. Verify both versions, actor, reason, offer, place and fee outcome. Retry the action and check for a single effective change. A registered student follows Registry's lifecycle workflow.
26. Open a second intake using an existing route. A missing fee has an owner and a corrective action, required reference counts are visible, and a programme without general capacity is excluded from automatic reassignment. An existing application retains its original setup.
27. Check local, international, research and transfer letter terms against the approved template and Finance snapshot. Give two programmes the same intake dates, override orientation for one, and verify both letters. Change the default and confirm the published copies retain their dates. Record postal dispatch and confirm the response remains pending. Test an enabled mobile-money channel with pending, failed and confirmed outcomes, repeat the status check and reconcile one receipt. Finance records which channels are approved for launch.
28. Registry verifies a returning student's identity, reuses the permanent registration number and can retry conversion without a duplicate enrolment or account. An ambiguous match stays with Registry. Compare scoped registers, special-category totals and accepted-versus-registered reports with the underlying cases.
29. Assign the same published confirmation duty to a general clerk and a research-only clerk. The latter can find and verify a research case and is denied access to an undergraduate case by direct request and search. An aggregate reader can run their named summary and is denied its individual case files and exports. Test each later-module role listed in section 6.1 with its ordinary assignment and no admissions or highest-unit assignment. Its home duties give no access to applicant cases, decisions or confidential references. Record the allowed action, denied action, business scope and outcome for each role in FR-MIG-009.

### 33.1 Legacy admissions coverage

The first column identifies the requirement in the [original section 4.1](../FUNCTIONAL_REQUIREMENTS.md#41-admissions--applicant-management). Each row identifies who performs the work and which requirements govern it in this document. The two specifications use some of the same identifiers for different requirements.

| Original requirement | Responsible actors | Current requirements | Outcome to demonstrate |
| --- | --- | --- | --- |
| FR-ADM-001 | Applicant and assisted-entry or verification officer | FR-APP-010, FR-APP-011, FR-APP-014, FR-APP-016 | Applicant-owned profile, derived age, special needs, next of kin and attributed assisted entry. |
| FR-ADM-002 | Applicant and authorised Admissions choice reviewer | FR-ADM-006, FR-ADM-010, FR-CHOICE-002, FR-CHOICE-006, FR-CHOICE-012, FR-CHOICE-013 | Intake and application type determine the offer list. Applicants rank choices and see the owning unit. Amendments preserve earlier preferences. |
| FR-ADM-003 | Applicant and Admissions verifier | FR-APP-015, FR-ADM-014 | Employment, dated roles, achievements and supporting documents are available for verification. |
| FR-ADM-010 | Applicant and assisted-entry or qualification officer | FR-QUAL-001, FR-QUAL-004, FR-QUAL-005, FR-QUAL-010 | Record O Level board, subject, grade, year and multiple sittings. |
| FR-ADM-011 | Applicant and assisted-entry or qualification officer | FR-ADM-032, FR-QUAL-002, FR-QUAL-011, FR-QUAL-015, FR-QUAL-016 | Record A Level subject code, grade and principal or subsidiary status. Count a repeated subject once. |
| FR-ADM-012 | Applicant and assisted-entry or qualification officer | FR-QUAL-003, FR-QUAL-008 | Record the award, issuing institution, year and evidence for additional qualifications. |
| FR-ADM-013 | Admissions service and eligibility officer | FR-QUAL-020, FR-SEL-010, FR-SEL-011, FR-SEL-014 | Verify evidence, evaluate each programme and route unresolved cases to an authorised reviewer. |
| FR-ADM-020 | Admissions service calculates. Admissions officer reviews. | FR-QUAL-016, FR-SEL-003, FR-SEL-007, FR-SEL-009, FR-SEL-016 | Compare A Level totals, O Level pass requirements, additional qualifications and any weighted reporting score separately. |
| FR-ADM-021 | Authorised criteria administrator, highest-unit reviewer and Admissions decision maker | FR-ADM-017, FR-ADM-021, FR-SEL-022, FR-SEL-023, FR-SEL-031 | Unit criteria and special-entry routes remain. ADR-0014 replaces comparative ranking, quota-based selection and committee approval with individual academic recommendations and Admissions decisions. ADR-0020 uses capacity when routing a rejection. |
| FR-ADM-022 | Admissions officer records decisions. Applicant responds or requests withdrawal. | FR-APP-004, FR-SEL-034, FR-SEL-039, FR-SEL-040, FR-OFFER-030 | Show the current stage, acceptance, decline and withdrawal. Preserve historical shortlist and selection outcomes under ADR-0014. |
| FR-ADM-030 | Applicant nominates, referee responds, Admissions verifies and follows up. | FR-ADM-014, FR-REF-001, FR-REF-002 | Nominate distinct referees, collect confidential responses and letters, verify and follow up. |
| FR-ADM-040 | Highest-unit reviewer proposes terms, Admissions decides and publishes, Documents generates. | FR-OFFER-001, FR-OFFER-002, FR-OFFER-006, FR-OFFER-007, FR-OFFER-020 | Generate the approved programme and intake letter with registration instructions, conditions, fee summary and deadline. |
| FR-ADM-041 | Admissions dispatch staff, Notifications service and applicant | FR-OFFER-022, FR-OFFER-023, FR-OFFER-031, FR-RPT-005, FR-NOTIF-005 | Trace generation, electronic or postal dispatch and the applicant's dated response. |
| FR-ADM-042 | Highest-unit reviewer proposes conditions. Admissions decides and verifies fulfilment. | FR-SEL-023, FR-SEL-030, FR-OFFER-003, FR-OFFER-006 | Academic staff can recommend conditions. Admissions owns the decision and records how conditions were met. |
| FR-ADM-043 | Authorised export operator. Unit reviewers make individual recommendations. | FR-OFFER-001, FR-OFFER-040, FR-OFFER-044, FR-OFFER-045 | ADR-0014 retires faculty and round batch approval. Staff can print published letters together by programme and intake without issuing new offers. |
| FR-ADM-050 | Applicant pays, Billing processes evidence, Accounts reconciles, Finance issues the receipt. | FR-ADM-020, FR-APP-023, FR-PAY-001, FR-PAY-008, FR-PAY-011, FR-PAY-012 | Price, reference, reconcile and receipt the application fee once. Admissions uses Finance clearance. |

Additional behaviour found in the legacy source includes the recorded order of repeated subjects, programme-change periods, intake moves, corrections to previous decisions and mobile-money status enquiries. [Applicant capture and scoring](../sparse-emhare/app/Controller/ApplicationsController.php) · [Choice changes](../sparse-emhare/app/Controller/ProgrammeChoicesController.php) · [Intake moves and returning students](../sparse-emhare/app/Controller/ApplicantsDetailsController.php) · [Reversals](../sparse-emhare/app/Controller/ReversedApplicantSelectionsController.php) · [Application payments](../sparse-emhare/app/Controller/ApplicationPaymentsController.php)

Group numbers below come from legacy revision `54644c6`. The evidence includes the group menus under `app/View/Elements/menus/system_groups` and the shared reports in `app/View/StudentRegisters/index_reports.ctp` and `app/View/ApplicantsDetails/indexreports.ctp`. The shared screens exposed duties that did not appear on the top-level menus. FR-MIG-009 requires the owner to reconcile actual assignments before cutover.

| Legacy group | Action or report found in source | Successor responsibility |
| --- | --- | --- |
| 1 | Confirm general and research cases, reverse confirmation, search by surname and view accepted-student lists. | Case lookup and verification. A reasoned reversal and named registers have separate grants. |
| 4 | Confirm applicants, manage programme subjects, use first- and second-choice eligibility actions, and inspect choice and status registers. | Academic Setup manages subjects. Admissions verifies and resolves eligibility exceptions. Automatic evaluation replaces setting eligibility from a register. |
| 75 | Confirm an applicant. | A confirmation clerk can find and verify a case with no right to admit or publish. |
| 5 | Capture applicant details and maintain subjects, programmes and entry requirements. | Assisted entry on an applicant-owned draft. Assign catalogue and criteria maintenance separately. |
| 3, 40 | Search, correct confirmation or acceptance, change intakes, use old registration numbers and set general and programme letter dates. Group 3 also exposed the change window and rejection reversal. | Admissions owns case changes and publication, calendar staff maintain letter dates, and Registry verifies identity and handles programme changes on existing student enrolments. |
| 18, 21 | Programme selection, academic input, outcome registers and Education applicant lists. | Assigned highest-unit staff recommend. Admissions decides. Readers see authorised unit reports. ADR-0014 governs the former faculty offer and selection actions. |
| 7 | Application fee ordinance and accepted-student register by programme. | Finance configures application fees. Reading an admissions register requires its own grant. |
| 15 | Admissions trends and choice registers, including eligibility, selection and approval actions reachable from the reports screen. | Read and export are separate duties. Eligibility and selection actions follow the individual workflow in ADR-0014. |
| 22, 23, 39, 45, 73 | Group 22 saw trends and accepted students. Group 23 saw gender totals and choice summaries. Group 39 saw applicant statistics. Group 45 saw choice totals, accepted students, trends and school analysis. Group 73 saw accepted versus registered. | Assign the relevant summary or named register. A statistics assignment alone gives no right to open an individual case, export contact details or make a decision. |
| 43 | The group menu opens Reports Home. The shared page exposes registration summaries and contains commented-out admissions links. | Preserve authorised executive registration summaries. Confirm any separate admissions reporting duty with the owner. |
| 79 | MPhil/DPhil confirmation, reversal, offers, search and individual conversion. | Limit the research clerk to research cases. Assign correction, decision, publication and Registry conversion individually. The applicant supplies the offer response. |

### 33.2 Implementation evidence and outstanding acceptance work

Use this alongside the requirement mapping when deciding whether to open an intake or migrate a legacy group. The automated checks exercise local software. The Admissions owner records institutional acceptance against the cases in section 33.

| Area | Available in the new application | Outstanding work or institutional evidence |
| --- | --- | --- |
| Capture and choice changes | Applicants maintain their profile, schools, employment, achievements, qualifications and ranked choices. Applicants can attach a case-specific document to each saved employment record. Staff can enter profiles, qualifications and ranked choices on an applicant-owned draft. Each assisted save records its operator and the stated source. Applicants can request revised preferences in an intake’s configured change period. The reviewer sees the original and requested ranks and entry options. Approval closes the earlier review and reruns eligibility. The case shows age at application, disability support and separate staff membership and dependency declarations. | Demonstrate assisted entry against institutional source documents, verify an employer’s document and sign off an amended application from each affected route. |
| Configuration and evaluation | Intake setup reuses published routes. The opening check resolves Finance pricing and preserves other quotas. Repeated A Level subjects count once using the latest recorded result. A programme can copy an approved version from the same route and owning unit. The draft retains its source and its own approval. Selection schedules show the configured subject weights and score separately from ordinary points. | Confirm migrated attempt order and reporting weights against institutional examples. Check the source and the changed rules before approving a copied version. |
| Casework and roles | Search, case inspection, qualification verification, research verification, report reading, export and recorded postal dispatch have distinct permissions. Research access follows the classification at draft creation. An applicant can request withdrawal. An authorised caseworker records the authority, closes reviews and offers, releases capacity and queues applicant notification. A scoped officer can request a correction. Independent approval reopens a pre-handoff decision, retains its audit history, withdraws affected letters and requests a fresh declaration. A converted case remains pending while Registry verifies the original enrolment and Finance verifies the student account. Each service confirms its own linked record or an authorised decision that no change is required. The applicant is notified after both outcomes are recorded. Individual and list-based moves on governed fee-free routes keep the original application and record origin, destination, reason and actor. Registry holds declared or recognised returning students for verification against their historical number and platform identity before enrolling them. | The legacy menus are the working source for this mapping. Actual user and group assignments await institutional sign-off. Reconcile historic research cases and effective grants for actual named users and groups, including staff with more than one assignment. Reconcile cases already handed to Registry when withdrawal is requested. Run the Registry identity queue against migrated student numbers. Demonstrate accepted and undecided moves, confirm Finance treatment of existing fees and reconcile a post-conversion correction with the original Registry and Finance records. |
| Confidential references | Applicants can record separate mobile and work numbers and a postal address. A number used by another current nominee on the same application is refused in either telephone field. Applicants see the invitation and qualifying-response counts and can withdraw a nomination on a draft. Re-nominating a withdrawn contact sends a fresh invitation. Each invitation belongs to one application. Routes can require a scanned letter alongside the written response. Authorised reviewers can verify, reject or follow up. Withdrawing a nomination or rejecting its response removes it from the count. Local PostgreSQL tests cover re-nomination and replacement. Desktop and mobile Chromium tests save contact details, resend an invitation and submit a required PDF from a separate referee session through the local scanner and object store. They check the applicant’s count before and after withdrawal. | Exercise invitation mail, malware scanning, object storage and restricted download together in the institution's environment. Reconcile historical letters against their original case before making them available. |
| Offers and Finance | The individual rolling workflow generates and publishes versioned letters using the programme’s calendar exceptions and inherited intake dates. Each conditional term can have its own due date. Admissions records the evidence checked or the waiver authority before conversion. Postal dispatch identifies the original publication, operator, time, address and tracking reference. Finance owns pricing and clearance. Billing can look up an application fee and Accounts can reconcile a bank entry or query an unresolved EcoCash attempt from the staff portal. Direct EcoCash charging uses one saved attempt and status enquiry per payment request. A confirmed payment queues an official receipt PDF. The applicant can download the stored copy against the original Finance receipt number. | Validate published letters against the institution’s calendar and demonstrate the migration of outstanding conditional offers and the applicant's official receipt. Finance confirms each enabled channel, including sandbox and live acceptance of the direct EcoCash contract. |

[Admissions operator instructions](../docs/admissions/ADMISSIONS-USER-MANUAL.md) · [Role and workflow acceptance script](../docs/testing/ADMISSIONS-TEST-SCRIPT.md)

## 34. Open Questions

- What official institution name, branding, and document header data should the first eMhare profile use?
- How many programme choices should be the default per intake?
- Which of the bank-evidence, hosted-card and EcoCash channels will Finance enable for the first intake, in which currencies, and with what provider acceptance evidence? Finance will use the direct EcoCash contract for mobile money.
- *(Resolved by ADR-0014: offer batches are retired; there is no batch approval step.)*
- Should offer acceptance require payment, document verification, or both?
- Which reports in FR-RPT-007 must be signed off before the first intake opens, and by whom?
- What criteria determine whether an applicant is classified as local for admissions purposes? National ID alone may not be sufficient (raised by Admissions & Registration, still to be confirmed).
- Which additional registration reports does Registry require for go-live beyond the defined Admissions and registration registers?
- What contact-detail capture is specifically required for Masters/postgraduate applicants that differs from the standard applicant profile in FR-APP-010?
- ZIMSEC is confirmed as the baseline grading scale (FR-SEL-015). What is the mechanism for mapping non-ZIMSEC exam body results (e.g. Cambridge, FR-ADM-030) onto or against that baseline: a separate `grading_scales` row per exam body, an explicit grade-conversion table, or something else?

## 35. Portal access and further studies

**FR-CORE-PORTAL:** Apply ADR-0036. An applicant can respond to an offer and fulfil conditions until successful conversion. Only the resulting Student Portal can serve their subsequent admissions and student workflows. Staff use the Admin Portal exclusively.

**FR-STU-READMISSION:** Enforce one running programme per learner across provisioning, active, suspended and deferred enrolments. Reuse the permanent number for further studies. Preserve application history, required payments, offer responses and Registry verification.
