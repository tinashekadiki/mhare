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
      (0, 'CAMPAIGN', 'demo-registration-2027',
       '2027 registration',
       'Registration requirements and key dates for new and returning students',
       'Check the dates in your offer letter or academic calendar before registering. Sign in to the student portal to check your programme, select the modules for your semester and confirm your registration status.',
       'Registration guidance', 'https://www.uz.ac.zw/index.php/current-students/student-records/registration'),
      (1, 'NOTICE', 'demo-registration',
       'Registration guidance for new and returning students',
       'Check your student record before choosing modules.',
       'New students should have their student number and offer details available. Returning students should check the academic period and any outstanding requirements. After submitting your choices, confirm that every selected module appears on your registration record.',
       'Open student portal', '/mhare/student#sign-in'),
      (2, 'NOTICE', 'demo-application-documents',
       'How to submit outstanding documents for your application',
       'Resume your existing application to check which documents are outstanding.',
       'Choose Continue Application and open the application you previously submitted. Review the document request and upload a clear copy in the requested format. Check the status again after submitting the replacement.',
       'Continue application', '/mhare/applicant'),
      (3, 'NOTICE', 'demo-accommodation',
       'Accommodation applications and residence allocation procedures',
       'Find out about university residences and the application process.',
       'Check the current accommodation instructions before making travel arrangements. Keep your student number available when contacting Residential Services and confirm your allocation before moving in.',
       'Student Residential Services', 'https://www.uz.ac.zw/index.php/current-students/student-affairs/student-residential-services'),
      (4, 'NOTICE', 'demo-examinations',
       'Examination timetables and instructions for candidates',
       'Check your examination date, venue and reporting time.',
       'Compare the module codes on your timetable with your registered modules. Report any missing entry or timetable clash to your faculty before the examination. Review the instructions on identification and permitted materials.',
       'Examination instructions', 'https://www.uz.ac.zw/index.php/current-students/student-records/examinations'),
      (5, 'NOTICE', 'demo-orientation',
       'Orientation sessions for first-year students',
       'Prepare for your first visit to campus.',
       'Check your faculty welcome notice for meeting points and session times. Bring your admission details and make sure you can access your student account before the registration session.',
       'Open student portal', '/mhare/student#sign-in'),
      (6, 'NEWS', 'demo-campus-welcome',
       'University of Zimbabwe welcomes new students to campus',
       'First-year students meet their faculty teams and explore the campus.',
       'Student mentors demonstrate how to check registration, find teaching venues and follow university notices. New students can revisit the registration guidance as they prepare their first module selection.',
       'Registration guidance', 'https://www.uz.ac.zw/index.php/current-students/student-records/registration'),
      (7, 'NEWS', 'demo-digital-learning',
       'Students gain access to new digital learning resources',
       'Students explore online materials for independent study.',
       'A practical induction introduces online resources for study and revision. Students practise locating materials for their modules and organising their reading before the next class.',
       'Online resources', 'https://www.uz.ac.zw/index.php/current-students/undergraduates/online-services-and-resources'),
      (8, 'NEWS', 'demo-innovation',
       'UZ students showcase new prototypes at the innovation hub',
       'Project teams demonstrate their work to fellow students.',
       'A demonstration session takes students from their first sketches to working prototypes. Visitors ask how the designs were tested and suggest improvements for the next round of development.',
       'University news', 'https://www.uz.ac.zw/index.php/news/uz-main-news'),
      (9, 'NEWS', 'demo-mentors',
       'Student mentors lead campus tours for new arrivals',
       'New students explore teaching venues with their peers.',
       'Small groups walk the routes between faculty offices, lecture rooms and student services. Mentors share tips for reading a timetable and planning the first week on campus.',
       'Open student portal', '/mhare/student#sign-in'),
      (10, 'NEWS', 'demo-projects',
       'Engineering students present their final projects',
       'Final-year teams explain their design choices and testing methods.',
       'Students compare early designs with completed prototypes and discuss the changes prompted by their tests. The presentations close with questions from other students and supervisors.',
       'University news', 'https://www.uz.ac.zw/index.php/news/uz-main-news'),
      (11, 'NEWS', 'demo-study-spaces',
       'New group study spaces open on campus',
       'Students try out new spaces for collaborative study.',
       'Study groups use the space for peer review, group assignments and presentations. Students can also use the online study resources to prepare materials ahead of their meetings.',
       'Online resources', 'https://www.uz.ac.zw/index.php/current-students/undergraduates/online-services-and-resources')
    ) AS samples(position, kind, slug, title, summary, body, label, url)
  LOOP
    INSERT INTO communication_items (id, kind, slug, created_at, updated_at, created_by_user_id, modified_by_user_id)
    VALUES (gen_random_uuid(), sample.kind, sample.slug, now(), now(), fixture_author, fixture_checker)
    ON CONFLICT DO NOTHING RETURNING id INTO new_item_id;
    IF NOT FOUND THEN CONTINUE; END IF;

    INSERT INTO communication_item_versions (
      id, item_id, version_number, title, summary, structured_content, workflow_status,
      authored_by_user_id, submitted_by_user_id, submitted_at, decided_by_user_id, decided_at,
      decision_reason, created_at, updated_at, created_by_user_id, modified_by_user_id)
    VALUES (gen_random_uuid(), new_item_id, 1, sample.title, sample.summary,
      jsonb_build_array(jsonb_build_object('type','PARAGRAPH','text',sample.body),
        jsonb_build_object('type','LINKS','links',jsonb_build_array(jsonb_build_object('label',sample.label,'url',sample.url))),
        jsonb_build_object('type','CALLOUT','text','Demonstration content for eMhare TEST.')),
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
      now() - sample.position * interval '1 second', sample.kind = 'CAMPAIGN', 1000 + sample.position,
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
