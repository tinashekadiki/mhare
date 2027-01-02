-- Author: Tinashe K
ALTER TABLE student_portal_access_provisioning
    ALTER COLUMN role_assignment_id DROP NOT NULL,
    DROP CONSTRAINT ck_student_portal_access_status,
    ADD CONSTRAINT ck_student_portal_access_status CHECK (
        (status = 'PREPARED' AND role_assignment_id IS NULL)
        OR (status IN ('PROVISIONED', 'REVOKED') AND role_assignment_id IS NOT NULL));

-- Allow the first binding on completion. Preserve immutable identities and historical bindings.
CREATE OR REPLACE FUNCTION public.prevent_student_portal_provisioning_identity_mutation()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF ROW(NEW.conversion_request_id, NEW.student_id, NEW.student_number, NEW.user_id, NEW.provisioned_at)
       IS DISTINCT FROM
       ROW(OLD.conversion_request_id, OLD.student_id, OLD.student_number, OLD.user_id, OLD.provisioned_at)
       OR (OLD.role_assignment_id IS DISTINCT FROM NEW.role_assignment_id
           AND NOT (OLD.status = 'PREPARED' AND NEW.status = 'PROVISIONED')) THEN
        RAISE EXCEPTION 'Student portal provisioning identity is immutable';
    END IF;
    RETURN NEW;
END;
$$;
