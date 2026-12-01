# ADR-0022: Complete student records and registration governance

Author: Tinashe K

## Status

Accepted

## Context

The fresh design implemented applicant conversion, a permanent student number, programme enrolment, and automatic Module-registration completion. The preserved legacy baseline in Functional Requirements 4.2 also requires a usable student record lifecycle, student types, identity cards, registration windows and overrides, repeat/carry/amendment handling, programme transfers, and operational registers. ADR-0005 makes those requirements additive unless a later decision explicitly replaces them.

The legacy `StudentDetailsController` combined the profile, programme changes, registration history, repeat/carry decisions, Module confirmation, and reports around one student record. The fresh service split must preserve those operator outcomes without restoring a controller-owned monolith or cross-service database access.

## Decision

### Student Records owns the durable student lifecycle

Student Records owns the student profile, student type, status history, programme-enrolment history, change requests, identity-card lifecycle, registration sessions, registration windows, overrides, amendments, and Module-attempt classifications. Every governed change records its requester, reason, decision evidence, effective dates, version, and audit history.

Students may update permitted contact and emergency-contact fields. Changes to identity, status, student type, programme, specialisation, or academic standing are commands with explicit semantic capabilities. High-risk status and programme changes use maker-checker approval. A request cannot be decided by its requester.

### Registration completion stays automatic, but validation becomes explicit

ADR-0019 remains authoritative: there is no routine department, faculty, chairperson, or Registry approval queue after a valid student declaration. The legacy approval stages are superseded by one atomic validation-and-confirmation command.

Automatic completion must nevertheless prove:

- an active student and active programme enrolment;
- an applicable open normal or late registration window for the programme and study stage;
- financial clearance, progression, and previous-stage completion projections where configured;
- approved curriculum membership, prerequisites, corequisites, timetable compatibility, Module capacity, and minimum/maximum Module and credit limits;
- automatic inclusion of compulsory, carry, and required repeat Modules;
- an authorised, reasoned, time-bound override for every bypassed rule.

Late registration and repeat Modules publish billing facts; Finance remains the source of truth for penalties, repeat charges, invoices, payments, and USD conversion. A missing Finance or academic projection fails closed when the relevant rule is required.

### Registration changes are amendments, not destructive edits

Confirmed registrations are immutable snapshots. Add/drop, carry/repeat corrections, and late changes create versioned amendment requests. Approval is required only when the configured add/drop window has closed or a rule is overridden. Applying an amendment writes before/after Module evidence and an outbox event for Finance, Assessment, and Exams.

### Programme transfers preserve both sides

A transfer request resolves and snapshots the approved target programme version plus source/target academic-unit and faculty hierarchy from Academic Setup. It then follows an ordered route: current department review, target department review, current faculty approval, target faculty approval, Registry credit evaluation, and Registry final approval. The target department stage is skipped when both programmes have the same owning unit; the target faculty stage is skipped when both programmes are in the same faculty. Rejection at any active stage terminates the request without changing the source enrolment. Only Registry final approval closes the source as `TRANSFERRED`, creates a separate active successor enrolment, links it to the request and immediate predecessor, retains the originating offer facts, and publishes the applied fact in one transaction.

Every stage stores its required capability, order, outcome, actor, timestamp, reason, and JSON evidence. The requester cannot decide any stage. A caller cannot jump ahead, replay a completed stage, or execute the transfer while the source is no longer active.

### Financial clearance remains Finance-owned

When the resolved registration window requires financial clearance, Student Records creates a deterministic clearance-request event and leaves the draft pending. Finance resolves the active institution or academic-period policy, reads the student's USD base balance, stores an immutable evaluation, and publishes a versioned clearance result. Student Records projects that fact through an idempotent inbox and revalidates it during completion. ZWG balances are not invented or rated at `1`; Finance supplies only governed USD base evidence. A missing policy, missing account, stale projection, non-USD evidence, or Finance outage fails closed. The student or authorised staff may explicitly request a fresh evaluation without creating duplicate evidence for the same request sequence.

### Identity cards are official documents

Student ID cards are versioned records linked to generated documents in Documents and Reporting. A card carries the student number, name, programme and academic-unit snapshots, photo document reference, barcode payload, issue/expiry dates, and lifecycle status. Lost/stolen reports, replacement requests, issue, reprint, expiry, and cancellation are append-only events. Browser printing is not an official-card mechanism.

