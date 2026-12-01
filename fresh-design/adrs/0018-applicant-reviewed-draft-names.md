# ADR-0018: Applicant-Reviewed Draft Names

Author: Tinashe K

Date: 2026-08-30

Status: Accepted

## Context

The applicant journey required a staff correction request before an applicant could use the name on their identity document. The product owner requested a direct action to use document information and allow amendments.

## Decision

- This supersedes ADR-0017's restriction on applicant editing of application names, but preserves Core ownership of the login identity.
- A draft applicant can copy document names into the application form, amend them, and save through the existing profile workflow. Copying is explicit; OCR never silently replaces a name.
- Saving updates the Admissions applicant profile and the current application's name snapshot, with existing ownership, draft-state, validation, optimistic locking and Envers audit controls.
- Each application displays its own name snapshot. Editing a draft or creating another application does not rewrite historical application names.
- Account and Keycloak names remain unchanged. Existing staff-governed account correction records and APIs remain available; the applicant draft action does not approve those requests.
- Original uploaded documents and OCR extraction evidence remain unchanged.

## Consequences

Applicants can correct reading errors without waiting for staff approval. Application names remain applicant declarations subject to normal evidence verification, not verified account identity.
