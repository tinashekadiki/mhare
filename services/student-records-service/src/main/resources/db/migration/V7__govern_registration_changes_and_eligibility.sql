-- Author: Tinashe K

-- Registration amendments preserve historical rows through soft deletion, while allowing a
-- previously dropped Module to be re-added by a later governed amendment.
ALTER TABLE registration_modules DROP CONSTRAINT uk_registration_modules_curriculum;
ALTER TABLE registration_modules DROP CONSTRAINT uk_registration_modules_module;
CREATE UNIQUE INDEX uk_registration_modules_current_curriculum
  ON registration_modules(registration_session_id, curriculum_module_id)
  WHERE deleted_at IS NULL;
CREATE UNIQUE INDEX uk_registration_modules_current_module
  ON registration_modules(registration_session_id, module_id)
  WHERE deleted_at IS NULL;
-- Preserve confirmed registrations and programme enrolments through governed changes,
-- and retain authoritative eligibility/capacity evidence used at confirmation.

ALTER TABLE registration_sessions
    ADD COLUMN eligibility_evidence_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    ADD COLUMN eligibility_checked_at timestamptz,
    ADD COLUMN financial_clearance_request_sequence integer NOT NULL DEFAULT 0,
    ADD COLUMN financial_clearance_requested_at timestamptz,
    ADD CONSTRAINT ck_registration_financial_clearance_request CHECK (
      (financial_clearance_request_sequence = 0 AND financial_clearance_requested_at IS NULL)
      OR (financial_clearance_request_sequence > 0 AND financial_clearance_requested_at IS NOT NULL)
    );

ALTER TABLE registration_sessions_aud
    ADD COLUMN eligibility_evidence_json jsonb,
    ADD COLUMN eligibility_checked_at timestamptz,
    ADD COLUMN financial_clearance_request_sequence integer,
    ADD COLUMN financial_clearance_requested_at timestamptz;

CREATE TABLE module_attempt_requirements (
    id uuid PRIMARY KEY,
    student_id uuid NOT NULL REFERENCES students(id),
    programme_enrolment_id uuid NOT NULL REFERENCES student_programme_enrolments(id),
    academic_period_id uuid NOT NULL,
    curriculum_module_id uuid NOT NULL,
    module_id uuid NOT NULL,
    module_code varchar(50) NOT NULL,
    module_name varchar(200) NOT NULL,
    credit_value numeric(8,2) NOT NULL,
    requirement_type varchar(20) NOT NULL,
    source_result_id uuid NOT NULL,
    source_decision_id uuid,
    source_version bigint NOT NULL,
    status varchar(20) NOT NULL,
    projected_at timestamptz NOT NULL,
    fulfilled_registration_session_id uuid REFERENCES registration_sessions(id),
    fulfilled_at timestamptz,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT uk_module_attempt_requirement_source UNIQUE (source_result_id, requirement_type),
    CONSTRAINT ck_module_attempt_requirement_type CHECK (requirement_type IN ('CARRY', 'REPEAT')),
    CONSTRAINT ck_module_attempt_requirement_status CHECK (status IN ('REQUIRED', 'FULFILLED', 'WAIVED')),
    CONSTRAINT ck_module_attempt_requirement_credit CHECK (credit_value > 0),
    CONSTRAINT ck_module_attempt_requirement_fulfilment CHECK (
        (status = 'REQUIRED' AND fulfilled_registration_session_id IS NULL AND fulfilled_at IS NULL)
        OR (status = 'FULFILLED' AND fulfilled_registration_session_id IS NOT NULL AND fulfilled_at IS NOT NULL)
        OR status = 'WAIVED'
    )
);

CREATE INDEX idx_module_attempt_requirements_registration
    ON module_attempt_requirements (student_id, programme_enrolment_id, academic_period_id, status)
    WHERE deleted_at IS NULL;

CREATE TABLE module_attempt_requirements_aud (
    id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint,
    student_id uuid, programme_enrolment_id uuid, academic_period_id uuid,
    curriculum_module_id uuid, module_id uuid, module_code varchar(50), module_name varchar(200),
    credit_value numeric(8,2), requirement_type varchar(20), source_result_id uuid,
    source_decision_id uuid, source_version bigint, status varchar(20), projected_at timestamptz,
    fulfilled_registration_session_id uuid, fulfilled_at timestamptz,
    created_at timestamptz, updated_at timestamptz, created_by_user_id uuid,
    modified_by_user_id uuid, deleted_at timestamptz, deleted_by_user_id uuid, version bigint,
    PRIMARY KEY (id, rev)
);

