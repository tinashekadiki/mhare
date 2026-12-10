-- Author: Tinashe K
ALTER TABLE applicant_referee_invitations
    ADD COLUMN review_decision varchar(12),
    ADD COLUMN reviewed_at timestamptz,
    ADD COLUMN reviewed_by_user_id uuid,
    ADD COLUMN review_note varchar(1000),
    ADD CONSTRAINT ck_invitation_review CHECK (
        (review_decision IS NULL AND reviewed_at IS NULL AND reviewed_by_user_id IS NULL AND review_note IS NULL)
        OR (review_decision IS NOT NULL AND review_decision IN ('VERIFIED', 'REJECTED')
            AND status = 'SUBMITTED' AND reviewed_at IS NOT NULL AND reviewed_by_user_id IS NOT NULL
            AND (review_decision <> 'REJECTED' OR (review_note IS NOT NULL AND length(trim(review_note)) > 0))));
ALTER TABLE applicant_referee_invitations_aud
    ADD COLUMN review_decision varchar(12),
    ADD COLUMN reviewed_at timestamptz,
    ADD COLUMN reviewed_by_user_id uuid,
    ADD COLUMN review_note varchar(1000);
