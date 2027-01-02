# eMhare Core and Admissions Data Model

Author: Tinashe K

## Purpose

This is a fresh data model for eMhare using the legacy `emhare_2_9` repository as a baseline for business concepts, not as a schema to copy directly. The legacy application is a CakePHP student administration system with admissions, academic structure, registration, finance, accommodation, exams, dining, awards, staff, ACL, and audit concepts. This first pass covers the new foundation in two layers:

1. Core platform and academic setup.
2. Admissions and applicant-to-student conversion.

The fresh model should be UUID-first, single-institution, migration-driven, auditable, and explicit about workflow state. Legacy `Course` concepts are modelled as `Module` in the new system.

## Legacy Baseline Used

- `ApplicantsDetail` captures applicant type, application type, intake, names, date of birth, title, gender, disability, sponsor, marital status, place of birth, and status.
- `ProgrammeChoice` links applicants to ordered programme choices and the legacy repo already has an integrity patch for duplicate applicant choices.
- `ApplicantOlevelQualification` and `ApplicantAlevelQualification` store centre number, candidate number, exam body, subject, grade, year, and A Level marks/points.
- `ProgrammeRequirement` and `ProgrammeRequirementsSubject` store programme cutoffs, subject requirements, level, and compulsory flags.
- `OfferLetter`, `ApplicantPayment`, `ApplicantsPoint`, `ApplicationType`, `Intake`, `Subject`, `OlevelSubject`, `Point`, `Faculty`, `Department`, and `Programme` provide the main admissions support concepts.
- `FUNCTIONAL_REQUIREMENTS.md` defines the applicant pipeline: applicant account, personal data, qualifications, programme choices, documents, payment, verification, points calculation, selection, offer, offer response, student creation, first registration, invoice, and activation.

## Design Rules

- Every business table has `id uuid primary key`, `created_at`, `updated_at`, `created_by_user_id`, `modified_by_user_id`, `version`, `deleted_at`, and `deleted_by_user_id`.
- Every business table has a Hibernate Envers audit table.
- eMhare is single-institution. Records do not need `institution_id`; academic ownership is handled through `academic_unit_id` where needed.
- Use status history tables for state changes that need audit, not only a mutable status column.
- Store applicant-entered academic evidence as a snapshot. Catalogues validate new capture, but historical evidence must remain readable even if a subject name, exam body, or grading rule later changes.
- Do not hardcode legacy integer codes as primary keys. Keep legacy codes as `legacy_code` or `external_code` during migration.
- Financial transactions must use USD as base currency. ZWG payments must use an effective exchange rate when available and remain unrated if no rate exists.
- eMhare will be split into services. Each table should have a clear owning service and migrations should live with that service.
- Applicants must sign up or log in before applying. Applications are never anonymous.
- Admission requirements use relational rules for normal cases and a small `advanced_rules_json` field for advanced local rules.
- Applicants must pay application fees before fee-required applications enter review, evaluation, or selection.
- Enhancements must preserve the original legacy-baseline requirements unless a requirement is explicitly superseded in this document with a replacement requirement and rationale.

## Persistence And Audit Standard

Every business table shall include:

- `id uuid primary key`
- `created_at`
- `updated_at`
- `created_by_user_id`
- `modified_by_user_id`
- `version`
- `deleted_at` nullable
- `deleted_by_user_id` nullable

Implementation rules:

- These standard fields are mandatory even when an individual table definition below does not repeat them.
- `created_by_user_id` references the user that created the row.
- `modified_by_user_id` references the last user that changed the row.
- `deleted_by_user_id` references the user that soft-deleted the row.
- `deleted_at` and `deleted_by_user_id` are both null for active rows and both populated for soft-deleted rows.
- `version` is the optimistic-lock column used by Hibernate `@Version`.
- Immutable records still carry `created_by_user_id`, `modified_by_user_id`, `deleted_by_user_id`, `deleted_at`, and `version`; after creation, changes require a reversal, amendment, superseding record, or workflow event rather than in-place edits.
- Each service shall configure Hibernate Envers for every business entity.
- Each business table shall have a matching Envers audit table named `<table_name>_aud`.
- Each audit table shall include the audited entity columns plus Envers revision metadata, including `rev` and `revtype`.
- The Envers revision table shall capture revision ID, timestamp, actor user ID, service name, request/correlation ID, and optional reason/comment where available.
- Technical lookup tables may be excluded from Envers only by explicit architecture approval; operational, academic, admissions, finance, accommodation, exam, result, document, and workflow tables are not excluded.

## Service Split

Initial service ownership:

- Core/Identity: institution profile, users, roles, lookup sets, workflow base, audit base.
- Academic Setup: academic unit tree, academic years, periods, intakes, programmes, programme versions, modules, curriculum modules.
- Admissions: intake-scoped application types, applicants, applications, choices, qualifications, requirement sets, evaluations, selection, and offers.
- Finance: fee rules, application payment references, payment confirmations, receipts, exchange rates, finance-account provisioning.
- Student Records/Registration: students, programme enrolments, registration sessions, registration modules, transfer/deferment/amendment workflows.
- Assessment/Results: assessment schemes, mark capture, calculation runs, module results, progression decisions, published results.
- Exams/Timetabling: exam sessions, venues, durations, module exam requirements, master timetables, student timetables, timetable generation runs.
- Accommodation: premises, halls, rooms, facilities, rates, applications, waiting lists, allocation rules, room allocations, room events, damages, blacklists.
- Dining: dining halls, meal options, student dining assignments, dietary requirements, meal attendance.
- Documents/Reporting: uploaded documents, generated documents, document verification, official offer letters.
- Notifications: email/SMS/message dispatch events and provider state.

## Core Schema

### Identity and Institution Profile

`institution_profile`

- `id`
- `code`
- `name`
- `legal_name`
- `default_currency_code` default `USD`
- `country_code`
- `timezone`
- `contact_details_json`
- `branding_json`
- `legacy_code`

`users`

- `id`
- `keycloak_user_id` unique nullable
- `username`
- `email`
- `phone_number`
- `display_name`
- `first_name`
- `middle_names`
- `last_name`
- `status` enum: `INVITED`, `ACTIVE`, `LOCKED`, `DISABLED`
- `last_login_at`

`official_name_synchronizations`

- `source_request_id` unique; Admissions identity-name correction ID
- `source_application_id`
- `source_document_id`
- `user_id`
- previous and approved first, middle, and last-name values
- approval reason
- synchronization timestamp and actor

