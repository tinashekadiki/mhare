-- Author: Tinashe K
INSERT INTO notification_templates
  (id,code,template_version,name,event_type,channel,category,locale,subject_template,body_template,status,
   prepared_by_user_id,approved_by_user_id,approved_at,approval_reason,created_at,updated_at,version)
SELECT gen_random_uuid(),'ADMISSION_CORRECTION_RECONCILED_' || channel,1,'Admissions decision correction',
       'ADMISSION_CORRECTION_RECONCILED',channel,'TRANSACTIONAL','en-ZW','Application {{applicationNumber}} review completed',
       'Dear {{firstName}}, Registry and Finance have completed their review of application {{applicationNumber}}. Your student number is retained. Contact Admissions for the recorded outcome.',
       'ACTIVE',prepared_by_user_id,approved_by_user_id,now(),'Initial admissions correction notification',now(),now(),0
FROM notification_templates WHERE code IN ('STUDENT_CONVERSION_EMAIL','STUDENT_CONVERSION_IN_APP') AND template_version=1;
