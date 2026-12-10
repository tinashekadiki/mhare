-- Author: Tinashe K
ALTER TABLE application_types ADD COLUMN research_only boolean NOT NULL DEFAULT false;
ALTER TABLE application_types_aud ADD COLUMN research_only boolean;
ALTER TABLE applications ADD COLUMN research_case boolean NOT NULL DEFAULT false;
ALTER TABLE applications_aud ADD COLUMN research_case boolean;