Core applies each source request idempotently, records its evidence context, updates the local user, and synchronizes the linked Keycloak account. The Core audit row and Envers history remain authoritative for account-profile changes.

### Governed Authorization

Per ADR-0021, Core Identity owns the runtime authorization policy. The original `roles`, `permissions`, `role_permissions`, and `user_role_assignments` tables remain a Release 1 compatibility source and are backfilled into system-managed role bundles. New governed changes use the following model.

`authorization_capabilities`

- `code` unique semantic business action
- `service_code` owning service
- `name`, `description`
- `risk_level`: `STANDARD`, `ELEVATED`, `CRITICAL`
- `allowed_scope_types` JSON array containing `INSTITUTION`, `ACADEMIC_UNIT`, or `SELF`
- `manifest_version`
- `is_assignable`
- `registered_at`

`authorization_role_bundles`

- stable unique `code`, `name`, and `description`
- `status`: `DRAFT`, `PUBLISHED`, `RETIRED`
- `is_system_managed`
- `current_published_version_id`

`authorization_role_versions`

- `role_bundle_id`, `version_number` unique together
- `status`: `DRAFT`, `PENDING_APPROVAL`, `APPROVED`, `PUBLISHED`, `SUPERSEDED`, `REJECTED`
- `change_summary`
- submission, approval, and publication actor/time evidence
- `definition_checksum`

`authorization_role_scope_slots`

- `role_version_id`, `slot_key` unique together
- `scope_type`: `INSTITUTION`, `ACADEMIC_UNIT`, `SELF`
- `is_required`, `description`

`authorization_role_version_grants`

- `role_version_id`
- `capability_id`
- `scope_slot_id`
- unique role-version/capability/scope-slot grant

`authorization_assignments`

- `principal_type`: `USER`, `GROUP`
- `principal_reference`: Core user UUID or full Keycloak group path
- `role_bundle_id`
- nullable `role_version_id` for pinned assignments
- `version_policy`: `FLOATING`, `PINNED`
- `scope_bindings` JSON object from named slot to `INSTITUTION`, academic-unit UUID, or `SELF`
- `starts_at`, `ends_at`
- `status`: `PENDING_APPROVAL`, `ACTIVE`, `REJECTED`, `REVOKED`
- request, approval, and revocation actor/time evidence
- unique pending/active principal, bundle, and scope binding

`authorization_approval_requests`

- target type/id and action code
- `status`: `PENDING`, `APPROVED`, `REJECTED`
- requester and checker evidence
- `decision_comment`
- immutable `request_snapshot` JSON object

`authorization_conflict_rules`

- ordered capability pair unique together
- severity and explanation
- blocking indicator for conflicts that policy explicitly prohibits

`authorization_permission_epochs`

- principal type/reference unique together
- monotonically increasing `permission_epoch`

`authorization_keycloak_sync_outbox`

- aggregate type/id, action code, payload, and expected checksum
- idempotency uniqueness across aggregate/action/checksum
- `status`: `PENDING`, `PROCESSING`, `SYNCED`, `FAILED`, `DRIFTED`
- attempt, retry, completion, and error evidence

Effective access is a read-side result, not a mutable table. It joins the current active user assignment and Keycloak-group assignments to a pinned version or the bundle's current published version, then resolves each capability through its named scope binding. Keycloak client roles are a downstream projection and never replace this query.

### Reference Data

`countries`

- `id`
- `iso2_code` unique
- `iso3_code` unique
- `name`
- `nationality_name`

`lookup_sets`

- `id`
- `code`
- `name`
- unique `code`

`lookup_values`

- `id`
- `lookup_set_id`
- `code`
- `name`
- `sort_order`
- `is_active`
- unique `lookup_set_id`, `code`

Use lookup sets for titles, genders, marital statuses, applicant types, sponsor types, disability categories, application routes, delivery methods, and document types. Promote a lookup to a dedicated table only when it needs business rules or relationships.

### Academic Structure

`academic_unit_types`

- `id`
- `code`
- `name`
- `level_order`
- `is_leaf_allowed`
- unique `code`

`academic_units`

- `id`
- `academic_unit_type_id`
- `parent_id` nullable
- `code`
- `name`
- `status`
- `legacy_faculty_code`
- `legacy_department_code`
- unique `code`

This replaces hardcoded `Faculty` and `Department` assumptions. Modern workflows use configurable academic-unit names and types; those legacy terms remain only in migration mappings.

`academic_years`

- `id`
- `name`
- `start_date`
- `end_date`
- `status`
- unique `name`

`academic_period_types`

- `id`
- `code`
- `name`
- `sort_order`

`academic_periods`

- `id`
- `academic_year_id`
- `academic_period_type_id`
- `code`
- `name`
- `start_date`
- `end_date`
- `status`
- unique `code`

`intakes`

- `id`
- `academic_year_id`
- `code`
- `name`
- `starts_on`
- `ends_on`
- `status` enum: `DRAFT`, `OPEN`, `CLOSED`, `ARCHIVED`
- `maximum_programme_choices` default `3`
- unique `code`

`intake_programme_level_targets`

- `id`
- `intake_id`
- `programme_level_id`
- unique active pair: `intake_id`, `programme_level_id`

Every intake must have at least one active programme-level target before it can be opened. Programme levels represent the applicant route, such as undergraduate or postgraduate; programme types remain classifications of individual programmes.

`intake_programme_targets`

- `id`
- `intake_id`
- `programme_id`
- unique active pair: `intake_id`, `programme_id`

Specific programme targets form an optional whitelist. An empty whitelist means every active programme in the intake's selected programme levels is eligible. A targeted programme must be active and belong to one of those levels. Targets may be changed only while the intake is in `DRAFT` status.

### Programmes and Modules

`programme_levels`

- `id`
- `code`
- `name`
- `sort_order`

`programme_types`

- `id`
- `code`
- `name`

`programmes`

- `id`
- `owning_academic_unit_id`
- `programme_type_id`
- `programme_level_id`
- `code`
- `name`
- `award_name`
- `minimum_duration_periods`
- `maximum_duration_periods`
- `status`
- `legacy_programme_code`
- unique `code`

`programme_versions`

- `id`
- `programme_id`
- `version_code`
- `effective_from`
- `effective_to`
- `status` enum: `DRAFT`, `APPROVED`, `RETIRED`
- `approved_by_user_id`
- `approved_at`
- unique `programme_id`, `version_code`

`modules`