An identity card may be requested only for an active student with an active programme enrolment, a completed registration for that enrolment, and a verified JPG or PNG `STUDENT_PHOTO` owned and uploaded by that student. The completed registration supplies the immutable academic-unit snapshot. Student Records writes request and generation evidence atomically with its durable outbox; Documents and Reporting materialises the duplex PDF exactly once and returns the stored-document identity through an inbox-protected event. A previous lost, stolen, or expired card is marked `REPLACED` before the next version is created. Daily expiry, staff cancellation, and reprint authorisation retain semantic event types independently of status transitions.

### Reports use owned records and explicit projections

Student Records exposes paginated operational queries and export requests for class lists, enrolment registers, lifecycle history, registration progress, late registrations, amendments, capacity exceptions, and override usage. Filters include academic period, programme, academic unit, and Module where applicable. An export snapshots at most 10,000 matching rows, columns, scope, requester, report type, and format before it leaves the service boundary. Documents and Reporting materialises that immutable snapshot as a stored landscape PDF, UTF-8 CSV, or valid XLSX workbook and returns the generated-document identity through an idempotent completion event. A requester-owned download endpoint prevents another signed-in user from opening the stored export merely by knowing its identifier. Generation retries persist failure evidence and publish terminal failure only after bounded retries.

## Authorization

Student Records publishes capabilities for student-profile contact update, lifecycle view/change/approve, identity-card request/issue, registration self-service, Registry-assisted registration, window administration, override request/approve, amendment request/approve, programme-transfer request/approve, and scoped reporting. Core Identity remains the policy authority under ADR-0021; Keycloak is only a downstream projection.

## Data and migration consequences

- Forward-only Student Records migrations add missing profile fields and the governed lifecycle, identity-card, registration-window, override, amendment, transfer, Module-attempt, and reporting records.
- Existing students, enrolments, and registrations remain valid. Backfills use explicit defaults such as `REGULAR` student type and do not invent approvals, medical facts, photographs, or identity cards.
- All new business tables use the audit columns, optimistic locking, soft deletion where applicable, and matching Envers tables required by ADR-0004.
- Existing `SUBMITTED` and `ACADEMIC_APPROVED` registration history remains readable under ADR-0019.

The first delivery slice uses Student Records migration V3 to add governed profile, student-type, status-effectivity, lifecycle-request, and status-event evidence. Student Records V4 and Documents and Reporting V4 add versioned card and official-document records. Their V5 migrations require academic-unit snapshots and semantic lifecycle event types without changing an applied migration. Student Records V6 adds scoped registration windows, independent overrides, and immutable completion-policy evidence. Student Records V7 adds registration amendments, programme-transfer requests, carry/repeat requirements, capacity projections and allocations, eligibility evidence, and report requests. Student Records V8 adds predecessor lineage and origin-only offer uniqueness for transfer successors. Applied migrations are never edited.

## Delivered operator and student guide

For a first card, the student opens **Student workspace → My ID card**, uploads a current JPG or PNG portrait, and waits for Documents staff to verify it. The student then links the verified portrait and requests the card. A request is intentionally blocked until the student is active, has an active programme enrolment, and has completed registration. Documents and Reporting generates the duplex official PDF; after the status becomes `ISSUED`, the student can open it from the same screen.

If the physical card is lost or stolen, the student uses **Report lost or stolen**, selects the event type, and records what happened. That immediately invalidates the current card and enables **Request replacement**. The replacement receives a new card number/version; history is not overwritten.

An administrator assigns `STUDENT_RECORDS_ID_CARD_MANAGE` through the dynamic-role workspace. An authorised staff member then opens **Operations → Student register → Open** to inspect card status, request a first or replacement card for a student, authorise and record a reprint, or cancel a current card with evidence. A reprint opens the already stored immutable official PDF after the audit event is accepted. `DOCUMENTS_OFFICIAL_READ` should be included in the same mixed role when the officer must open staff-side PDFs; the student-owned download remains separately ownership checked.

For registration timing, a preparer opens **Operations → Registration policy**, creates a normal, late, add/drop, or amendment window, and narrows it by level, academic unit, programme, student type, or study stage only where necessary. A different user with `STUDENT_RECORDS_REGISTRATION_WINDOW_APPROVE` activates it. If two equally specific active windows overlap, registration fails closed until one is retired or narrowed. The student workspace shows the resolved normal, late, override, or blocked result before a draft can be created.

An exceptional deadline or rule bypass starts as a scoped override request in the same workspace. The requester records the student, programme enrolment, academic period, rule, validity period, maximum uses, and evidence. A different user with `STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE` approves or rejects it. Expired, wrong-scope, exhausted, or unapproved overrides never unlock registration, and a usable override is consumed only by successful completion.

