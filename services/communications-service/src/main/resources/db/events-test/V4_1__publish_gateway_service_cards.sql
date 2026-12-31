-- Author: Tinashe K
-- Synthetic TEST publications. The import actors are fixture identifiers, never staff accounts.
DO $$
DECLARE
  fixture_author constant uuid := '5fd94e90-444a-4f19-96e4-19c82ebf4501';
  fixture_checker constant uuid := '5fd94e90-444a-4f19-96e4-19c82ebf4502';
  import_reason constant text := 'TEST demo content import. No institutional approval implied.';
  audit_revision integer;
  sample record;
  new_item_id uuid;
  new_version_id uuid;
  new_publication_id uuid;
  new_event_id uuid;
BEGIN
  INSERT INTO revinfo (revtstmp, actor_user_id, service_name, reason)
  VALUES ((extract(epoch FROM now()) * 1000)::bigint, fixture_checker, 'communications-service', import_reason)
  RETURNING rev INTO audit_revision;

  FOR sample IN
    SELECT * FROM (VALUES
      (0, 'demo-service-registration', 'Registration',
       'Find the registration requirements and steps for the new academic year at UZ.',
       'student-laptop', 'navy', 'REGISTER', 'at UZ',
       'https://www.uz.ac.zw/index.php/current-students/student-records/registration'),
      (1, 'demo-service-examinations', 'Examinations',
       'View your examination timetable and check what to bring on the day of your exam.',
       'library-learning', 'ribbon', 'Examinations', '',
       'https://www.uz.ac.zw/index.php/current-students/student-records/examinations'),
      (2, 'demo-service-applications', 'Applications',
       'Explore available programmes and find out how to apply to the University of Zimbabwe.',
       'research-innovation', 'gold', 'APPLY', 'to UZ', '/mhare/applicant'),
      (3, 'demo-service-graduation', 'Graduation',
       'Check graduation requirements, ceremony arrangements and how to collect your certificate.',
       'student-community', 'ribbon', 'Graduation', '',
       'https://www.uz.ac.zw/index.php/current-students/student-records/graduations')
    ) AS samples(position, slug, title, summary, image, style, label, caption, url)
  LOOP
    INSERT INTO communication_items (id, kind, slug, created_at, updated_at, created_by_user_id, modified_by_user_id)
    VALUES (gen_random_uuid(), 'SERVICE_CARD', sample.slug, now(), now(), fixture_author, fixture_checker)
    ON CONFLICT DO NOTHING RETURNING id INTO new_item_id;
    IF NOT FOUND THEN CONTINUE; END IF;

    INSERT INTO communication_item_versions (
      id, item_id, version_number, title, summary, external_url, structured_content, workflow_status,
      authored_by_user_id, submitted_by_user_id, submitted_at, decided_by_user_id, decided_at,
      decision_reason, created_at, updated_at, created_by_user_id, modified_by_user_id)
    VALUES (gen_random_uuid(), new_item_id, 1, sample.title, sample.summary, sample.url,
      jsonb_build_array(jsonb_build_object('type', 'SERVICE_CARD', 'image', sample.image,
        'style', sample.style, 'label', sample.label, 'caption', sample.caption)),
      'APPROVED', fixture_author, fixture_author, now(), fixture_checker, now(),
      import_reason, now(), now(), fixture_author, fixture_checker)
    RETURNING id INTO new_version_id;

    INSERT INTO communication_workflow_events (
      id, item_id, version_id, event_type, to_status, actor_user_id, reason, occurred_at,
      created_at, updated_at, created_by_user_id, modified_by_user_id)
    VALUES (gen_random_uuid(), new_item_id, new_version_id, 'TEST_IMPORT', 'APPROVED', fixture_checker,
      import_reason, now(), now(), now(), fixture_checker, fixture_checker)
    RETURNING id INTO new_event_id;

    INSERT INTO communication_publications (
      id, item_id, version_id, status, publish_from, featured, display_order,
      created_at, updated_at, created_by_user_id, modified_by_user_id)
    VALUES (gen_random_uuid(), new_item_id, new_version_id, 'LIVE',
      now() - sample.position * interval '1 second', false, 1000 + sample.position,
      now(), now(), fixture_checker, fixture_checker)
    RETURNING id INTO new_publication_id;

    INSERT INTO communication_items_aud SELECT i.*, audit_revision, 0 FROM communication_items i WHERE id = new_item_id;
    INSERT INTO communication_publications_aud SELECT p.*, audit_revision, 0 FROM communication_publications p WHERE id = new_publication_id;
    INSERT INTO communication_workflow_events_aud SELECT e.*, audit_revision, 0 FROM communication_workflow_events e WHERE id = new_event_id;
    -- V3 appended sysadmin_decisions after the Envers columns.
    INSERT INTO communication_item_versions_aud
    SELECT (jsonb_populate_record(NULL::communication_item_versions_aud,
      to_jsonb(v) || jsonb_build_object('rev', audit_revision, 'revtype', 0))).*
    FROM communication_item_versions v WHERE id = new_version_id;
  END LOOP;
END $$;