- `id`
- `owning_academic_unit_id`
- `code`
- `name`
- `description`
- `credit_value`
- `level`
- `status`
- `legacy_course_code`
- unique `code`

`curriculum_modules`

- `id`
- `programme_version_id`
- `module_id`
- `period_number`
- `module_type` enum: `COMPULSORY`, `ELECTIVE`, `OPTIONAL`
- `minimum_mark_required` nullable
- `sort_order`
- unique `programme_version_id`, `module_id`

### Documents, Workflow, Audit

`documents`

- `id`
- `owner_type`
- `owner_id`
- `document_type_code`
- `file_name`
- `storage_key`
- `mime_type`
- `file_size_bytes`
- `checksum`
- `uploaded_by_user_id`
- `verified_status` enum: `PENDING`, `VERIFIED`, `REJECTED`
- `verified_by_user_id`
- `verified_at`

`document_ocr_extractions`

- `id`
- `uploaded_document_id` unique
- `status` enum: `QUEUED`, `PROCESSING`, `COMPLETED`, `FAILED`, `UNSUPPORTED`
- `engine_name`
- `engine_version`
- `structured_extraction_json`
- `proposed_facts_json`
- `confidence_json`
- `warnings_json`
- `attempt_count`
- `next_attempt_at`
- `started_at`
- `completed_at`
- `last_failure_code`
- `last_failure_message`

Documents and Reporting owns this evidence. Admissions may read applicant-owned completed extraction records to build editable proposals, but it shall not persist those values until the applicant saves the corresponding form.

`workflow_instances`

- `id`
- `workflow_code`
- `subject_type`
- `subject_id`
- `status`
- `started_by_user_id`
- `started_at`
- `completed_at`

`workflow_tasks`

- `id`
- `workflow_instance_id`
- `step_code`
- `assigned_role_id`
- `assigned_user_id`
- `status`
- `decision`
- `comment`
- `completed_by_user_id`
- `completed_at`

`audit_events`

- `id`
- `actor_user_id`
- `event_type`
- `subject_type`
- `subject_id`
- `summary`
- `before_json`
- `after_json`
- `occurred_at`

## Admissions Schema

### Admissions Setup

There is no separately managed admission-cycle business entity. The Academic Setup intake owns the application window, status, maximum programme choices, and programme availability. Admissions may retain a one-to-one internal compatibility projection during migration, but public APIs and new relationships use `intake_id`.

`application_types`

- `id`
- `code`
- `name`
- `requires_employment_history`
- `requires_referees`
- `is_active`
- `fee_policy_status` enum: `UNCONFIGURED`, `FEE_STRUCTURE`, `FEE_FREE`
- `finance_fee_structure_id` nullable migration snapshot
- `finance_fee_structure_code` nullable migration snapshot
- `finance_fee_structure_name` nullable migration snapshot
- `fee_free_reason` nullable
- `fee_policy_decided_by_user_id` nullable
- `fee_policy_decided_at` nullable
- unique `code`

Examples: undergraduate, postgraduate, transfer, mature entry, RPL, HEXCO, foreign equivalence.

The governed route baseline is `UNDERGRAD`, `POSTGRAD`, `MBA`, and `EDUCATION`. Admissions keeps explicit inclusions in `application_type_programme_mappings` and stores level, type, unit and individual exclusion IDs in `application_type_programme_rules`. Academic Setup resolves the rules against active programmes, including descendants of selected units. Admissions intersects the returned IDs with intake offers without copying automatic matches into the inclusion table. Application-type activation is atomic and requires programme, section, document, fee, and reference readiness.

Route-aware governance adds:

- `application_type_programme_mappings`
- `application_type_programme_rules` with one current row per application type, rule kind and Academic Setup target ID
- `application_type_sections` as the authoritative section definition
- `application_programme_option_snapshots`
- `application_document_requirement_snapshots`
- `application_prior_uz_declarations`
- `application_professional_achievements`
- `application_referee_nominations`
- `application_programme_entry_option_selections`
- `admission_qualification_requirement_groups`
- `admission_qualification_requirement_items`

Academic Setup owns versioned `programme_entry_options` and each programme version's minimum and maximum entry-option selection counts. Admissions snapshots those values at draft creation. Student Records preserves accepted entry-option preferences without treating them as a curriculum or Module-registration decision.

`application_fees` (legacy compatibility only)

- `id`
- `application_type_id`
- `applicant_category_code`
- `currency_code`
- `amount`
- `effective_from`
- `effective_to`
- `is_active`

Finance-owned `finance_fee_structures` are the canonical source for new application pricing. Application-fee structures are scoped by programme level, may be specialised by applicant category, carry transaction currency and effective timestamps, and contain the governed fee lines used to calculate the total. Admissions shall resolve the applicable structure through Finance using programme level, applicant category, and effective instant, then snapshot the resolved structure and price on the application. The single `application_types.finance_fee_structure_id` and the Admissions-owned `application_fees` table are migration bridges; neither is sufficient by itself to resolve a category-aware, effective-dated fee and neither may bypass the Finance resolution contract.

`admission_quotas`

- `id`
- `intake_id`
- `programme_id`
- `quota_type_code`
- `capacity`
- `reserved_capacity`
- `notes`
- unique `intake_id`, `programme_id`, `quota_type_code`

Per ADR-0014 and ADR-0020, category quotas and reserved capacity remain planning and reporting data. The explicit `GENERAL` row is additionally the fail-closed capacity source for post-rejection routing. Admissions locks the intake's `GENERAL` rows while checking occupancy and opening a replacement academic review; the quota does not change an eligibility result or academic recommendation.

### Applicant Profile

`applicants`

- `id`
- `user_id`
- `applicant_number` is a unique internal identifier. Its configurable format defaults to `A` plus six digits. Only `application_number` may identify an application in user-facing output (FR-SEL-033).
- `applicant_category_code` enum-like: `LOCAL`, `SADC`, `INTERNATIONAL`, `CLE`
- `title_code`
- `first_name`
- `middle_names`
- `last_name`
- `date_of_birth`
- `gender_code`
- `marital_status_code`
- `national_id_number`
- `passport_number`
- `country_id`
- `nationality_country_id`
- `place_of_birth`
- `disability_status_code`
- `special_needs`
- `sponsor_type_code`
- `primary_email`
- `primary_phone`
- `postal_address`
- `residential_address`
- `legacy_applicants_detail_id`

Constraint: `user_id` is required because applicants must sign up or log in before applying. `first_name` and `last_name` are initially copied from the authenticated registration identity. Draft applicants may amend their application names under ADR-0018; saving updates the Admissions profile and current application snapshot, while account-name correction remains separately governed and audited.

