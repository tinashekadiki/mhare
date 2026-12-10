-- Author: Tinashe K
INSERT INTO notification_templates
  (id,code,template_version,name,event_type,channel,category,locale,subject_template,body_template,status,
   prepared_by_user_id,approved_by_user_id,approved_at,approval_reason,created_at,updated_at,version)
SELECT gen_random_uuid(),'ADMISSION_DECISION_CORRECTED_' || channel,1,'Admissions decision correction',
       'ADMISSION_DECISION_CORRECTED',channel,'TRANSACTIONAL','en-ZW','Application {{applicationNumber}} reopened for correction',
       'Dear {{firstName}}, Admissions corrected a decision on application {{applicationNumber}}. Open the application, review your details and submit the declaration again. Any replacement offer will require your response.',
       'ACTIVE',prepared_by_user_id,approved_by_user_id,now(),'Initial admissions correction notification',now(),now(),0
FROM notification_templates WHERE code IN ('STUDENT_CONVERSION_EMAIL','STUDENT_CONVERSION_IN_APP') AND template_version=1;
