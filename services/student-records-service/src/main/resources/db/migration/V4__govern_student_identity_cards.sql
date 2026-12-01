-- Author: Tinashe K

CREATE TABLE student_identity_cards (
  id uuid PRIMARY KEY,
  student_id uuid NOT NULL REFERENCES students(id),
  programme_enrolment_id uuid NOT NULL REFERENCES student_programme_enrolments(id),
  card_number varchar(100) NOT NULL,
  card_version integer NOT NULL,
  status varchar(30) NOT NULL,
  student_number varchar(40) NOT NULL,
  cardholder_name varchar(400) NOT NULL,
  programme_id uuid NOT NULL,
  programme_version_id uuid NOT NULL,
  programme_code varchar(50) NOT NULL,
  programme_name varchar(200) NOT NULL,
  academic_unit_code varchar(50),
  academic_unit_name varchar(200),
  photo_document_id uuid,
  barcode_payload varchar(500) NOT NULL,
  issue_date date NOT NULL,
  expiry_date date NOT NULL,
  generated_document_id uuid,
  requested_by_user_id uuid NOT NULL,
  requested_at timestamptz NOT NULL,
  issued_at timestamptz,
  status_reason varchar(1000) NOT NULL,
  created_at timestamptz NOT NULL,
  updated_at timestamptz NOT NULL,
  created_by_user_id uuid,
  modified_by_user_id uuid,
  deleted_at timestamptz,
  deleted_by_user_id uuid,
  version bigint NOT NULL,
  CONSTRAINT uk_student_identity_cards_number UNIQUE (card_number),
  CONSTRAINT uk_student_identity_cards_version UNIQUE (student_id, card_version),
  CONSTRAINT ck_student_identity_cards_version CHECK (card_version > 0),
  CONSTRAINT ck_student_identity_cards_status CHECK (
    status IN ('REQUESTED', 'GENERATING', 'ISSUED', 'REPLACED', 'LOST', 'STOLEN',
               'EXPIRED', 'CANCELLED', 'FAILED')),
  CONSTRAINT ck_student_identity_cards_dates CHECK (expiry_date >= issue_date),
  CONSTRAINT ck_student_identity_cards_document CHECK (
    (status = 'ISSUED' AND generated_document_id IS NOT NULL AND issued_at IS NOT NULL)
    OR (status <> 'ISSUED'))
);

CREATE UNIQUE INDEX uk_student_identity_cards_current
  ON student_identity_cards(student_id)
  WHERE deleted_at IS NULL AND status IN ('REQUESTED', 'GENERATING', 'ISSUED');
CREATE INDEX ix_student_identity_cards_student
  ON student_identity_cards(student_id, card_version DESC)
  WHERE deleted_at IS NULL;
CREATE INDEX ix_student_identity_cards_status
  ON student_identity_cards(status, requested_at)
  WHERE deleted_at IS NULL;

CREATE TABLE student_identity_cards_aud (
  id uuid NOT NULL,
  rev integer NOT NULL REFERENCES revinfo(rev),
  revtype smallint,
  student_id uuid,
  programme_enrolment_id uuid,
  card_number varchar(100),
  card_version integer,
  status varchar(30),
  student_number varchar(40),
  cardholder_name varchar(400),
  programme_id uuid,
  programme_version_id uuid,
  programme_code varchar(50),
  programme_name varchar(200),
  academic_unit_code varchar(50),
  academic_unit_name varchar(200),
  photo_document_id uuid,
  barcode_payload varchar(500),
  issue_date date,
  expiry_date date,
  generated_document_id uuid,
  requested_by_user_id uuid,
  requested_at timestamptz,
  issued_at timestamptz,
  status_reason varchar(1000),
  created_at timestamptz,
  updated_at timestamptz,
  created_by_user_id uuid,
  modified_by_user_id uuid,
  deleted_at timestamptz,
  deleted_by_user_id uuid,
  version bigint,
  PRIMARY KEY (id, rev)
);

CREATE TABLE student_identity_card_events (
  id uuid PRIMARY KEY,
  identity_card_id uuid NOT NULL REFERENCES student_identity_cards(id),
  from_status varchar(30),
  to_status varchar(30) NOT NULL,
  reason varchar(1000) NOT NULL,
  changed_by_user_id uuid,
  changed_at timestamptz NOT NULL,
  created_at timestamptz NOT NULL,
  updated_at timestamptz NOT NULL,
  created_by_user_id uuid,
  modified_by_user_id uuid,
  deleted_at timestamptz,
  deleted_by_user_id uuid,
  version bigint NOT NULL,
  CONSTRAINT ck_student_identity_card_events_status CHECK (
    (from_status IS NULL OR from_status IN
      ('REQUESTED', 'GENERATING', 'ISSUED', 'REPLACED', 'LOST', 'STOLEN',
       'EXPIRED', 'CANCELLED', 'FAILED'))
    AND to_status IN
      ('REQUESTED', 'GENERATING', 'ISSUED', 'REPLACED', 'LOST', 'STOLEN',
       'EXPIRED', 'CANCELLED', 'FAILED'))
);

CREATE INDEX ix_student_identity_card_events_card
  ON student_identity_card_events(identity_card_id, changed_at)
  WHERE deleted_at IS NULL;

CREATE TABLE student_identity_card_events_aud (
  id uuid NOT NULL,
  rev integer NOT NULL REFERENCES revinfo(rev),
  revtype smallint,
  identity_card_id uuid,
  from_status varchar(30),
  to_status varchar(30),
  reason varchar(1000),
  changed_by_user_id uuid,
  changed_at timestamptz,
  created_at timestamptz,
  updated_at timestamptz,
  created_by_user_id uuid,
  modified_by_user_id uuid,
  deleted_at timestamptz,
  deleted_by_user_id uuid,
  version bigint,
  PRIMARY KEY (id, rev)
);