`applicant_identity_name_corrections`

- `application_id`
- `applicant_id`
- `document_id`
- registered first, middle, and last-name snapshot
- applicant-reviewed document first, middle, and last-name reading
- `status` — `OCR_REVIEWED`, `REQUESTED`, `APPROVED`, `REJECTED`, or `SUPERSEDED`
- request reason, requester, and request timestamp
- decision reason, decision maker, and decision timestamp
- Core synchronization timestamp

The record is unique per application and source document. OCR correction changes only the applicant-reviewed proposal; it never mutates Documents and Reporting extraction evidence. A replacement document supersedes an unresolved request. Approval updates Admissions only after Core accepts the idempotent synchronization identified by this record ID.

`applicant_next_of_kin`

- `id`
- `applicant_id`
- `full_name`
- `relationship_code`
- `phone_number`
- `email`
- `address`
- `is_primary`

`applicant_employment_histories`

- `id`
- `applicant_id`
- `employer_name`
- `position_title`
- `start_date`
- `end_date`
- `is_current`
- `responsibilities`

`applicant_referees`

- `id`
- `applicant_id`
- `full_name`
- `title`
- `organisation`
- `position_title`
- `email`
- `phone_number` (mobile)
- `work_phone_number`
- `postal_address`
- `verification_status`
- `reference_document_id`

Referee contacts remain reusable applicant-level contacts, but `application_referee_nominations` owns organisation, position, expertise, relationship, normalized email and both telephone numbers, current-invitation status, and application scope. Confidential submitted responses are immutable; applicants see status only. Replacement invitations invalidate the previous response for submission-readiness counting.

### Applications and Choices

`applications`

- `id`
- `intake_id`
- `applicant_id`
- `application_type_id`
- `application_number`
- `official_first_name`
- `official_middle_names`
- `official_last_name`
- `submitted_at`
- `calculated_total_points` nullable until final submission
- `points_calculated_at` nullable until final submission
- `payment_required`
- `payment_confirmed_at` nullable
- `payment_override_by_user_id` nullable
- `payment_override_reason` nullable
- `status` enum: `DRAFT`, `SUBMITTED`, `PAYMENT_PENDING`, `UNDER_REVIEW`, `INCOMPLETE`, `ELIGIBLE`, `NOT_ELIGIBLE`, `UNDER_ACADEMIC_REVIEW`, `ADMITTED`, `REJECTED`, `OFFERED`, `ACCEPTED`, `DECLINED`, `WITHDRAWN`, `CONVERTED` (per ADR-0014: `SHORTLISTED` and `SELECTED` are retired; `UNDER_ACADEMIC_REVIEW`, `ADMITTED`, and `REJECTED` are new — `ADMITTED` replaces `SELECTED`, and `REJECTED` is now reachable at the application level alongside the existing `NOT_ELIGIBLE`)
- `status_reason`
- `verified_by_user_id`
- `verified_at`
- `legacy_statu_id`
- unique `application_number`
- unique pair of `applicant_id` and `intake_id` for non-deleted applications across all application types (FR-APP-025)

Constraint: fee-required applications cannot move to `UNDER_REVIEW`, evaluation, or academic review unless `payment_confirmed_at` is present or a payment override is recorded.

The official-name columns are captured when the draft is created and preserve the name applicable to that application. Draft profile saves update only that application snapshot; workspace profile names are projected from it, so later applicant-profile changes do not rewrite historical names (ADR-0018). An approved identity-name correction updates the applicable application snapshot and the applicant profile; other historical application snapshots are not rewritten.

**Admissions case changes.** `application_choice_changes` records the requested preferences, original order, operator and decision. `admission_decision_corrections` retains the original stage and case version, the requester's evidence and the checker's decision. Converted cases also retain the original offer and student IDs, Registry and Finance evidence references, operators and confirmation times. `application_intake_movements` records the origin and destination, original stage, application version, fee disposition and operator under a unique case and request ID. Reopening retires the previous active decisions, reviews and choices while their original records and audit revisions remain available.

The payment owner records direct EcoCash attempts separately from confirmed application payments. The original correlator is used for status checks. A confirmed payment has one Finance receipt number. Documents and Reporting stores the official PDF and confirms the document identity back to Finance. Registry verifies returning students against their existing permanent identity before a new programme enrolment is created.


`application_status_events`

- `id`
- `application_id`
- `from_status`
- `to_status`
- `reason`
- `changed_by_user_id`
- `changed_at`

`application_programme_choices`

- `id`
- `application_id`
- `programme_id`
- `choice_rank`
- `choice_source` enum: `APPLICANT_CHOICE`, `ADMISSIONS_REASSIGNMENT`
- `choice_status` enum: `PENDING`, `ELIGIBLE`, `CONDITIONALLY_ELIGIBLE`, `INELIGIBLE`, `REQUIRES_REVIEW`, `UNDER_ACADEMIC_REVIEW`, `ADMITTED`, `REJECTED`, `OFFERED`, `CONVERTED` (per ADR-0014: `SHORTLISTED` and `SELECTED` are retired; `CONDITIONALLY_ELIGIBLE`, `REQUIRES_REVIEW`, and `UNDER_ACADEMIC_REVIEW` are new, aligning with the four `application_evaluations.status` outcomes; `ADMITTED` replaces `SELECTED`)
- `evaluation_summary`
- `decision_reason`
- unique `application_id`, `choice_rank`
- unique `application_id`, `programme_id`

The two uniqueness constraints directly fix the legacy duplicate programme-choice problem. Applicant choices remain constrained by the intake maximum. An `ADMISSIONS_REASSIGNMENT` is appended after submission with the next rank and is exempt from that capture limit; its source makes clear that Admissions, not the applicant, added it.

`programme_reassignment_events`

- `id`
- `application_id`
- `rejected_programme_choice_id`
- `selected_programme_choice_id` nullable
- `outcome` enum: `LOWER_PREFERENCE`, `INSTITUTION_ALTERNATIVE`, `APPLICATION_REJECTED`
- `evidence_json` JSONB
- `routed_by_user_id`
- `routed_at`

The event is immutable workflow evidence for ADR-0020. It records the capacity and eligibility facts used, the hierarchy and points ordering applied, and why the search was exhausted when no candidate was selected. The standard audit, soft-delete, version, and Envers requirements apply.

`application_documents`