CREATE TABLE module_capacity_projections (
    id uuid PRIMARY KEY,
    academic_period_id uuid NOT NULL,
    curriculum_module_id uuid NOT NULL,
    module_id uuid NOT NULL,
    capacity_limit integer NOT NULL,
    source_service varchar(80) NOT NULL,
    source_version bigint NOT NULL,
    projected_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT uk_module_capacity_projection UNIQUE (academic_period_id, curriculum_module_id),
    CONSTRAINT ck_module_capacity_limit CHECK (capacity_limit > 0),
    CONSTRAINT ck_module_capacity_source CHECK (length(trim(source_service)) > 0)
);

CREATE TABLE module_capacity_projections_aud (
    id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint,
    academic_period_id uuid, curriculum_module_id uuid, module_id uuid, capacity_limit integer,
    source_service varchar(80), source_version bigint, projected_at timestamptz,
    created_at timestamptz, updated_at timestamptz, created_by_user_id uuid,
    modified_by_user_id uuid, deleted_at timestamptz, deleted_by_user_id uuid, version bigint,
    PRIMARY KEY (id, rev)
);

CREATE TABLE module_capacity_allocations (
    id uuid PRIMARY KEY,
    capacity_projection_id uuid NOT NULL REFERENCES module_capacity_projections(id),
    registration_session_id uuid NOT NULL REFERENCES registration_sessions(id),
    registration_module_id uuid NOT NULL REFERENCES registration_modules(id),
    status varchar(20) NOT NULL,
    reserved_at timestamptz NOT NULL,
    confirmed_at timestamptz,
    released_at timestamptz,
    release_reason varchar(1000),
    registration_override_id uuid REFERENCES registration_overrides(id),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT uk_module_capacity_allocation UNIQUE (registration_session_id, registration_module_id),
    CONSTRAINT ck_module_capacity_allocation_status CHECK (status IN ('RESERVED', 'CONFIRMED', 'RELEASED')),
    CONSTRAINT ck_module_capacity_allocation_lifecycle CHECK (
        (status = 'RESERVED' AND confirmed_at IS NULL AND released_at IS NULL AND release_reason IS NULL)
        OR (status = 'CONFIRMED' AND confirmed_at IS NOT NULL AND released_at IS NULL AND release_reason IS NULL)
        OR (status = 'RELEASED' AND released_at IS NOT NULL AND length(trim(release_reason)) > 0)
    )
);

CREATE INDEX idx_module_capacity_allocations_occupancy
    ON module_capacity_allocations (capacity_projection_id, status)
    WHERE deleted_at IS NULL AND status IN ('RESERVED', 'CONFIRMED');

CREATE TABLE module_capacity_allocations_aud (
    id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint,
    capacity_projection_id uuid, registration_session_id uuid, registration_module_id uuid,
    status varchar(20), reserved_at timestamptz, confirmed_at timestamptz,
    released_at timestamptz, release_reason varchar(1000), registration_override_id uuid,
    created_at timestamptz,
    updated_at timestamptz, created_by_user_id uuid, modified_by_user_id uuid,
    deleted_at timestamptz, deleted_by_user_id uuid, version bigint,
    PRIMARY KEY (id, rev)
);

CREATE TABLE student_module_result_projections (
    id uuid PRIMARY KEY,
    student_id uuid NOT NULL REFERENCES students(id),
    module_id uuid NOT NULL,
    curriculum_module_id uuid,
    module_code varchar(50) NOT NULL,
    mark numeric(5,2),
    passed boolean NOT NULL,
    source_result_id uuid NOT NULL,
    source_version bigint NOT NULL,
    superseded_by_source_result_id uuid,
    superseded_at timestamptz,
    published_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT uk_student_module_result_projection UNIQUE (source_result_id),
    CONSTRAINT ck_student_module_result_mark CHECK (mark IS NULL OR mark BETWEEN 0 AND 100),
    CONSTRAINT ck_student_module_result_supersession CHECK (
      (superseded_by_source_result_id IS NULL AND superseded_at IS NULL)
      OR (superseded_by_source_result_id IS NOT NULL AND superseded_at IS NOT NULL
          AND superseded_by_source_result_id <> source_result_id)
    )
);

