-- Author: Tinashe K
-- Replace only unchanged, active baseline versions. Preserve staff revisions, drafts and historical requests.
WITH wording(event_type, subject, message, guidance, instruction) AS (
  VALUES
  ('APPLICATION_SUBMITTED', 'Application {{applicationNumber}} received',
   'Dear {{firstName}}, we received your application {{applicationNumber}}.',
   'What to expect', 'Check My applications in the applicant portal for updates. If a fee is outstanding, complete payment so Admissions can review your application.'),
  ('MISSING_DOCUMENTS', 'Documents needed for {{applicationNumber}}',
   E'Dear {{firstName}}, please update the following documents for application {{applicationNumber}}.\n\n{{documentList}}',
   'What to do next', 'Open My applications in the applicant portal, select your application and upload a clear copy of each requested document. Check the portal for the review outcome.'),
  ('PAYMENT_CONFIRMED', 'Payment confirmed for {{applicationNumber}}',
   'Dear {{firstName}}, we confirmed payment {{paymentReference}} for application {{applicationNumber}}.',
   'What to expect', 'Keep the payment reference for your records. You do not need to pay this fee again. Check My applications in the applicant portal for any outstanding steps.'),
  ('VERIFICATION_DECISION', 'Verification update for {{applicationNumber}}',
   E'Dear {{firstName}}, Admissions updated the verification status of application {{applicationNumber}}.\n\nCurrent status — {{decision}}',
   'What to do next', 'Open My applications in the applicant portal and check the review notes. Complete any requested corrections. If nothing is outstanding, wait for the next update.'),
  ('OFFER_DISPATCHED', 'Admission offer {{offerNumber}}',
   'Dear {{firstName}}, Admissions issued offer {{offerNumber}} for {{programmeName}}.',
   'What to do next', 'Check Admission offers in the applicant portal. Once your letter is available, read the conditions and accept or decline by {{acceptanceDeadline}}.'),
  ('ADMISSION_OFFER_PUBLISHED', 'Your admission offer {{offerNumber}} is ready',
   E'Dear {{applicantName}},\n\nThe University of Zimbabwe has offered you a place in {{programmeName}}. Your official offer letter is attached.',
   'What to do next', 'Read the offer letter and its conditions. Sign in to the applicant portal, open Admission offers and accept or decline offer {{offerNumber}} by {{acceptanceDeadline}}.'),
  ('OFFER_RESPONSE', 'Response recorded for offer {{offerNumber}}',
   'Dear {{firstName}}, we recorded your response to offer {{offerNumber}} as {{response}}.',
   'What to expect', 'You do not need to respond again. Check Admission offers in the applicant portal for updates. If the recorded response is incorrect, contact Admissions with your offer number.'),
  ('STUDENT_CONVERSION', 'Your student number is {{studentNumber}}',
   'Dear {{firstName}}, we created your student record for {{programmeName}}. Your student number is {{studentNumber}}.',
   'What to do next', 'Keep your student number for future enquiries. Sign in to the student portal and check your registration requirements.'),
  ('REGISTRATION_ACTION', 'Registration action needed for {{studentNumber}}',
   'Dear {{firstName}}, your registration for student number {{studentNumber}} needs attention.',
   'What to do next', E'{{requiredAction}}\n\nCheck your registration status in the student portal once you have completed this step.'),
  ('WORKFLOW_TASK', 'Task {{taskReference}} needs your attention',
   E'{{taskTitle}}\n\nTask reference — {{taskReference}}',
   'What to do next', 'Sign in to the staff portal, review the task and complete the required action by {{dueAt}}.'),
  ('REFEREE_REFERENCE_REQUEST', 'Reference requested for {{applicantName}}',
   'Dear {{refereeName}}, {{applicantName}} has named you as a referee for their {{applicationTypeName}} application {{applicationNumber}}.',
   'What to do next', E'Use your private link to submit a confidential reference by {{expiresAt}}. Please keep this link private. If you do not recognise the applicant, contact Admissions before continuing.\n\n{{responseUrl}}'),
  ('APPLICATION_WITHDRAWN', 'Application {{applicationNumber}} withdrawn',
   'Dear {{firstName}}, Admissions recorded the withdrawal of application {{applicationNumber}}.',
   'What to expect', 'No further action is required if this is correct. If you need a review, contact Admissions and quote your application number.'),
  ('ADMISSION_DECISION_CORRECTED', 'Review application {{applicationNumber}} again',
   'Dear {{firstName}}, Admissions corrected a decision and reopened application {{applicationNumber}}.',
   'What to do next', 'Open your existing application in the applicant portal, check your details and submit the declaration again. If you receive a replacement offer, respond to it separately.'),
  ('APPLICATION_INTAKE_MOVED', 'Application {{applicationNumber}} moved to {{intake}}',
   'Dear {{firstName}}, Admissions moved application {{applicationNumber}} to the {{intake}} intake.',
   'What to do next', 'Open your existing application in the applicant portal, select your programme preferences and submit the declaration. If you receive a new offer, respond to it separately.'),
  ('ADMISSION_CORRECTION_RECONCILED', 'Review complete for {{applicationNumber}}',
   'Dear {{firstName}}, Registry and Finance completed their review of application {{applicationNumber}}. Your student number stays the same.',
   'What to do next', 'Contact Admissions and quote your application number to confirm the recorded outcome and any remaining steps.')
), previous AS (
  UPDATE notification_templates t
     SET status='RETIRED', updated_at=now(), modified_by_user_id=t.approved_by_user_id, version=t.version+1
    FROM wording w
   WHERE t.event_type=w.event_type AND t.code=w.event_type || '_' || t.channel
     AND t.channel IN ('EMAIL','IN_APP') AND t.locale='en-ZW' AND t.category='TRANSACTIONAL'
     AND t.template_version=1 AND t.version=0 AND t.status='ACTIVE' AND t.deleted_at IS NULL
     AND t.prepared_by_user_id='00000000-0000-0000-0000-000000000001'
     AND t.approved_by_user_id='00000000-0000-0000-0000-000000000002'
     AND NOT EXISTS (SELECT 1 FROM notification_templates other
                     WHERE lower(other.code)=lower(t.code) AND other.template_version>1)
  RETURNING t.*
)
INSERT INTO notification_templates
  (id,code,template_version,name,event_type,channel,category,locale,subject_template,body_template,status,
   prepared_by_user_id,approved_by_user_id,approved_at,approval_reason,created_at,updated_at,
   created_by_user_id,modified_by_user_id,version)
SELECT gen_random_uuid(),p.code,2,p.name,p.event_type,p.channel,p.category,p.locale,w.subject,
       w.message || E'\n\n' || w.guidance || E'\n' || w.instruction,
       'ACTIVE',p.prepared_by_user_id,p.approved_by_user_id,now(),
       'Baseline notification revision with explicit outcomes and recipient instructions.',
       now(),now(),p.prepared_by_user_id,p.approved_by_user_id,0
FROM previous p JOIN wording w USING (event_type);
