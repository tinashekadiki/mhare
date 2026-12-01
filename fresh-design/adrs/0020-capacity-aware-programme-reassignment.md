# ADR-0020: Capacity-aware programme reassignment after rejection

Author: Tinashe K

## Status

Accepted

## Context

ADR-0014 processes an applicant's programme choices sequentially and opens the next eligible choice only after Admissions approves a rejection. It deliberately kept admission quotas outside the decision path. That policy leaves an application terminally rejected when its recorded lower choices are exhausted, even where the applicant qualifies for another programme with available capacity. It also allows a lower choice to be opened without proving that it still has capacity.

The institution requires a deterministic, auditable reassignment search before terminal rejection. Academic-unit recommendations remain advisory: they must not reject a choice or move an application by themselves. Admissions approval of the rejection remains the state-changing decision.

## Decision

After Admissions approves a `REJECT` decision, Admissions performs one transactionally governed reassignment search:

1. The rejected choice is retained and marked `REJECTED` with its recommendation and final decision evidence.
2. The system considers the applicant's lower-ranked choices in ascending preference order. A choice is selected only when its persisted eligibility is `ELIGIBLE` or `CONDITIONALLY_ELIGIBLE` and its programme has available `GENERAL` capacity for the intake.
3. If no lower choice qualifies, the system considers active programmes in the intake that are not already recorded on the application. A candidate must have an applicable approved requirement set, satisfy every automatically evaluable requirement, have no advanced rule requiring human resolution, and have available `GENERAL` capacity.
4. Institution-wide candidates are ordered first by academic proximity to the rejected programme, using shortest hierarchy distance from the owning academic unit. This puts the current owning unit first, then sibling and nearby academic units, and finally the rest of the institution. Within equal proximity, the programme with the higher `minimum_total_points` requirement comes first; programme code is the stable final tie-breaker.
5. The selected institution-wide candidate is appended as an `ADMISSIONS_REASSIGNMENT` programme choice. It does not rewrite the applicant's submitted preferences and is exempt from the intake's applicant-choice maximum. Its catalogue snapshot and eligibility evidence are persisted before an academic review is opened.
6. An open academic review reserves capacity for reassignment purposes. Capacity occupancy comprises choices in `UNDER_ACADEMIC_REVIEW`, `ADMITTED`, `OFFERED`, or `CONVERTED`. The intake's `GENERAL` quota is locked while occupancy is checked and the next review is opened, preventing concurrent reassignments from taking the same last place.
7. A missing `GENERAL` quota is not treated as unlimited capacity. That programme is unavailable for automatic reassignment. Category quotas and `reserved_capacity` remain planning data and do not alter this general routing calculation.
8. If neither search produces a candidate, the application is rejected. Every search stores an audited reassignment event identifying the rejected choice, selected choice where present, outcome, actor, time, and machine-readable capacity, eligibility, ordering, and exhaustion evidence.

This decision supersedes ADR-0014 and FR-ADM-021 only to the extent that the `GENERAL` intake-programme quota is read as a reassignment routing and reservation constraint. Quotas still do not change eligibility outcomes, academic recommendations, or the merits of an Admissions admission decision.

## Consequences

- Applicant preference remains authoritative before institution-wide alternatives are considered.
- Academic Unit Staff cannot move or repeatedly act on a recommended case; only Admissions approval triggers routing.
- Automatic alternatives are explainable and reproducible from snapshotted programme, requirement, hierarchy, capacity, and occupancy evidence.
- Programmes without an explicit `GENERAL` capacity cannot silently receive automatic reassignments.
- The programme-choice source and reassignment event require a forward-only Admissions migration and Envers audit columns/tables.
- Eligibility rules containing advanced expressions remain human-governed and are not guessed during automatic institution-wide matching.

## Verification

- Domain and service tests cover lower-choice precedence, capacity exhaustion, institution-wide eligibility, hierarchy distance, points ordering, deterministic ties, and terminal rejection.
- PostgreSQL tests cover the forward migration, quota locking, capacity occupancy, persisted reassignment evidence, and concurrent last-place protection.
- HTTP and Playwright tests cover the final Admissions decision, refreshed case history, next Academic Unit Staff task, and terminal rejection state.