CREATE INDEX idx_student_module_result_eligibility
    ON student_module_result_projections (student_id, module_id, passed, published_at DESC)
    WHERE deleted_at IS NULL AND superseded_by_source_result_id IS NULL;

CREATE TABLE student_module_result_projections_aud (
    id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint,
    student_id uuid, module_id uuid, curriculum_module_id uuid, module_code varchar(50),
    mark numeric(5,2), passed boolean, source_result_id uuid, source_version bigint,
    superseded_by_source_result_id uuid, superseded_at timestamptz,
    published_at timestamptz, created_at timestamptz, updated_at timestamptz,
    created_by_user_id uuid, modified_by_user_id uuid, deleted_at timestamptz,
    deleted_by_user_id uuid, version bigint,
    PRIMARY KEY (id, rev)
);

CREATE TABLE student_progression_projections (
    id uuid PRIMARY KEY,
    student_id uuid NOT NULL REFERENCES students(id),
    programme_enrolment_id uuid NOT NULL REFERENCES student_programme_enrolments(id),
    from_stage integer NOT NULL,
    allowed_stage integer NOT NULL,
    decision_code varchar(50) NOT NULL,
    progression_allowed boolean NOT NULL,
    source_decision_id uuid NOT NULL,
    source_version bigint NOT NULL,
    decided_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT uk_student_progression_projection UNIQUE (source_decision_id),
    CONSTRAINT ck_student_progression_stages CHECK (from_stage > 0 AND allowed_stage > 0),
    CONSTRAINT ck_student_progression_decision CHECK (length(trim(decision_code)) > 0)
);

CREATE INDEX idx_student_progression_eligibility
    ON student_progression_projections (student_id, programme_enrolment_id, decided_at DESC)
    WHERE deleted_at IS NULL;

CREATE TABLE student_progression_projections_aud (
    id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint,
    student_id uuid, programme_enrolment_id uuid, from_stage integer, allowed_stage integer,
    decision_code varchar(50), progression_allowed boolean, source_decision_id uuid,
    source_version bigint, decided_at timestamptz, created_at timestamptz, updated_at timestamptz,
    created_by_user_id uuid, modified_by_user_id uuid, deleted_at timestamptz,
    deleted_by_user_id uuid, version bigint,
    PRIMARY KEY (id, rev)
);

CREATE TABLE student_financial_clearance_projections (
    id uuid PRIMARY KEY,
    student_id uuid NOT NULL REFERENCES students(id),
    programme_enrolment_id uuid NOT NULL REFERENCES student_programme_enrolments(id),
    academic_period_id uuid NOT NULL,
    cleared boolean NOT NULL,
    clearance_code varchar(80) NOT NULL,
    reason varchar(1000) NOT NULL,
    source_clearance_id uuid NOT NULL,
    source_version bigint NOT NULL,
    checked_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT uk_student_financial_clearance_projection UNIQUE (source_clearance_id),
    CONSTRAINT ck_student_financial_clearance_code CHECK (length(trim(clearance_code)) > 0),
    CONSTRAINT ck_student_financial_clearance_reason CHECK (length(trim(reason)) > 0)
);

CREATE INDEX idx_student_financial_clearance_eligibility
    ON student_financial_clearance_projections
       (student_id, programme_enrolment_id, academic_period_id, checked_at DESC)
    WHERE deleted_at IS NULL;

CREATE TABLE student_financial_clearance_projections_aud (
    id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint,
    student_id uuid, programme_enrolment_id uuid, academic_period_id uuid, cleared boolean,
    clearance_code varchar(80), reason varchar(1000), source_clearance_id uuid,
    source_version bigint, checked_at timestamptz, created_at timestamptz,
    updated_at timestamptz, created_by_user_id uuid, modified_by_user_id uuid,
    deleted_at timestamptz, deleted_by_user_id uuid, version bigint,
    PRIMARY KEY (id, rev)
);

