# Admissions workflow and programme reassignment guide

Author: Tinashe K

## Purpose

This guide covers the operational path from a submitted application to an academic-unit recommendation, an Admissions decision, automatic next-Programme routing, and terminal rejection. It implements ADR-0014 and ADR-0020. Recommendations are advisory; only Admissions changes the applicant's Programme-choice outcome.

## Before processing applications

1. In **Academic Setup -> Academic calendar**, open the intake workspace and confirm that its Programmes, routes, eligibility rules, fees, and dates are current.
2. In **Programme quotas**, capture a `GENERAL` capacity for every Programme that may receive an automatically reassigned applicant. A missing quota means that Programme is unavailable for automatic reassignment; it is not treated as unlimited capacity.
3. Confirm that each Programme has an owning academic unit and an approved requirement set. Institution-wide matching will not guess eligibility where an advanced rule requires human judgement.
4. In **Core and Identity -> Roles and access**, assign the required semantic capabilities. Bind `ADMISSIONS_ACADEMIC_UNIT_RECOMMEND` to the smallest applicable academic-unit scope and use `ADMISSIONS_APPLICATION_REVIEW` for institution-wide Admissions processing.
5. Have a different authorization administrator approve the assignment and check **Effective access** and **Keycloak sync** before relying on it operationally.

Programme quotas constrain only automatic reassignment routing and reservation. They do not change an eligibility result, academic recommendation, or Admissions decision.

## Academic Unit Staff journey

1. Open **Core and Identity -> Workflow Tasks**.
2. Use **My Admissions tasks** to search or page through assigned academic reviews. The queue is server-paginated and contains only work authorized by the user's effective academic-unit scope.
3. Open the application number and review the submitted evidence, eligibility outcome, Programme snapshots, and workflow history.
4. Record exactly one **Recommend admission** or **Recommend rejection** outcome with a substantive reason.
5. After submission, the review leaves the academic queue and the recommendation action is locked. The reviewer cannot act again unless Admissions explicitly selects **Return to reviewer** with a reason.

An academic recommendation does not admit, reject, offer, or reassign the applicant.

## Admissions Staff journey

1. Open **Core and Identity -> Workflow Tasks**.
2. Search or page through submitted applications and recommendations awaiting an Admissions action.
3. Open the application and inspect the academic recommendation and its evidence.
4. Choose one governed action:
   - **Return to reviewer** reopens the same academic review with an actionable reason.
   - **Admit** records the final decision and continues the offer workflow.
   - **Reject and continue to next eligible choice** records the rejection and runs the automatic routing search in the same governed decision path.
5. Refresh the case history and confirm the persisted decision, reassignment event, resulting Programme choice, and new academic-review assignment where one was found.

Admissions may differ from the recommendation, but must record the reason. Academic Unit Staff cannot perform the final decision or routing action.

## How automatic reassignment is chosen

The routing search is deterministic:

1. The current choice remains in history and is marked `REJECTED`.
2. Lower applicant choices are checked in ascending preference order. The first choice that is `ELIGIBLE` or `CONDITIONALLY_ELIGIBLE` and has available `GENERAL` capacity becomes the active choice.
3. If no recorded lower choice qualifies, the service evaluates other active Programmes in the intake that are not already on the application.
4. Institution-wide candidates must have an approved, automatically evaluable requirement set, a qualifying result, and available `GENERAL` capacity.
5. Candidates are ordered by academic proximity: current owning unit, nearest sibling units, then the rest of the institution. Equal-distance candidates are ordered by the higher minimum-points requirement, then Programme code as a stable tie-breaker.
6. The selected alternative is appended as an `ADMISSIONS_REASSIGNMENT` choice. The applicant's original preferences are preserved unchanged.
7. Opening the new academic review reserves a place. Occupancy includes choices under academic review, admitted, offered, or converted, and the quota is locked while the final place is checked.
8. If every search is exhausted, the application becomes terminally rejected.

## Audit and troubleshooting

Use the applicant case history to answer why a route was chosen. Every search records the rejected choice, selected alternative where present, capacity and occupancy evidence, eligibility evidence, ordering, actor, time, and exhaustion reason.

- **Application is absent from an academic queue:** confirm the review is still open, the user's effective capability contains the exact academic-unit UUID, and the recommendation has not already been recorded.
- **Application is absent from Admissions tasks:** confirm it is submitted or awaiting an Admissions-owned step and that the user has `ADMISSIONS_APPLICATION_REVIEW`.
- **Expected lower choice was skipped:** check persisted eligibility and remaining `GENERAL` capacity for that Programme and intake.
- **No institution-wide alternative was found:** check the approved requirement set, advanced-rule status, ownership hierarchy, intake membership, and `GENERAL` quota.
- **The same last place was offered twice:** treat this as an incident. Reassignment locks the quota during occupancy checking; inspect transaction and database logs rather than editing occupancy data.
- **Keycloak role is missing:** inspect **Roles and access -> Keycloak sync**. Application policy remains authoritative; do not grant a broad realm role as a shortcut.

Never delete or rewrite rejected choices or reassignment events. They are the evidence that preserves applicant preference, reviewer accountability, and the reason for the final outcome.
