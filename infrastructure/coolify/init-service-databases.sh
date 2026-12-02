#!/bin/sh
# Author: Tinashe K
set -eu
psql --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" --set ON_ERROR_STOP=1 \
    --set service_password="$EMHARE_SERVICE_DB_PASSWORD" <<'SQL'
SELECT format('CREATE ROLE emhare_service LOGIN PASSWORD %L', :'service_password') \gexec
SELECT format('CREATE DATABASE %I OWNER emhare_service', 'emhare_' || name)
FROM unnest(ARRAY['core_identity', 'academic_setup', 'admissions', 'finance',
    'student_records', 'assessment_results', 'exams_timetabling', 'accommodation',
    'dining', 'documents_reporting', 'notifications', 'communications']) AS name \gexec
SQL
