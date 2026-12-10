-- Author: Tinashe K
INSERT INTO notification_templates
  (id,code,template_version,name,event_type,channel,category,locale,subject_template,body_template,status,
   prepared_by_user_id,approved_by_user_id,approved_at,approval_reason,created_at,updated_at,version)
SELECT gen_random_uuid(),'APPLICATION_WITHDRAWN_' || channel,1,'Application withdrawal',
       'APPLICATION_WITHDRAWN',channel,'TRANSACTIONAL','en-ZW','Application {{applicationNumber}} withdrawn',
       'Dear {{firstName}}, Admissions recorded the withdrawal of application {{applicationNumber}}. Contact Admissions if you need the decision reviewed.',
       'ACTIVE',prepared_by_user_id,approved_by_user_id,now(),'Initial application withdrawal notification',now(),now(),0
FROM notification_templates WHERE code IN ('STUDENT_CONVERSION_EMAIL','STUDENT_CONVERSION_IN_APP') AND template_version=1;
