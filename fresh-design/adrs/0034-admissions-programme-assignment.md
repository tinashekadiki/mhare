# ADR-0034 Admissions programme assignment

Author: Tinashe K

Editors: Tinashe D

Status: Accepted. Extends [ADR-0032](0032-faculty-selection.md). Points 3, 4 and 6 are amended by [ADR-0035](0035-concurrent-faculty-selection-and-rejection-reversal.md): an assignment now leaves the other programmes open.

## Context

ADR-0032 routes a verified application through the applicant's preferences in rank order. Only a final rejection opens the next one, and running out of preferences ends selection. Admissions had no governed way to route an applicant to a programme the applicant did not choose, for example after counselling or when every choice was rejected. The only option was to edit choices on a draft.

## Decision

Admissions staff holding `ADMISSIONS_PROGRAMME_ASSIGN` may assign a programme to an application. This is a single, audited step with a required reason.

1. Assignment is allowed from submission until an admission decision: `SUBMITTED`, `PAYMENT_PENDING`, `UNDER_REVIEW`, `INCOMPLETE`, `ELIGIBLE`, `NOT_ELIGIBLE`, `UNDER_ACADEMIC_REVIEW` and `REJECTED`. It is refused once an offer exists or the application is admitted, offered, accepted, declined, withdrawn or converted.
2. The programme must be in the application's programme snapshot (the programmes offered for its intake and route), must not already be on the application, and must satisfy the snapshot's entry-option rules. Eligibility and capacity are not checked. Faculty decides eligibility under ADR-0032.
3. The applicant's submitted preferences are retained. Every undecided choice is closed as `REJECTED` with the reason "Superseded by Admissions programme assignment", and any in-progress academic review is cancelled. A recorded recommendation stays in history but can no longer be decided.
4. The assigned programme is appended as an `ADMISSIONS_REASSIGNMENT` choice at the next rank. It is exempt from the intake's choice maximum and becomes the application's only open route.
5. If the application has already cleared verification and payment, faculty selection opens for the assigned programme at once and the application moves to `UNDER_ACADEMIC_REVIEW`. Otherwise it opens when verification clears.
6. A faculty rejection of the assigned programme ends selection, and Admissions may assign again. An admission follows the normal offer path.
7. Each assignment stores a `programme_reassignment_events` row with outcome `ADMISSIONS_ASSIGNMENT`, identifying the replaced choice, the assigned choice, actor, time, reason and superseded choices.

## Consequences

- A forward-only Admissions migration widens the choice governance trigger and the reassignment outcome check.
- Faculty queues include assigned choices without the preference-rank rule, because the assignment is the Admissions routing decision.
- Maker-checker approval is not required. The permission is separate so it can be granted narrowly.

## Revision history

| Version | Date       | Changed by | Changes                                          |
| ------- | ---------- | ---------- | ------------------------------------------------ |
| 1.0     | 2027-01-01 | Tinashe D  | Initial decision.                                |
| 1.1     | 2027-01-01 | Tinashe D  | Marked points 3, 4 and 6 as amended by ADR-0035. |