CREATE TABLE registration_amendments (
    id uuid PRIMARY KEY,
    registration_session_id uuid NOT NULL REFERENCES registration_sessions(id),
    amendment_number integer NOT NULL,
    status varchar(20) NOT NULL,
    reason varchar(1000) NOT NULL,
    before_modules_json jsonb NOT NULL,
    proposed_modules_json jsonb NOT NULL,
    eligibility_evidence_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    eligibility_checked_at timestamptz,
    registration_window_id uuid REFERENCES registration_windows(id),
    registration_override_id uuid REFERENCES registration_overrides(id),
    approval_required boolean NOT NULL,
    requested_by_user_id uuid NOT NULL,
    requested_at timestamptz NOT NULL,
    decided_by_user_id uuid,
    decided_at timestamptz,
    decision_reason varchar(1000),
    applied_by_user_id uuid,
    applied_at timestamptz,
    failure_reason varchar(1000),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT uk_registration_amendment_number UNIQUE (registration_session_id, amendment_number),
    CONSTRAINT ck_registration_amendment_status CHECK (status IN ('REQUESTED', 'APPROVED', 'REJECTED', 'APPLIED', 'FAILED')),
    CONSTRAINT ck_registration_amendment_reason CHECK (length(trim(reason)) >= 10),
    CONSTRAINT ck_registration_amendment_maker_checker CHECK (
        decided_by_user_id IS NULL OR decided_by_user_id <> requested_by_user_id
    ),
    CONSTRAINT ck_registration_amendment_decision CHECK (
        (status = 'REQUESTED' AND decided_by_user_id IS NULL AND decided_at IS NULL AND decision_reason IS NULL AND applied_at IS NULL)
        OR (status IN ('APPROVED', 'REJECTED') AND decided_by_user_id IS NOT NULL AND decided_at IS NOT NULL AND length(trim(decision_reason)) > 0 AND applied_at IS NULL)
        OR (status = 'APPLIED' AND applied_by_user_id IS NOT NULL AND applied_at IS NOT NULL)
        OR (status = 'FAILED' AND length(trim(failure_reason)) > 0)
    )
);

CREATE INDEX idx_registration_amendments_queue
    ON registration_amendments (status, requested_at DESC) WHERE deleted_at IS NULL;

CREATE TABLE registration_amendments_aud (
    id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint,
    registration_session_id uuid, amendment_number integer, status varchar(20), reason varchar(1000),
    before_modules_json jsonb, proposed_modules_json jsonb, eligibility_evidence_json jsonb,
    eligibility_checked_at timestamptz, registration_window_id uuid,
    registration_override_id uuid, approval_required boolean, requested_by_user_id uuid,
    requested_at timestamptz, decided_by_user_id uuid, decided_at timestamptz,
    decision_reason varchar(1000), applied_by_user_id uuid, applied_at timestamptz,
    failure_reason varchar(1000), created_at timestamptz, updated_at timestamptz,
    created_by_user_id uuid, modified_by_user_id uuid, deleted_at timestamptz,
    deleted_by_user_id uuid, version bigint,
    PRIMARY KEY (id, rev)
);

