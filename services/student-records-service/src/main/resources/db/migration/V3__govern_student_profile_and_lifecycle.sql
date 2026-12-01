-- Author: Tinashe K

ALTER TABLE students
  ADD COLUMN student_type_code varchar(30) NOT NULL DEFAULT 'REGULAR',
  ADD COLUMN photo_document_id uuid,
  ADD COLUMN emergency_contact_name varchar(250),
  ADD COLUMN emergency_contact_relationship varchar(100),
  ADD COLUMN emergency_contact_phone varchar(50),
  ADD COLUMN emergency_contact_email varchar(200),
  ADD COLUMN next_of_kin_name varchar(250),
  ADD COLUMN next_of_kin_relationship varchar(100),
  ADD COLUMN next_of_kin_phone varchar(50),
  ADD COLUMN next_of_kin_email varchar(200),
  ADD COLUMN next_of_kin_address varchar(500),
  ADD COLUMN medical_information varchar(2000),
  ADD COLUMN status_effective_from date,
  ADD COLUMN status_effective_until date,
  ADD COLUMN expected_graduation_year integer,
  ADD COLUMN current_specialisation varchar(200);

ALTER TABLE students_aud
  ADD COLUMN student_type_code varchar(30),
  ADD COLUMN photo_document_id uuid,
  ADD COLUMN emergency_contact_name varchar(250),
  ADD COLUMN emergency_contact_relationship varchar(100),
  ADD COLUMN emergency_contact_phone varchar(50),
  ADD COLUMN emergency_contact_email varchar(200),
  ADD COLUMN next_of_kin_name varchar(250),
  ADD COLUMN next_of_kin_relationship varchar(100),
  ADD COLUMN next_of_kin_phone varchar(50),
  ADD COLUMN next_of_kin_email varchar(200),
  ADD COLUMN next_of_kin_address varchar(500),
  ADD COLUMN medical_information varchar(2000),
  ADD COLUMN status_effective_from date,
  ADD COLUMN status_effective_until date,
  ADD COLUMN expected_graduation_year integer,
  ADD COLUMN current_specialisation varchar(200);

ALTER TABLE students DROP CONSTRAINT ck_students_status;
ALTER TABLE students
  ADD CONSTRAINT ck_students_status CHECK (
    status IN ('PROVISIONING', 'ACTIVE', 'SUSPENDED', 'WITHDRAWN', 'DEFERRED',
               'GRADUATED', 'DECEASED', 'EXPELLED', 'INACTIVE')),
  ADD CONSTRAINT ck_students_type CHECK (
    student_type_code IN ('REGULAR', 'PART_TIME', 'BLOCK_RELEASE', 'DISTANCE',
                          'OCCASIONAL', 'WINTER_SCHOOL', 'EXCHANGE')),
  ADD CONSTRAINT ck_students_status_effectivity CHECK (
    status_effective_until IS NULL OR status_effective_from IS NULL
      OR status_effective_until >= status_effective_from),
  ADD CONSTRAINT ck_students_expected_graduation_year CHECK (
    expected_graduation_year IS NULL OR expected_graduation_year BETWEEN 1900 AND 2300);

ALTER TABLE student_status_events
  ADD COLUMN effective_from date,
  ADD COLUMN effective_until date,
  ADD COLUMN change_request_id uuid;

ALTER TABLE student_status_events_aud
  ADD COLUMN effective_from date,
  ADD COLUMN effective_until date,
  ADD COLUMN change_request_id uuid;

ALTER TABLE student_status_events DROP CONSTRAINT ck_student_status_events_status;
ALTER TABLE student_status_events
  ADD CONSTRAINT ck_student_status_events_status CHECK (
    (from_status IS NULL OR from_status IN
      ('PROVISIONING', 'ACTIVE', 'SUSPENDED', 'WITHDRAWN', 'DEFERRED',
       'GRADUATED', 'DECEASED', 'EXPELLED', 'INACTIVE'))
    AND to_status IN
      ('PROVISIONING', 'ACTIVE', 'SUSPENDED', 'WITHDRAWN', 'DEFERRED',
       'GRADUATED', 'DECEASED', 'EXPELLED', 'INACTIVE')),
  ADD CONSTRAINT ck_student_status_events_effectivity CHECK (
    effective_until IS NULL OR effective_from IS NULL OR effective_until >= effective_from);

