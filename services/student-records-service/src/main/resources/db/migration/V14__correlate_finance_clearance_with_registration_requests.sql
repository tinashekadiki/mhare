-- Author: Tinashe K
-- Legacy projections lack correlation evidence. A new request must receive its own response.
ALTER TABLE student_financial_clearance_projections ADD COLUMN request_event_id uuid;
ALTER TABLE student_financial_clearance_projections_aud ADD COLUMN request_event_id uuid;

CREATE UNIQUE INDEX uq_student_financial_clearance_request
    ON student_financial_clearance_projections (request_event_id)
    WHERE request_event_id IS NOT NULL AND deleted_at IS NULL;