- `id`
- `application_id`
- `document_id`
- `requirement_code`
- `is_required`
- `status`
- unique `application_id`, `requirement_code`, `document_id`

Application-type document requirements and their application snapshots also carry `capture_section_code` and applicant-category applicability. Identity requirements use `PERSONAL_DETAILS`; explicitly configured general evidence uses `SUPPORTING_DOCUMENTS`. An application draft snapshots only rules applicable to its selected applicant category.

### Academic Evidence and Subject Catalogues

`exam_bodies`

- `id`
- `code`
- `name`
- `country_id`
- `is_active`
- unique `code`

`admission_subjects`

- `id`
- `code`
- `name`
- `level` enum: `O_LEVEL`, `A_LEVEL`, `OTHER`
- `subject_group_code`
- `is_science_subject`
- `is_mathematics_subject`
- `is_english_subject`
- `is_active`
- `legacy_olevel_subject_code`
- `legacy_subject_code`
- unique `level`, `code`

`grading_scales`

- `id`
- `code`
- `name`
- `level`
- `effective_from`
- `effective_to`

`grading_scale_values`

- `id`
- `grading_scale_id`
- `grade`
- `points`
- `is_pass`
- `sort_order`
- unique `grading_scale_id`, `grade`

ZIMSEC is the baseline grading scale. Only A Level `grading_scale_values` carry a meaningful `points` value; O Level results are graded (pass/fail via `is_pass`) but do not contribute to `application_evaluations.total_points`. How other exam bodies (FR-ADM-030) map onto or alongside the ZIMSEC baseline scale is open (see functional requirements section 34).

`applicant_qualification_sittings`

- `id`
- `application_id`
- `level` enum: `O_LEVEL`, `A_LEVEL`, `DIPLOMA`, `DEGREE`, `PROFESSIONAL`, `OTHER`
- `exam_body_id` nullable
- `institution_name`
- `centre_number`
- `candidate_number`
- `year_written`
- `country_id`
- `document_id`
- `award_type_code` nullable enum-like: `DIPLOMA`, `CERTIFICATE`, `DEGREE`, `MASTERS`, `PROFESSIONAL`, `OTHER`
- `qualification_name` nullable
- `legacy_source_table`
- `legacy_source_id`

`applicant_qualification_results`

- `id`
- `qualification_sitting_id`
- `subject_id` nullable
- `subject_name_snapshot`
- `grade`
- `mark` nullable, retained for migrated legacy evidence only and not manually captured for O Level or A Level results
- `points` nullable, calculated by the system from the applicable grading scale
- `is_principal_subject` nullable
- `result_status` enum: `CAPTURED`, `VERIFIED`, `REJECTED`
- unique `qualification_sitting_id`, `subject_id` where `subject_id` is not null

This merges legacy O Level and A Level tables into one evidence model while keeping level-specific rules on the sitting/result rows.

For ZIMSEC A Level results the system-calculated point mapping is A = 5, B = 4, C = 3, D = 2, and E = 1. O Level pass status is calculated from the grading scale but contributes no points. Application submission persists the resulting total on `applications` so later evaluation uses a stable submission snapshot.

### Eligibility, Scoring, Selection

`admission_requirement_sets`

- `id`
- `programme_id`
- `application_type_id`
- `intake_id` nullable
- `version_code`
- `effective_from`
- `effective_to`
- `status` enum: `DRAFT`, `APPROVED`, `RETIRED`
- `minimum_total_points`
- `male_cutoff_points` nullable
- `female_cutoff_points` nullable
- `requires_english`
- `requires_mathematics`
- `requires_science`
- `requires_mathematics_or_science`
- `advanced_rules_json` nullable
- `advanced_rules_version` nullable
- `approved_by_user_id`
- `approved_at`

Use relational `admission_subject_requirements` for common rules and `advanced_rules_json` only for exceptional local rules that need expressions, combinations, or route-specific conditions.

Approval of a replacement requirement set retires overlapping approved versions for the same programme, application type, and intake before the new version becomes approved.

`admission_subject_requirements`

- `id`
- `requirement_set_id`
- `level`
- `subject_id` nullable
- `subject_group_code` nullable
- `requirement_type` enum: `COMPULSORY`, `ONE_OF`, `ANY_OF`, `EXCLUDED`, `WEIGHTED`
- `minimum_grade`
- `minimum_points`
- `minimum_count`
- `weight`
- `sort_order`

`application_evaluations`

- `id`
- `application_id`
- `programme_choice_id`
- `requirement_set_id`
- `status` enum: `ELIGIBLE`, `CONDITIONALLY_ELIGIBLE`, `NOT_ELIGIBLE`, `REQUIRES_REVIEW`
- `total_points`
- `rank_score`
- `missing_requirements_json`
- `rule_results_json`
- `evaluated_at`
- `evaluated_by_user_id` nullable
- unique `programme_choice_id`, `requirement_set_id`

`total_points` is copied from the server-calculated application submission snapshot; it is not captured manually by an admissions officer.

`application_clearances`

- `id`
- `application_id`
- `outcome` enum: `CONFIRMED`, `INVALIDATED`
- `payment_cleared`
- `sections_complete`
- `required_documents_verified`
- `qualifications_verified`
- `confirmed_by_user_id`
- `confirmed_at`
- `reason`
- `invalidated_by_user_id` nullable
- `invalidated_at` nullable
- `invalidation_reason` nullable
- unique active confirmed clearance per application

This is the audited evidence behind the user-facing “Confirmed by Admissions” state; the application retains its internal `UNDER_REVIEW` status.

`selection_rounds` (historical — read-only from ADR-0014 onward)

- `id`
- `intake_id`
- `code`
- `name`
- `status` enum: `DRAFT`, `OPEN`, `APPROVED`, `CLOSED`
- `started_at`
- `closed_at`

`selection_decisions` (historical — read-only from ADR-0014 onward)

- `id`
- `selection_round_id`
- `programme_choice_id`
- `decision` enum: `SHORTLIST`, `SELECT`, `REJECT`, `WAITLIST`
- `rank_position`
- `quota_type_code`
- `reason`
- `decided_by_user_id`
- `decided_at`
- unique `selection_round_id`, `programme_choice_id`

`academic_review_assignments` (historical — read-only from ADR-0014 onward)