CREATE TABLE student_lifecycle_change_requests (
  id uuid PRIMARY KEY,
  student_id uuid NOT NULL REFERENCES students(id),
  request_type varchar(30) NOT NULL,
  requested_status varchar(30),
  requested_student_type_code varchar(30),
  effective_from date,
  effective_until date,
  reason varchar(1000) NOT NULL,
  request_status varchar(30) NOT NULL,
  requested_by_user_id uuid NOT NULL,
  requested_at timestamptz NOT NULL,
  decided_by_user_id uuid,
  decided_at timestamptz,
  decision_reason varchar(1000),
  applied_at timestamptz,
  created_at timestamptz NOT NULL,
  updated_at timestamptz NOT NULL,
  created_by_user_id uuid,
  modified_by_user_id uuid,
  deleted_at timestamptz,
  deleted_by_user_id uuid,
  version bigint NOT NULL,
  CONSTRAINT ck_student_lifecycle_request_type CHECK (
    request_type IN ('STATUS_CHANGE', 'STUDENT_TYPE_CHANGE')),
  CONSTRAINT ck_student_lifecycle_requested_status CHECK (
    requested_status IS NULL OR requested_status IN
      ('ACTIVE', 'SUSPENDED', 'WITHDRAWN', 'DEFERRED', 'GRADUATED',
       'DECEASED', 'EXPELLED', 'INACTIVE')),
  CONSTRAINT ck_student_lifecycle_requested_type CHECK (
    requested_student_type_code IS NULL OR requested_student_type_code IN
      ('REGULAR', 'PART_TIME', 'BLOCK_RELEASE', 'DISTANCE',
       'OCCASIONAL', 'WINTER_SCHOOL', 'EXCHANGE')),
  CONSTRAINT ck_student_lifecycle_request_target CHECK (
    (request_type = 'STATUS_CHANGE' AND requested_status IS NOT NULL
      AND requested_student_type_code IS NULL)
    OR
    (request_type = 'STUDENT_TYPE_CHANGE' AND requested_status IS NULL
      AND requested_student_type_code IS NOT NULL)),
  CONSTRAINT ck_student_lifecycle_request_status CHECK (
    request_status IN ('PENDING', 'APPROVED', 'REJECTED', 'APPLIED')),
  CONSTRAINT ck_student_lifecycle_request_decision CHECK (
    (request_status = 'PENDING' AND decided_by_user_id IS NULL AND decided_at IS NULL
      AND decision_reason IS NULL AND applied_at IS NULL)
    OR
    (request_status = 'REJECTED' AND decided_by_user_id IS NOT NULL AND decided_at IS NOT NULL
      AND decision_reason IS NOT NULL AND applied_at IS NULL)
    OR
    (request_status IN ('APPROVED', 'APPLIED') AND decided_by_user_id IS NOT NULL
      AND decided_at IS NOT NULL AND decision_reason IS NOT NULL)),
  CONSTRAINT ck_student_lifecycle_request_maker_checker CHECK (
    decided_by_user_id IS NULL OR decided_by_user_id <> requested_by_user_id),
  CONSTRAINT ck_student_lifecycle_request_effectivity CHECK (
    effective_until IS NULL OR effective_from IS NULL OR effective_until >= effective_from)
);

CREATE TABLE student_lifecycle_change_requests_aud (
  id uuid NOT NULL,
  rev integer NOT NULL REFERENCES revinfo(rev),
  revtype smallint,
  student_id uuid,
  request_type varchar(30),
  requested_status varchar(30),
  requested_student_type_code varchar(30),
  effective_from date,
  effective_until date,
  reason varchar(1000),
  request_status varchar(30),
  requested_by_user_id uuid,
  requested_at timestamptz,
  decided_by_user_id uuid,
  decided_at timestamptz,
  decision_reason varchar(1000),
  applied_at timestamptz,
  created_at timestamptz,
  updated_at timestamptz,
  created_by_user_id uuid,
  modified_by_user_id uuid,
  deleted_at timestamptz,
  deleted_by_user_id uuid,
  version bigint,
  PRIMARY KEY (id, rev)
);

ALTER TABLE student_status_events
  ADD CONSTRAINT fk_student_status_events_change_request
  FOREIGN KEY (change_request_id) REFERENCES student_lifecycle_change_requests(id);

CREATE INDEX ix_student_lifecycle_requests_student
  ON student_lifecycle_change_requests(student_id, requested_at DESC)
  WHERE deleted_at IS NULL;
CREATE INDEX ix_student_lifecycle_requests_pending
  ON student_lifecycle_change_requests(request_status, requested_at)
  WHERE deleted_at IS NULL AND request_status = 'PENDING';
CREATE UNIQUE INDEX uk_student_lifecycle_pending_type
  ON student_lifecycle_change_requests(student_id, request_type)
  WHERE deleted_at IS NULL AND request_status = 'PENDING';
