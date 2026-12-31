-- Author: Tinashe K
-- Keep the issued version available for historical requests. Leave local versions and drafts alone.
WITH correspondence(event_type, subject, body) AS (
  VALUES
  ('OFFER_DISPATCHED', 'Offer of admission',
   E'Dear {{firstName}},\n\nWe are pleased to offer you a place in {{programmeName}}.\n\nOpen Admission offers in the applicant portal to review offer {{offerNumber}} and its conditions. Please accept or decline by {{acceptanceDeadline}}.'),
  ('ADMISSION_OFFER_PUBLISHED', 'Your offer of admission',
   E'Dear {{applicantName}},\n\nWe are pleased to offer you a place in {{programmeName}}.\n\nOpen Admission offers in the applicant portal to review offer {{offerNumber}} and its conditions. Please accept or decline by {{acceptanceDeadline}}.')
), previous AS (
  UPDATE notification_templates t
     SET status='RETIRED', updated_at=now(), modified_by_user_id=t.approved_by_user_id, version=t.version+1
    FROM correspondence c
   WHERE t.event_type=c.event_type AND t.code=c.event_type || '_' || t.channel
     AND t.channel IN ('EMAIL','IN_APP') AND t.locale='en-ZW' AND t.category='TRANSACTIONAL'
     AND t.template_version=3 AND t.version=0 AND t.status='ACTIVE' AND t.deleted_at IS NULL
     AND t.prepared_by_user_id='00000000-0000-0000-0000-000000000001'
     AND t.approved_by_user_id='00000000-0000-0000-0000-000000000002'
     AND NOT EXISTS (SELECT 1 FROM notification_templates other
                     WHERE lower(other.code)=lower(t.code) AND other.template_version>3)
  RETURNING t.*
)
INSERT INTO notification_templates
  (id,code,template_version,name,event_type,channel,category,locale,subject_template,body_template,status,
   prepared_by_user_id,approved_by_user_id,approved_at,approval_reason,created_at,updated_at,
   created_by_user_id,modified_by_user_id,version)
SELECT gen_random_uuid(),p.code,4,p.name,p.event_type,p.channel,p.category,p.locale,c.subject,c.body,
       'ACTIVE',p.prepared_by_user_id,p.approved_by_user_id,now(),
       'Notify applicants of their offer without a letter attachment.',
       now(),now(),p.prepared_by_user_id,p.approved_by_user_id,0
FROM previous p JOIN correspondence c USING (event_type);