- `id`
- `selection_round_id`
- `application_id`
- `programme_choice_id`
- `owning_academic_unit_id`, `owning_academic_unit_code`, `owning_academic_unit_name`
- `recommendation_academic_unit_id`, `recommendation_academic_unit_code`, `recommendation_academic_unit_name`
- `hierarchy_path_json`
- `choice_rank`
- `status` enum: `OPEN`, `CLAIMED`, `RECOMMENDED`, `RETURNED`, `COMPLETED`, `CANCELLED`
- `release_attempt`
- release, claim, completion actors and timestamps

`academic_unit_recommendations` (historical — read-only from ADR-0014 onward)

- `id`
- `academic_review_assignment_id`
- `recommendation_sequence`
- `recommendation` enum: `SHORTLIST`, `SELECT`, `REJECT`, `WAITLIST`
- `rank_position`
- `quota_type_code`
- `reason`
- `recommended_by_user_id`
- `recommended_at`
- `review_status` enum: `PENDING`, `APPROVED`, `RETURNED`, `OVERRIDDEN`
- `reviewed_by_user_id`, `reviewed_at`, `review_reason`
- `final_decision` nullable

These four tables are preserved exactly as-is for audit and case history per ADR-0014. No new row is ever written to any of them after this ADR; new academic review, recommendation, and decision processing uses the three tables below instead.

`academic_reviews`

- `id`
- `application_id`
- `programme_choice_id`
- `owning_academic_unit_id`, `owning_academic_unit_code`, `owning_academic_unit_name`
- `recommendation_academic_unit_id`, `recommendation_academic_unit_code`, `recommendation_academic_unit_name`
- `hierarchy_path_json`
- `choice_rank`
- `status` enum: `OPEN`, `CLAIMED`, `RECOMMENDED`, `RETURNED`, `COMPLETED`, `CANCELLED`
- `claimed_by_user_id`, `claimed_at`
- `completed_at`
- unique `application_id`, `programme_choice_id`

The successor to `academic_review_assignments`, scoped directly to the application and programme choice instead of a `selection_round_id`. Created automatically per FR-SEL-027 as soon as a choice becomes eligible, not released as part of a round batch. The owning leaf and resolved highest unit remain immutable workflow snapshots; recommendation authority still requires an active staff assignment at the exact `recommendation_academic_unit_id`. `status: CANCELLED` covers a review whose application or programme choice is withdrawn before completion.

`academic_recommendations`

- `id`
- `academic_review_id`
- `recommendation_sequence`
- `recommendation` enum: `RECOMMEND_ADMIT`, `RECOMMEND_REJECT`
- `reason`
- `recommended_by_user_id`
- `recommended_at`
- `review_status` enum: `PENDING`, `APPROVED`, `RETURNED`, `OVERRIDDEN`
- `reviewed_by_user_id`, `reviewed_at`, `review_reason`

The successor to `academic_unit_recommendations`, referencing `academic_reviews` instead of `academic_review_assignments`. `rank_position` and `quota_type_code` are dropped — per ADR-0014, ranking and quota category no longer factor into a recommendation. Recommendations remain advisory. Returning a recommendation for reconsideration (`review_status: RETURNED`) is a workflow action distinct from the two admission-decision actions in ADR-0014 (`Approve admission` and `Reject`); it sends the choice back to the academic unit rather than admitting or rejecting the applicant.

`programme_choice_decisions`

- `id`
- `application_id`
- `programme_choice_id`
- `decision` enum: `ADMIT`, `REJECT`
- `reason`
- `source_recommendation_id` nullable, references `academic_recommendations.id`
- `decided_by_user_id`
- `decided_at`
- unique `programme_choice_id`

The successor to `selection_decisions`, scoped directly to the application and programme choice instead of a `selection_round_id`, with no `rank_position` or `quota_type_code`. Only Admissions review creates a `programme_choice_decision`; only an `ADMIT` decision can create an offer.

### Payments

`application_payment_references`

- `id`
- `application_id`
- `reference`
- `amount_due`
- `currency_code`
- `base_currency_code` default `USD`
- `exchange_rate_id` nullable
- `base_amount_due` nullable
- `status` enum: `PENDING`, `PAID`, `EXPIRED`, `CANCELLED`
- `required_for_submission`
- unique `reference`

`application_payments`

- `id`
- `application_id`
- `payment_reference_id`
- `provider_code`
- `provider_transaction_reference`
- `amount`
- `currency_code`
- `base_currency_code` default `USD`
- `exchange_rate_id` nullable
- `base_amount` nullable
- `paid_at`
- `status` enum: `PENDING`, `CONFIRMED`, `FAILED`, `REVERSED`
- unique `provider_code`, `provider_transaction_reference`

If a ZWG application payment has no effective exchange rate, `base_amount` stays null and the payment remains unrated for finance review.

Payment ownership note: Finance owns payment references, payment confirmations, receipts, exchange rates, and posting. Admissions consumes payment status before submission/review/academic review.

### Offers and Conversion

`offer_batches` (historical — read-only from ADR-0014 onward)

- `id`
- `intake_id`
- `selection_round_id`
- `code`
- `scope_type` enum: `INSTITUTION`, `ACADEMIC_UNIT`, `PROGRAMME`
- `scope_id` nullable
- `status` enum: `DRAFT`, `APPROVED`, `DISPATCHED`, `CLOSED`
- `approved_by_user_id`
- `approved_at`

Preserved for audit and case history; no new offer batch is created after ADR-0014.

`offers`

- `id`
- `application_id`
- `programme_choice_id`
- `offer_batch_id` nullable — always null for offers created after ADR-0014; retained only so historical batch-scoped offers keep their link
- `programme_id`
- `intake_id`
- `offer_number`
- `registration_number` — Student Records reserves the permanent number per user in `student_number_reservations` for letter preparation and publication (ADR-0033). Conversion reuses it.
- `offer_type` enum: `FIRM`, `CONDITIONAL`
- `status` enum: `DRAFT`, `APPROVED`, `SENT`, `ACCEPTED`, `DECLINED`, `EXPIRED`, `WITHDRAWN`, `CONVERTED`
- `conditions_text`
- `acceptance_deadline`
- `registration_date`
- `orientation_date`
- `commencement_date`
- `generated_document_id` — references the latest published document version projected from Documents and Reporting; full version history is owned by Documents and Reporting, not Admissions
- unique `offer_number`
- unique active offer guard on `application_id`, `programme_id`

Per ADR-0014, an offer is created directly from an `ADMIT` `programme_choice_decisions` row, with no `offer_batch_id`. Regenerating the offer letter creates a new document version in Documents and Reporting and republishes `generated_document_id` to point at it; it does not create a new `offers` row. Publishing an offer emits an offer-publication event so Documents and Reporting can maintain its own programme/intake/publication-timestamp/applicant-ownership/latest-version export projection without querying Admissions directly (see FR-OFFER-047).

