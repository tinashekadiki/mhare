-- Author: Tinashe K
-- Validate new approvals. Older batches remain publishable with the evidence originally recorded.
CREATE FUNCTION check_result_batch_submitter_approval() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.approved_by_user_id = NEW.submitted_by_user_id
       AND (NEW.sysadmin_decisions ->> 'approval') IS DISTINCT FROM NEW.approved_by_user_id::text THEN
        RAISE EXCEPTION 'The result batch submitter requires a Sysadmin override to approve.'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER check_inserted_result_batch_approval
    BEFORE INSERT ON result_batches FOR EACH ROW
    WHEN (NEW.approved_by_user_id IS NOT NULL)
    EXECUTE FUNCTION check_result_batch_submitter_approval();

CREATE TRIGGER check_changed_result_batch_approval
    BEFORE UPDATE ON result_batches FOR EACH ROW
    WHEN (NEW.approved_by_user_id IS DISTINCT FROM OLD.approved_by_user_id
          OR NEW.submitted_by_user_id IS DISTINCT FROM OLD.submitted_by_user_id
          OR NEW.sysadmin_decisions IS DISTINCT FROM OLD.sysadmin_decisions)
    EXECUTE FUNCTION check_result_batch_submitter_approval();
