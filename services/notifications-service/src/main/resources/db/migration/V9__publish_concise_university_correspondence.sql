-- Author: Tinashe K
-- Keep the issued version available for historical requests. Leave local versions and drafts alone.
WITH correspondence(event_type, subject, body) AS (
  VALUES
  ('APPLICATION_SUBMITTED', 'Application received',
   E'Dear {{firstName}},\n\nThank you for applying to the University of Zimbabwe. Your application number is {{applicationNumber}}.\n\nCheck My applications for any fees due. If payment is required, Admissions can begin the review once the fee clears or a waiver is approved.'),
  ('MISSING_DOCUMENTS', 'Documents needed for {{applicationNumber}}',
   E'Dear {{firstName}},\n\nPlease provide the following for application {{applicationNumber}}.\n\n{{documentList}}\n\nIn My applications, open your application and upload a clear copy of each document requested.'),
  ('PAYMENT_CONFIRMED', 'Application fee received',
   E'Dear {{firstName}},\n\nWe received your payment for application {{applicationNumber}}. Please keep reference {{paymentReference}} for your records.\n\nYou do not need to pay this fee again. Check My applications for updates.'),
  ('VERIFICATION_DECISION', 'Verification of application {{applicationNumber}}',
   E'Dear {{firstName}},\n\nThe verification status for application {{applicationNumber}} is now {{decision}}.\n\nCheck the review notes in My applications. If Admissions has requested corrections, make them there. Otherwise, no action is needed.'),
  ('OFFER_DISPATCHED', 'Offer of admission',
   E'Dear {{firstName}},\n\nYour offer for {{programmeName}} is recorded under number {{offerNumber}}.\n\nOnce your letter appears under Admission offers, read the conditions and accept or decline by {{acceptanceDeadline}}.'),
  ('ADMISSION_OFFER_PUBLISHED', 'Your offer of admission',
   E'Dear {{applicantName}},\n\nWe are pleased to offer you a place in {{programmeName}}. Your official offer letter is attached.\n\nRead the conditions in the letter, then open Admission offers in the applicant portal and select {{offerNumber}}.\n\nPlease accept or decline by {{acceptanceDeadline}}.'),
  ('OFFER_RESPONSE', 'Response to offer {{offerNumber}}',
   E'Dear {{firstName}},\n\nOur records show offer {{offerNumber}} as {{response}}. You do not need to reply again.\n\nIf this is incorrect, contact Admissions and quote your offer number.'),
  ('STUDENT_CONVERSION', 'Your UZ student number',
   E'Dear {{firstName}},\n\nWelcome to the University of Zimbabwe. Your student number is {{studentNumber}}.\n\nSign in to the student portal to check the registration requirements for {{programmeName}}.'),
  ('REGISTRATION_ACTION', 'Registration for {{studentNumber}}',
   E'Dear {{firstName}},\n\nPlease complete this step to register under student number {{studentNumber}}.\n\n{{requiredAction}}\n\nYou can check your registration status in the student portal.'),
  ('WORKFLOW_TASK', 'Task {{taskReference}}',
   E'{{taskTitle}}\n\nPlease complete task {{taskReference}} in the staff portal by {{dueAt}}.'),
  ('REFEREE_REFERENCE_REQUEST', 'Reference for {{applicantName}}',
   E'Dear {{refereeName}},\n\n{{applicantName}} has named you as a referee for their {{applicationTypeName}} application to the University of Zimbabwe ({{applicationNumber}}).\n\nPlease submit your confidential reference by {{expiresAt}}. Only you should use this link.\n\n{{responseUrl}}'),
  ('APPLICATION_WITHDRAWN', 'Application withdrawn',
   E'Dear {{firstName}},\n\nAdmissions has recorded the withdrawal of application {{applicationNumber}}.\n\nIf you did not request this or would like a review, contact Admissions and quote your application number. Otherwise, no action is needed.'),
  ('ADMISSION_DECISION_CORRECTED', 'Application reopened for correction',
   E'Dear {{firstName}},\n\nAdmissions has corrected a decision on application {{applicationNumber}} and reopened it for you.\n\nPlease check your details and submit the declaration again. If you receive a replacement offer, you will need to respond to it separately.'),
  ('APPLICATION_INTAKE_MOVED', 'Change of intake',
   E'Dear {{firstName}},\n\nAdmissions has moved application {{applicationNumber}} to the {{intake}} intake.\n\nOpen your existing application, choose your programmes and submit the declaration. If you receive a new offer, please respond to it in the applicant portal.'),
  ('ADMISSION_CORRECTION_RECONCILED', 'Admissions review complete',
   E'Dear {{firstName}},\n\nRegistry and Finance have finished reviewing application {{applicationNumber}}. Your student number remains unchanged.\n\nPlease contact Admissions with your application number to confirm the outcome.')
), previous AS (
  UPDATE notification_templates t
     SET status='RETIRED', updated_at=now(), modified_by_user_id=t.approved_by_user_id, version=t.version+1
    FROM correspondence c
   WHERE t.event_type=c.event_type AND t.code=c.event_type || '_' || t.channel
     AND t.channel IN ('EMAIL','IN_APP') AND t.locale='en-ZW' AND t.category='TRANSACTIONAL'
     AND t.template_version=2 AND t.version=0 AND t.status='ACTIVE' AND t.deleted_at IS NULL
     AND t.prepared_by_user_id='00000000-0000-0000-0000-000000000001'
     AND t.approved_by_user_id='00000000-0000-0000-0000-000000000002'
     AND NOT EXISTS (SELECT 1 FROM notification_templates other
                     WHERE lower(other.code)=lower(t.code) AND other.template_version>2)
  RETURNING t.*
)
INSERT INTO notification_templates
  (id,code,template_version,name,event_type,channel,category,locale,subject_template,body_template,status,
   prepared_by_user_id,approved_by_user_id,approved_at,approval_reason,created_at,updated_at,
   created_by_user_id,modified_by_user_id,version)
SELECT gen_random_uuid(),p.code,3,p.name,p.event_type,p.channel,p.category,p.locale,c.subject,c.body,
       'ACTIVE',p.prepared_by_user_id,p.approved_by_user_id,now(),
       'University correspondence revision for applicant, referee, student and staff notifications.',
       now(),now(),p.prepared_by_user_id,p.approved_by_user_id,0
FROM previous p JOIN correspondence c USING (event_type);
