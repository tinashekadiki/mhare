# ADR-0019: Automatic registration completion

Author: Tinashe K

Status: Accepted
Date: 2026-08-31

## Decision

At the product owner's request, FR-REG-005's separate academic and Registry approval steps are superseded. A student completes registration by reviewing their Module selection and accepting the final declaration. Successful completion automatically produces `CONFIRMED`, the existing authoritative registration state used by Finance, Assessment/Results, and Exams.

Draft creation is not completion. Completion revalidates student/enrolment eligibility and the current approved curriculum catalogue, including the open academic period, compulsory Modules, and selected Module snapshots. Missing or unavailable validation fails closed. Finance continues to own billing after confirmation; this change does not introduce a payment prerequisite or change currency/rating rules.

The state transition, actor/reason history, confirmation event, and notification outbox writes share one transaction. Optimistic locking prevents concurrent completion, and a retry of an automatically confirmed registration returns the saved result without publishing again.

## Compatibility and audit

- A forward-only Student Records migration adds `automatically_confirmed` to the entity and its Envers table. Historical records are not approved by migration.
- Automatic completion records the completing user in `confirmed_by_user_id` and history, sets `automatically_confirmed`, and does not invent academic-approval evidence. Existing academic approval evidence is preserved when completing an older pending session.
- Existing `SUBMITTED` and `ACADEMIC_APPROVED` sessions may be completed explicitly through the same validations. Rejected and cancelled sessions cannot be completed.
- `/complete` is the completion command; existing `/submit` URLs remain compatible aliases. Authorised Registry staff may assist completion with the same validations. The old academic-approve and confirm commands return HTTP 410 and cannot bypass completion checks.
- Historical statuses remain readable. Both portals show completion instead of a staff-approval queue. Rejection remains available only for legacy pending sessions.

## Verification

Regression coverage must include ownership and role checks, declaration validation, stale versions, unavailable/changed curriculum, inactive records, legacy pending completion, retry safety, and atomic outbox persistence. Preserve the existing confirmed-registration event contract and downstream consumer tests.