CREATE TABLE programme_transfer_requests (
    id uuid PRIMARY KEY,
    student_id uuid NOT NULL REFERENCES students(id),
    source_enrolment_id uuid NOT NULL REFERENCES student_programme_enrolments(id),
    target_programme_id uuid NOT NULL,
    target_programme_version_id uuid NOT NULL,
    target_programme_code varchar(50) NOT NULL,
    target_programme_name varchar(200) NOT NULL,
    source_academic_unit_id uuid NOT NULL,
    source_academic_unit_name varchar(180) NOT NULL,
    target_academic_unit_id uuid NOT NULL,
    target_academic_unit_name varchar(180) NOT NULL,
    source_faculty_id uuid NOT NULL,
    source_faculty_name varchar(180) NOT NULL,
    target_faculty_id uuid NOT NULL,
    target_faculty_name varchar(180) NOT NULL,
    same_faculty boolean NOT NULL,
    transfer_kind varchar(30) NOT NULL,
    requested_specialisation varchar(200),
    effective_date date NOT NULL,
    equivalence_evidence_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    status varchar(20) NOT NULL,
    current_decision_stage varchar(40),
    reason varchar(1000) NOT NULL,
    requested_by_user_id uuid NOT NULL,
    requested_at timestamptz NOT NULL,
    decided_by_user_id uuid,
    decided_at timestamptz,
    decision_reason varchar(1000),
    created_enrolment_id uuid REFERENCES student_programme_enrolments(id),
    applied_at timestamptz,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT ck_programme_transfer_kind CHECK (transfer_kind IN ('PROGRAMME_CHANGE', 'INTERNAL_TRANSFER', 'SPECIALISATION_CHANGE')),
    CONSTRAINT ck_programme_transfer_status CHECK (status IN ('REQUESTED', 'IN_REVIEW', 'REJECTED', 'APPLIED')),
    CONSTRAINT ck_programme_transfer_reason CHECK (length(trim(reason)) >= 10),
    CONSTRAINT ck_programme_transfer_maker_checker CHECK (decided_by_user_id IS NULL OR decided_by_user_id <> requested_by_user_id),
    CONSTRAINT ck_programme_transfer_decision CHECK (
        (status IN ('REQUESTED', 'IN_REVIEW') AND current_decision_stage IS NOT NULL
          AND decided_by_user_id IS NULL AND decided_at IS NULL AND decision_reason IS NULL
          AND created_enrolment_id IS NULL AND applied_at IS NULL)
        OR (status = 'REJECTED' AND current_decision_stage IS NULL
          AND decided_by_user_id IS NOT NULL AND decided_at IS NOT NULL
          AND length(trim(decision_reason)) > 0 AND created_enrolment_id IS NULL AND applied_at IS NULL)
        OR (status = 'APPLIED' AND current_decision_stage IS NULL
          AND decided_by_user_id IS NOT NULL AND decided_at IS NOT NULL
          AND length(trim(decision_reason)) > 0 AND created_enrolment_id IS NOT NULL AND applied_at IS NOT NULL)
    )
);

CREATE UNIQUE INDEX uk_programme_transfer_pending
    ON programme_transfer_requests (source_enrolment_id)
    WHERE deleted_at IS NULL AND status IN ('REQUESTED', 'IN_REVIEW');

CREATE TABLE programme_transfer_decisions (
    id uuid PRIMARY KEY,
    programme_transfer_request_id uuid NOT NULL REFERENCES programme_transfer_requests(id),
    decision_stage varchar(40) NOT NULL,
    stage_order integer NOT NULL,
    status varchar(20) NOT NULL,
    required_capability varchar(100) NOT NULL,
    decision_by_user_id uuid,
    decision_at timestamptz,
    decision_reason varchar(1000),
    evidence_json jsonb NOT NULL DEFAULT '{}'::jsonb,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT uk_programme_transfer_decision_stage
      UNIQUE (programme_transfer_request_id, decision_stage),
    CONSTRAINT uk_programme_transfer_decision_order
      UNIQUE (programme_transfer_request_id, stage_order),
    CONSTRAINT ck_programme_transfer_decision_stage CHECK (decision_stage IN (
      'CURRENT_DEPARTMENT_REVIEW', 'TARGET_DEPARTMENT_REVIEW',
      'CURRENT_FACULTY_APPROVAL', 'TARGET_FACULTY_APPROVAL',
      'REGISTRY_CREDIT_EVALUATION', 'REGISTRY_FINAL_APPROVAL'
    )),
    CONSTRAINT ck_programme_transfer_decision_status
      CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'SKIPPED')),
    CONSTRAINT ck_programme_transfer_decision_order_positive CHECK (stage_order > 0),
    CONSTRAINT ck_programme_transfer_decision_capability
      CHECK (length(trim(required_capability)) > 0),
    CONSTRAINT ck_programme_transfer_decision_lifecycle CHECK (
      (status IN ('PENDING', 'SKIPPED') AND decision_by_user_id IS NULL
        AND decision_at IS NULL AND decision_reason IS NULL)
      OR (status IN ('APPROVED', 'REJECTED') AND decision_by_user_id IS NOT NULL
        AND decision_at IS NOT NULL AND length(trim(decision_reason)) > 0)
    )
);

CREATE INDEX idx_programme_transfer_decision_queue
    ON programme_transfer_decisions (decision_stage, status, created_at)
    WHERE deleted_at IS NULL AND status = 'PENDING';

