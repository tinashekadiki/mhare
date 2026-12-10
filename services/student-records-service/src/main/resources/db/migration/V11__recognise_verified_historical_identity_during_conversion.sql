-- Author: Tinashe K
CREATE OR REPLACE FUNCTION public.enforce_student_conversion_request_integrity() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
 IF NOT EXISTS (
   SELECT 1
     FROM students student
     JOIN student_programme_enrolments enrolment ON enrolment.student_id=student.id
    WHERE student.id=NEW.student_id AND enrolment.id=NEW.programme_enrolment_id AND enrolment.source_offer_id=NEW.source_offer_id
      AND (student.source_offer_id=NEW.source_offer_id OR EXISTS (
        SELECT 1 FROM returning_student_reviews review
         WHERE review.offer_id=NEW.source_offer_id AND review.matched_student_number=student.student_number
           AND review.verified_by IS NOT NULL AND review.verified_at IS NOT NULL AND review.deleted_at IS NULL
           AND review.accepted_offer->>'applicantUserId'=student.user_id::text
           AND review.accepted_offer->>'applicationId'=NEW.source_application_id::text
      ))
 ) THEN
   RAISE EXCEPTION 'Student conversion source offer, student, and programme enrolment must agree';
 END IF;
 RETURN NEW;
END;
$$;
