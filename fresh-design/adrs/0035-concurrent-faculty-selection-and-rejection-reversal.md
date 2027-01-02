# ADR-0035 Concurrent faculty selection and rejection reversal

Author: Tinashe K

Editors: Tinashe D

Status: Accepted. Amends [ADR-0032](0032-faculty-selection.md) and [ADR-0034](0034-admissions-programme-assignment.md).

## Context

ADR-0032 reviews applicant preferences one at a time, in rank order. ADR-0034 made an Admissions assignment the application's only open route, so every other undecided choice was closed. Admissions needs three things the current rules do not allow:

- The applicant's other programmes stay pending when Admissions assigns a programme.
- The person recording a recommendation or decision chooses which programme it applies to.
- A programme that was rejected can be offered after all. Today a rejection is final.

## Decision

1. **All undecided programmes are reviewed at once.** When verification and payment clear, faculty selection opens for every undecided programme on the application. Preference rank is shown as advisory information. It no longer gates which programme can be recommended or decided.
2. **Scope follows the programme.** A faculty member sees a case while one of its programmes is open for review in their academic units. They can recommend only for those programmes. The case shows the other faculties' programmes, greyed out. Central Admissions staff can act on any open programme. An approved role may grant `ADMISSIONS_DECISION_MAKE` at institution or academic-unit scope. A unit grant permits a decision or return only for a pending recommendation on a programme whose saved academic path contains that unit. Recommendation permission alone never grants decision rights.
3. **Recommendation and decision name the programme.** The recommendation and final decision dialogs list the open programmes. The user picks the programme the recommendation or decision applies to.
4. **Assignment keeps other programmes open.** This amends ADR-0034 points 3, 4 and 6. An Admissions assignment no longer supersedes the undecided choices or cancels their reviews. The assigned programme joins faculty selection alongside them, as soon as the application is verified and paid.
5. **An admission closes the rest.** Admitting one programme closes every other undecided programme as `REJECTED`, with the reason "Closed because <code> was admitted.". It also cancels their open reviews. Rejecting one programme rejects the application only when no other programme remains open.
6. **A rejection can be reversed.** Staff holding `ADMISSIONS_DECISION_REVERSE` (critical risk) can reopen a rejected programme in one audited step with a required reason of 10 to 1,000 characters. The request is refused once any offer exists. It is also refused unless the application is in `UNDER_ACADEMIC_REVIEW` or `REJECTED` and has cleared verification and payment.
   - The rejection decision and the completed review are soft-deleted, so they stay in history and in the Envers audit trail.
   - The programme returns to `UNDER_ACADEMIC_REVIEW` with a fresh review, for a new recommendation and final decision.
   - A finally rejected application returns to `UNDER_ACADEMIC_REVIEW`.
   - Each reversal stores a `programme_reassignment_events` row with outcome `REJECTION_REVERSED`. The row records the reason, the reversed decision and the application status before the reversal.

## Consequences

- Migration `V42` changes the reviews and decisions tables. One active review per programme and one active decision per programme are now partial unique indexes, which apply only while `deleted_at IS NULL`. This lets a reversed programme carry a new review and decision.
- `V42` also updates the choice governance trigger:
  - It drops the preference-rank condition.
  - It allows an assignment while other programmes are open, but not once a programme is admitted, offered or converted.
  - It allows `REJECTED` → `UNDER_ACADEMIC_REVIEW` only when no active decision remains for the programme.
- `WorkItemCase.programmeReviews` carries each programme's review, latest recommendation, scope and allowed actions. The portal uses it for the programme pickers and the greyed-out rows.
- Several faculties may now work on one applicant at the same time. The first admission decides the outcome, and the other programmes close.

## Revision history

| Version | Date       | Changed by | Changes           |
| ------- | ---------- | ---------- | ----------------- |
| 1.0     | 2027-01-01 | Tinashe D  | Initial decision. |