CREATE TABLE programme_transfer_decisions_aud (
    id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint,
    programme_transfer_request_id uuid, decision_stage varchar(40), stage_order integer,
    status varchar(20), required_capability varchar(100), decision_by_user_id uuid,
    decision_at timestamptz, decision_reason varchar(1000), evidence_json jsonb,
    created_at timestamptz, updated_at timestamptz, created_by_user_id uuid,
    modified_by_user_id uuid, deleted_at timestamptz, deleted_by_user_id uuid,
    version bigint,
    PRIMARY KEY (id, rev)
);

CREATE TABLE programme_transfer_requests_aud (
    id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint,
    student_id uuid, source_enrolment_id uuid, target_programme_id uuid,
    target_programme_version_id uuid, target_programme_code varchar(50), target_programme_name varchar(200),
    source_academic_unit_id uuid, source_academic_unit_name varchar(180),
    target_academic_unit_id uuid, target_academic_unit_name varchar(180),
    source_faculty_id uuid, source_faculty_name varchar(180),
    target_faculty_id uuid, target_faculty_name varchar(180), same_faculty boolean,
    transfer_kind varchar(30), requested_specialisation varchar(200), effective_date date,
    equivalence_evidence_json jsonb, status varchar(20), current_decision_stage varchar(40), reason varchar(1000),
    requested_by_user_id uuid, requested_at timestamptz, decided_by_user_id uuid,
    decided_at timestamptz, decision_reason varchar(1000), created_enrolment_id uuid,
    applied_at timestamptz, created_at timestamptz, updated_at timestamptz,
    created_by_user_id uuid, modified_by_user_id uuid, deleted_at timestamptz,
    deleted_by_user_id uuid, version bigint,
    PRIMARY KEY (id, rev)
);

CREATE TABLE registration_report_requests (
    id uuid PRIMARY KEY,
    report_type varchar(40) NOT NULL,
    output_format varchar(10) NOT NULL,
    scope_json jsonb NOT NULL,
    status varchar(20) NOT NULL,
    requested_by_user_id uuid NOT NULL,
    requested_at timestamptz NOT NULL,
    generated_document_id uuid,
    completed_at timestamptz,
    failure_reason varchar(1000),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT ck_registration_report_type CHECK (report_type IN ('ENROLMENT', 'CLASS_LIST', 'REGISTRATION_PROGRESS', 'LIFECYCLE_CHANGES', 'LATE_REGISTRATIONS', 'AMENDMENTS', 'CAPACITY_EXCEPTIONS', 'OVERRIDE_USAGE')),
    CONSTRAINT ck_registration_report_format CHECK (output_format IN ('PDF', 'XLSX', 'CSV')),
    CONSTRAINT ck_registration_report_status CHECK (status IN ('REQUESTED', 'GENERATING', 'COMPLETED', 'FAILED'))
);

CREATE INDEX idx_registration_report_requests_queue
    ON registration_report_requests (status, requested_at) WHERE deleted_at IS NULL;

CREATE TABLE registration_report_requests_aud (
    id uuid NOT NULL, rev integer NOT NULL REFERENCES revinfo(rev), revtype smallint,
    report_type varchar(40), output_format varchar(10), scope_json jsonb, status varchar(20),
    requested_by_user_id uuid, requested_at timestamptz, generated_document_id uuid,
    completed_at timestamptz, failure_reason varchar(1000), created_at timestamptz,
    updated_at timestamptz, created_by_user_id uuid, modified_by_user_id uuid,
    deleted_at timestamptz, deleted_by_user_id uuid, version bigint,
    PRIMARY KEY (id, rev)
);

ALTER TABLE module_capacity_allocations
    ALTER COLUMN registration_module_id DROP NOT NULL,
    ADD COLUMN registration_amendment_id uuid REFERENCES registration_amendments(id),
    ADD CONSTRAINT ck_module_capacity_allocation_owner CHECK (
      (registration_module_id IS NOT NULL AND registration_amendment_id IS NULL)
      OR (registration_module_id IS NULL AND registration_amendment_id IS NOT NULL)
    ),
    ADD CONSTRAINT uk_module_capacity_amendment_allocation
      UNIQUE (registration_amendment_id, capacity_projection_id);

ALTER TABLE module_capacity_allocations_aud
    ADD COLUMN registration_amendment_id uuid;
