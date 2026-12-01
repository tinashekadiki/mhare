# Student registration governance guide

Author: Tinashe K

## Purpose

This guide covers the operational journey decided by ADR-0019 and ADR-0022: configure registration access, handle exceptions, complete a valid registration automatically, amend a confirmed registration without rewriting it, and transfer a student without losing programme history.

## Configure registration windows

1. Assign the preparer `STUDENT_RECORDS_REGISTRATION_WINDOW_MANAGE` and a different checker `STUDENT_RECORDS_REGISTRATION_WINDOW_APPROVE` through **Core and Identity → Roles and access**.
2. Open **Student Records and Registration → Registration policy** and create a normal, late, add/drop, or amendment window.
3. Select the academic period and opening/closing instants. Add level, academic-unit, programme, student-type, or study-stage scope only when the window is not institution-wide.
4. Add minimum/maximum Module and credit limits when the policy requires them.
5. The checker activates the draft. The requester cannot activate their own window.
6. Retire an obsolete window with a reason. Do not delete historical policy evidence.

The most specific matching active window wins. Two equally specific overlapping windows block the affected journey until an operator retires or narrows one of them.

## Grant an exception

1. In **Registration policy → Overrides**, select the student, active programme enrolment, academic period, and rule code.
2. Use registration scope for a whole-registration rule, Module scope for one Module, or rule scope for another governed rule instance.
3. Set a short validity interval, maximum uses, reason, and supporting evidence.
4. A different user with `STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE` approves or rejects it.

Only approved, in-scope, unexpired, unconsumed overrides are usable. Successful completion consumes the override in the same transaction. A failed completion does not spend it.

## Student completion

The student opens **Student workspace → Registration**. Before **Start registration** is available, the page displays the resolved policy: normal, late, approved override, or blocked. Draft creation loads the current approved curriculum, automatically adds compulsory and projected carry/repeat Modules, and accepts permitted electives. If the policy requires financial clearance, the draft shows it as pending while Student Records requests a Finance evaluation. Use **Refresh Finance clearance** after a payment or adjustment; do not capture a clearance flag manually. Completion revalidates the same student, active enrolment, curriculum, window or override, Finance and Assessment projections, limits, timetable, prerequisites/corequisites, capacity, and required attempts, then moves directly to `CONFIRMED`. There is no routine academic-unit or Registry approval queue.

Confirmation writes status evidence and outbox facts atomically. Assessment and Exams receive the Module roster; Finance receives registration plus late/repeat/carry billing facts and remains responsible for prices, invoices, payments, exchange rates, and USD base amounts.

## Amend a confirmed registration

1. Open the registration and choose **Request amendment**.
2. Supply the complete desired Module set and a reason; do not submit only the changed rows.
3. Inside an applicable add/drop window, a rule-compliant amendment applies automatically.
4. Outside that window, a different user with `STUDENT_RECORDS_AMENDMENT_APPROVE` approves or rejects it from the paginated queue.

The original confirmed rows remain immutable. The amendment stores before and proposed snapshots and publishes one idempotent applied fact. A second pending amendment for the same registration is blocked.

## Transfer or change programme

1. Open the student register and select the active source enrolment.
2. Choose target programme and version, transfer kind, effective date, optional specialisation, and credit/equivalence evidence.
3. Record a reason and submit with `STUDENT_RECORDS_TRANSFER_REQUEST`.
4. A department reviewer decides the current department stage. The target department then decides unless both programmes have the same owning unit.
5. A faculty approver decides the current faculty stage. The target faculty then decides unless both programmes are in the same faculty.
6. Registry records credit and Module-equivalence evaluation evidence.
7. A Registry executor makes the final decision.

The queue shows all six stages and identifies the current one. The requester cannot decide any stage, and an operator cannot jump over a pending stage. Rejection at any active stage leaves the source unchanged. Registry final approval atomically marks the source enrolment `TRANSFERRED`, creates a new active successor with the target snapshot, links it to both the request and predecessor enrolment, retains the originating offer lineage, and publishes the transfer fact. Never edit programme identifiers on the source enrolment.

## Configure Finance clearance

1. Assign `FINANCE_CLEARANCE_POLICY_MANAGE` to the policy preparer and `FINANCE_CLEARANCE_POLICY_APPROVE` to a different checker.
2. Open **Finance → Registration clearance** and create an institution-wide or academic-period policy.
3. Enter the maximum permitted outstanding amount in USD and its validity dates.
4. The checker activates it with a decision reason. Retire the previous policy before activating an equally scoped replacement.

Finance evaluates the student's current USD base balance and publishes immutable evidence. No active policy produces a failed-closed result. A ZWG transaction without an effective exchange rate remains unrated in Finance and cannot be treated as USD clearance evidence.

## Generate operational reports

1. Open **Student Records and Registration → Registration reports**.
2. Select enrolment, class list, registration progress, lifecycle changes, late registrations, amendments, capacity exceptions, or override usage.
3. Narrow by academic period, programme, academic unit, and Module where relevant.
4. Page through the live register, or select PDF, CSV, or Excel and choose **Generate export**.
5. Refresh **Generated exports** until the request is completed, then download it as the requesting user.

Exports are immutable row snapshots capped at 10,000 rows. Narrow the scope if the limit is exceeded. A failed export retains its reason; Documents operators may retry governed generation without changing the original snapshot.

## Troubleshooting

- **No window is open:** create/activate the correct scoped window or use a governed override.
- **Ambiguous policy:** retire or narrow one of the equally specific active windows.
- **Module is full:** correct the Academic Setup capacity or request a Module-capacity override; do not raise occupancy directly.
- **Carry/repeat Module missing from catalogue:** Academic Setup and Assessment must reconcile their projections before registration can continue.
- **Finance clearance is pending:** confirm that the Finance account and an active policy exist, then refresh after the request/result event path is healthy.
- **Transfer action is unavailable:** verify the current stage and the operator's matching department, faculty, credit-evaluation, or final-execution capability.
- **Report cannot be downloaded:** confirm it is completed and that the signed-in user is the original requester.
- **Keycloak mapping is delayed:** inspect the authorization synchronization queue. Application access remains governed by Core Identity and cannot be widened by a stale Keycloak role.
