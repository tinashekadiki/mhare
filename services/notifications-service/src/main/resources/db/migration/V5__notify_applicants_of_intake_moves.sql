-- Author: Tinashe K
INSERT INTO notification_templates
  (id,code,template_version,name,event_type,channel,category,locale,subject_template,body_template,status,
   prepared_by_user_id,approved_by_user_id,approved_at,approval_reason,created_at,updated_at,version)
SELECT gen_random_uuid(),'APPLICATION_INTAKE_MOVED_' || channel,1,'Application intake move',
       'APPLICATION_INTAKE_MOVED',channel,'TRANSACTIONAL','en-ZW','Application {{applicationNumber}} moved to {{intake}}',
       'Dear {{firstName}}, Admissions moved application {{applicationNumber}} to {{intake}}. Open your existing application, select your programme preferences and submit your declaration. Any new offer requires your response.',
       'ACTIVE',prepared_by_user_id,approved_by_user_id,now(),'Initial intake move notification',now(),now(),0
FROM notification_templates WHERE code IN ('STUDENT_CONVERSION_EMAIL','STUDENT_CONVERSION_IN_APP') AND template_version=1;