`offer_dispatches`

- `id`
- `offer_id`
- `delivery_method_code`
- `sent_to`
- `sent_at`
- `status`
- `provider_message_id`

`offer_responses`

- `id`
- `offer_id`
- `response` enum: `ACCEPTED`, `DECLINED`
- `responded_at`
- `responded_by_user_id` nullable
- `notes`
- unique `offer_id`

`students`

- `id`
- `user_id` — immutable Core Identity owner link
- `person_source_applicant_id`
- `source_application_id`
- `source_offer_id`
- `student_number`; also the permanent registration number, default local format `RYY####C` and foreign format `FRYY####C`
- official name, birth date, gender, disability, primary email, and primary phone snapshots
- postal and residential addresses
- emergency-contact name, relationship, phone, and email
- next-of-kin name, relationship, phone, email, and address
- `medical_information` nullable
- `student_type_code` enum: `REGULAR`, `PART_TIME`, `BLOCK_RELEASE`, `DISTANCE`, `OCCASIONAL`, `WINTER_SCHOOL`, `EXCHANGE`
- `status` enum: `PROVISIONING`, `ACTIVE`, `SUSPENDED`, `WITHDRAWN`, `DEFERRED`, `GRADUATED`, `DECEASED`, `EXPELLED`, `INACTIVE`
- `status_effective_from`, `status_effective_until`
- `photo_document_id` nullable
- `expected_graduation_year` nullable
- `current_specialisation` nullable
- `created_from_offer_id`
- unique `student_number`
- unique `user_id`, `person_source_applicant_id`, `source_application_id`, and `source_offer_id`

Student-number allocation is owned by Student Records. Prefixes, year/serial widths, safe check-letter alphabet, and layout are configurable. The public suffix uses four random digits and one random letter from `ACDEFHJKMNPRTUVWXY` by default. Student Records stores the private `allocation_sequence` per `number_prefix` and `cohort_year` on new reservations and their audit rows. Older reservations retain their original numbers and leave these fields null. Registration sessions and Finance reuse this value rather than allocating independent `REG-` or student-account numbers.

`student_programme_enrolments`

- `id`
- `student_id`
- `predecessor_enrolment_id` nullable for the original offer-derived enrolment and required by an approved transfer successor
- `programme_id`
- `programme_version_id` nullable until the first registration draft, immutable once assigned
- `intake_id`
- immutable programme code, name, intake, and source-offer snapshots
- `status` enum: `PROVISIONING`, `ACTIVE`, `DEFERRED`, `SUSPENDED`, `TRANSFERRED`, `WITHDRAWN`, `COMPLETED`
- `started_on`
- `ended_on`
- unique active enrolment guard on `student_id`
- unique original `source_offer_id` where `predecessor_enrolment_id` is null, plus one current successor per predecessor

The conversion service should atomically mark the offer accepted/converted, create the student, assign the programme, provision the student account, and trigger initial billing.

`student_status_events`

- `id`
- `student_id`
- `from_status`, `to_status`
- `reason`
- `changed_by_user_id`, `changed_at`
- `effective_from`, `effective_until`
- `change_request_id` nullable for conversion-era/bootstrap events and required for governed staff changes

`student_lifecycle_change_requests`

- `id`
- `student_id`
- `request_type` enum: `STATUS_CHANGE`, `STUDENT_TYPE_CHANGE`
- exactly one of `requested_status` or `requested_student_type_code`
- `effective_from`, `effective_until`
- `reason`
- `request_status` enum: `PENDING`, `APPROVED`, `REJECTED`, `APPLIED`
- `requested_by_user_id`, `requested_at`
- `decided_by_user_id`, `decided_at`, `decision_reason`
- `applied_at`
- unique pending request per `student_id`, `request_type`

The requester cannot decide the same lifecycle request. An approved status request updates `students`, appends `student_status_events`, and marks the request applied in one transaction. Student-type approval updates the profile without fabricating a status event.

`student_identity_cards`

- `id`, `student_id`, `card_number`, `card_version`
- `student_number`, name, programme, and academic-unit snapshots
- `photo_document_id`, `generated_document_id`, `barcode_payload`
- `issued_on`, `expires_on`
- `status` enum: `REQUESTED`, `GENERATING`, `ISSUED`, `REPLACED`, `LOST`, `STOLEN`, `EXPIRED`, `CANCELLED`, `FAILED`
- unique current-card guard per student

`student_identity_card_events` records `event_type` (`REQUEST`, `GENERATION`, `ISSUE`, `REPRINT`, `REPLACEMENT`, `LOSS`, `THEFT`, `EXPIRY`, `CANCELLATION`, or `FAILURE`), from/to status, actor, reason, and time. The generated document is owned by Documents and Reporting; Student Records owns the card lifecycle. A card snapshots the owning academic unit from the latest confirmed registration for the same active programme enrolment and cannot be created without that registration.

`registration_windows`

- `id`, `code`, `name`, `academic_period_id`
- `window_type` enum: `NORMAL`, `LATE`, `ADD_DROP`, `AMENDMENT`
- `opens_at`, `closes_at`, `status`
- optional programme-level, academic-unit, programme, student-type, and study-stage scope
- `rule_configuration_json` for small versioned local limit switches only
- approval and retirement evidence

`registration_sessions`

- `id`
- `registration_number` equal to the student's permanent student number
- `student_id`, `programme_enrolment_id`, `programme_version_id`, `academic_period_id`
- immutable programme, academic-period, and study-stage snapshots
- `registration_type` enum: `NORMAL`, `LATE`, `AMENDMENT`
- `status` enum: `DRAFT`, historical `SUBMITTED`, historical `ACADEMIC_APPROVED`, `CONFIRMED`, `REJECTED`, `CANCELLED`
- declaration, automatic-confirmation, status-reason, actor, and timestamp evidence
- unique non-cancelled student/enrolment/academic-period guard

`registration_modules`

- `id`, `registration_session_id`, `curriculum_module_id`, `module_id`
- immutable Module code, name, curriculum type, credit, and minimum-mark snapshots
- `selection_source` enum: `AUTO_COMPULSORY`, `STUDENT_ELECTIVE`, `STAFF_ELECTIVE`, `CARRY`, `REPEAT`
- `sort_order`
- partial unique current-row guard on `registration_session_id`, `curriculum_module_id`; an applied amendment soft-deletes a dropped row and may later add a new governed row without rewriting history