A confirmed registration is never edited. Staff request an amendment with the complete proposed curriculum-Module set and a reason. Inside the applicable add/drop window, a rule-compliant amendment applies automatically without inventing a second approval. Outside the window, it remains in the paginated amendment queue until a different authorised staff member approves or rejects it. The applied record retains both Module snapshots and publishes one idempotent downstream fact.

For a programme change, staff select the active source enrolment, approved target programme/version, transfer kind, effective date, specialisation where relevant, and credit/equivalence evidence. The queue then displays the six ordered decisions and the current stage. Department and faculty officers act only at their stage; redundant target stages are visibly skipped; Registry records the credit evaluation and then makes the final decision. The requester cannot act at any stage. Final approval closes the source as `TRANSFERRED`, creates the target enrolment as a separate historical successor, records the complete route, and publishes one idempotent transfer fact. Rejection at any stage leaves the source enrolment untouched.

For financial clearance, Finance policy preparers open **Operations → Registration clearance**, create an institution or academic-period threshold in USD, and submit it for independent activation. Student and staff registration workspaces show pending clearance and provide **Refresh Finance clearance**. They must wait for Finance's projected result; staff do not type a clearance flag into Student Records.

For operational reports, authorised staff open **Operations → Registration reports**, select a register and scope, and page through live service-owned rows. PDF, CSV, and Excel actions create an immutable export request. **Generated exports** shows requested, completed, or failed status; only the requesting user can download the stored output.

Capacity is configured by an Academic Setup projection for an academic period and curriculum Module. Completion locks that capacity row, counts active reservations and confirmations, and fails before confirmation when full; simultaneous completions therefore cannot oversubscribe the limit. Published Assessment carry/repeat requirements are mandatory selections and become `CARRY` or `REPEAT` rather than electives. Late, carry, and repeat facts are published to Finance without calculating a charge in Student Records.

## Verification

Verification must include domain and PostgreSQL tests for maker-checker separation, lifecycle transitions, transfer atomicity, unique active cards, period/rule selection, override expiry and scope, repeat/carry inclusion, amendment snapshots, capacity races, and report scoping. Contract tests must cover Finance, Academic Setup, Core Identity, Documents and Reporting, Assessment, and Exams facts. Playwright must prove the student and staff journeys at desktop and 390-pixel mobile widths without horizontal overflow.

For the first slice, verification additionally proves the V3 migration on PostgreSQL 18, student-owned contact and wellbeing updates, paginated staff register responses, independent status/type decisions, dynamic capability enforcement, service-manifest synchronization, and both browser roles through the public gateway.

For the identity-card slice, PostgreSQL 18 migration tests prove V1 through V5 from an empty schema for both owning services. Domain and method-security tests prove portrait, registration, academic-unit, version, replacement, expiry, cancellation, reprint, ownership, and dynamic-capability rules. Live Playwright proves upload, independent verification, linking, two generated versions, actual `%PDF` bytes from object storage, loss/replacement, staff reprint/cancellation, append-only semantic events, and no horizontal overflow on desktop and 390-pixel mobile viewports.

For registration governance, PostgreSQL 18 migration tests prove V1 through V8 from an empty schema, Finance V1 through V2, Academic Setup V1 through V3, and Documents and Reporting V1 through V6. Domain and contract tests prove window specificity, overlap failure, maker-checker separation, override scope/expiry/use, amendment Module mutation with preserved soft-deleted history, ordered transfer stages and skips, successor lineage, capacity-limit failure, Assessment supersession, Finance request/result idempotency, bounded report snapshots, format-safe rendering, and requester-owned download. The disposable live workflow proves window resolution, independently activated Finance clearance, automatic compulsory-Module inclusion, automatic confirmation, independent amendment approval, requester-owned CSV materialisation, out-of-order transfer rejection, sequential transfer application, idempotent status evidence, published outbox delivery, and the Assessment roster projection. Browser acceptance additionally covers window/override administration, Finance policy administration, amendment/transfer queues, and registration reports at desktop and 390-pixel widths.

## Supersedes and clarifies

This ADR preserves Functional Requirements 4.2 and clarifies their implementation in the service architecture. It supersedes only the manual approval-chain portions of legacy FR-REG-001 and FR-REG-004, as already decided by ADR-0019. It does not remove eligibility checks, controlled overrides, late registration, amendments, programme-transfer approvals, audit history, or reporting outcomes.
