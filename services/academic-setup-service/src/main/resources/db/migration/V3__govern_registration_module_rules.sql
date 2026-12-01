-- Author: Tinashe K
-- Own registration prerequisites, corequisites, timetable slots, and Module capacity.

CREATE TABLE curriculum_module_requirements (
    id uuid PRIMARY KEY,
    curriculum_module_id uuid NOT NULL REFERENCES curriculum_modules(id),
    required_curriculum_module_id uuid NOT NULL REFERENCES curriculum_modules(id),
    requirement_type varchar(20) NOT NULL,
    minimum_mark numeric(5,2),
    status varchar(20) NOT NULL,
    reason varchar(1000) NOT NULL,
    approved_by_user_id uuid,
    approved_at timestamptz,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT uk_curriculum_module_requirement UNIQUE (curriculum_module_id, required_curriculum_module_id, requirement_type),
    CONSTRAINT ck_curriculum_module_requirement_distinct CHECK (curriculum_module_id <> required_curriculum_module_id),
    CONSTRAINT ck_curriculum_module_requirement_type CHECK (requirement_type IN ('PREREQUISITE','COREQUISITE')),
    CONSTRAINT ck_curriculum_module_requirement_status CHECK (status IN ('DRAFT','ACTIVE','RETIRED')),
    CONSTRAINT ck_curriculum_module_requirement_mark CHECK (minimum_mark IS NULL OR minimum_mark BETWEEN 0 AND 100),
    CONSTRAINT ck_curriculum_module_requirement_approval CHECK (
      (status='DRAFT' AND approved_by_user_id IS NULL AND approved_at IS NULL)
      OR (status IN ('ACTIVE','RETIRED') AND approved_by_user_id IS NOT NULL AND approved_at IS NOT NULL)
    )
);
CREATE INDEX idx_curriculum_module_requirements_resolution ON curriculum_module_requirements(curriculum_module_id,status) WHERE deleted_at IS NULL;
CREATE TABLE curriculum_module_requirements_aud (
 id uuid NOT NULL,rev integer NOT NULL REFERENCES revinfo(rev),revtype smallint,curriculum_module_id uuid,
 required_curriculum_module_id uuid,requirement_type varchar(20),minimum_mark numeric(5,2),status varchar(20),reason varchar(1000),
 approved_by_user_id uuid,approved_at timestamptz,created_at timestamptz,updated_at timestamptz,created_by_user_id uuid,
 modified_by_user_id uuid,deleted_at timestamptz,deleted_by_user_id uuid,version bigint,PRIMARY KEY(id,rev));

CREATE TABLE module_offering_policies (
    id uuid PRIMARY KEY,
    academic_period_id uuid NOT NULL REFERENCES academic_periods(id),
    curriculum_module_id uuid NOT NULL REFERENCES curriculum_modules(id),
    capacity_limit integer,
    timetable_slots_json jsonb NOT NULL DEFAULT '[]'::jsonb,
    status varchar(20) NOT NULL,
    reason varchar(1000) NOT NULL,
    approved_by_user_id uuid,
    approved_at timestamptz,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    created_by_user_id uuid,
    modified_by_user_id uuid,
    deleted_at timestamptz,
    deleted_by_user_id uuid,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT uk_module_offering_policy UNIQUE (academic_period_id,curriculum_module_id),
    CONSTRAINT ck_module_offering_policy_capacity CHECK (capacity_limit IS NULL OR capacity_limit > 0),
    CONSTRAINT ck_module_offering_policy_status CHECK (status IN ('DRAFT','ACTIVE','RETIRED')),
    CONSTRAINT ck_module_offering_policy_approval CHECK (
      (status='DRAFT' AND approved_by_user_id IS NULL AND approved_at IS NULL)
      OR (status IN ('ACTIVE','RETIRED') AND approved_by_user_id IS NOT NULL AND approved_at IS NOT NULL)
    )
);
CREATE INDEX idx_module_offering_policies_resolution ON module_offering_policies(academic_period_id,curriculum_module_id,status) WHERE deleted_at IS NULL;
CREATE TABLE module_offering_policies_aud (
 id uuid NOT NULL,rev integer NOT NULL REFERENCES revinfo(rev),revtype smallint,academic_period_id uuid,curriculum_module_id uuid,
 capacity_limit integer,timetable_slots_json jsonb,status varchar(20),reason varchar(1000),approved_by_user_id uuid,approved_at timestamptz,
 created_at timestamptz,updated_at timestamptz,created_by_user_id uuid,modified_by_user_id uuid,deleted_at timestamptz,
 deleted_by_user_id uuid,version bigint,PRIMARY KEY(id,rev));