`curriculum_module_requirements` in Academic Setup owns versioned prerequisite and corequisite rules for a curriculum Module. `module_offering_policies` owns period-specific capacity and timetable-slot evidence. Student Records consumes the registration catalogue contract and snapshots the source offering-policy version used by validation.

`registration_overrides`

- `id`, `student_id`, `programme_enrolment_id`, `academic_period_id`
- `rule_code`, optional `module_id`, `scope_type`, `scope_id`
- `valid_from`, `valid_until`, `maximum_uses`, `consumed_uses`
- request, independent decision, reason, evidence, and status fields

`registration_amendments`

- `id`, `registration_session_id`, `amendment_number`, `status`
- before and proposed Module snapshots
- add/drop reason, window evidence, required override links
- request, decision, application, and failure evidence

Applying an amendment soft-deletes dropped current `registration_modules`, inserts added Module snapshots, confirms or releases reserved capacity, and retains the original rows for audit. The proposed snapshot contains the complete desired Module set, not only the delta.

`programme_transfer_requests`

- `id`, `student_id`, `source_enrolment_id`
- target programme/version, transfer kind, requested specialisation, and effective date
- credit/equivalence evaluation snapshot
- immutable source/target academic-unit and faculty snapshots
- `current_decision_stage`, request/decision/application evidence, and route status
- `created_enrolment_id` after atomic application

`programme_transfer_decisions`

- `programme_transfer_request_id`, `decision_stage`, and `stage_order`
- `required_capability`
- `status` enum: `PENDING`, `APPROVED`, `REJECTED`, `SKIPPED`
- decision actor/time/reason and JSON evidence
- unique request/stage and request/order guards

The route is current department, target department, current faculty, target faculty, Registry credit evaluation, and Registry final approval. Same-unit and same-faculty target stages are created as `SKIPPED`; only the current pending stage can be decided.

`student_module_result_projections`, `student_progression_projections`, and `student_financial_clearance_projections` retain versioned source-service evidence used by registration eligibility. Published-result supersession removes the previous result from current eligibility without deleting its audit trail.

`module_capacity_projections` and `module_capacity_allocations` separate Academic Setup's versioned capacity fact from Student Records' concurrency-safe reservation/confirmation/release lifecycle.

`registration_report_requests`

- report type and output format (`PDF`, `CSV`, `XLSX`)
- JSON scope, requester, request/completion timestamps, status, generated-document ID, and failure reason

Documents and Reporting `generated_documents` stores `REGISTRATION_REPORT` source metadata and the immutable scope, columns, and row snapshots. `source_registration_report_request_id` is unique, so redelivery cannot materialise a second document.

Finance owns `student_financial_clearance_policies` and immutable `student_financial_clearance_evaluations`. Policies are institution or academic-period scoped, effective-dated, USD-base thresholds with independent activation/retirement. The evaluation records request identity, account, applied policy where present, outstanding USD amount, decision code/reason, source version, and evaluated time before publishing the result to Student Records.

Student Records V7 implements the transfer, amendment, Module-attempt, capacity, eligibility-evidence, and report-request records above. V8 adds explicit predecessor lineage so a transfer successor can retain the originating offer facts without violating origin uniqueness. Capacity limits remain Academic Setup facts projected with a source version; Student Records owns only concurrency-safe reservations and confirmations. Carry and repeat requirements remain Assessment and Results facts projected by source result and decision identity. The original confirmed registration and source programme enrolment are immutable: an applied amendment or transfer is the durable successor evidence.

All Student Records business tables use the standard audit columns, optimistic locking, soft deletion where permitted, and corresponding Envers audit tables. Confirmed registration and Module snapshots are immutable; corrections use amendments rather than destructive updates.

## Suggested Implementation Order

1. Core migrations: `institution_profile`, users, governed authorization roles/capabilities/assignments, lookups, academic unit types/units, academic years/periods/intakes.
2. Academic setup migrations: programme levels/types, programmes, programme versions, modules, curriculum modules.
3. Documents/workflow/audit base.
4. Admissions setup: intake-scoped application types, fees, quotas, exam bodies, admission subjects, and grading scales.
5. Applicant profile and applications.
6. Programme choices with both uniqueness constraints.
7. Qualification sittings/results and document links.
8. Requirement sets, subject requirements, evaluations, academic reviews/recommendations, programme choice decisions (selection rounds/decisions preserved as historical predecessor tables per ADR-0014, not part of new implementation work).
9. Payment references/payments.
10. Offers, dispatch, responses, students, and student programme enrolments.

## Legacy Migration Mapping

| Legacy model/table concept     | Fresh target                                                                                    |
| ------------------------------ | ----------------------------------------------------------------------------------------------- |
| `ApplicantsDetail`             | `applicants` plus `applications`                                                                |
| `ApplicationType`              | `application_types`                                                                             |
| `Intake`                       | `intakes`                                                                                       |
| `ProgrammeChoice`              | `application_programme_choices`                                                                 |
| `ApplicantOlevelQualification` | `applicant_qualification_sittings` + `applicant_qualification_results` where level is `O_LEVEL` |
| `ApplicantAlevelQualification` | `applicant_qualification_sittings` + `applicant_qualification_results` where level is `A_LEVEL` |
| `OlevelSubject`, `Subject`     | `admission_subjects`                                                                            |
| `Point`                        | `grading_scale_values`                                                                          |
| `ApplicantsPoint`              | `application_evaluations`                                                                       |
| `ProgrammeRequirement`         | `admission_requirement_sets`                                                                    |
| `ProgrammeRequirementsSubject` | `admission_subject_requirements`                                                                |
| `ApplicantPayment`             | `application_payment_references` + `application_payments`                                       |
| `OfferLetter`                  | `offers`, `offer_dispatches`, generated document record                                         |
| `Faculty`, `Department`        | `academic_unit_types`, `academic_units`                                                         |
| `Programme`                    | `programmes`, `programme_versions`                                                              |
| legacy `Course`                | `modules`, `curriculum_modules`                                                                 |

## Settled Decisions

- eMhare will be split into services, not built as one modular monolith.
- Applicants must sign up or log in before starting, editing, submitting, or responding to an application.
- Admission requirements will use relational rules plus a small versioned expression/rules JSON for advanced local cases.
- Applicants must pay application fees. Fee-required applications cannot enter review, evaluation, or selection until payment is confirmed or an authorised override/waiver is recorded.
