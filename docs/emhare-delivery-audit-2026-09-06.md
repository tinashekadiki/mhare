# eMhare delivery audit and next steps

Author: Tinashe K

Audit date: 2026-09-06

The implementation covers much of the student lifecycle. The immediate delivery priority is to establish a reproducible release candidate and close acceptance evidence for Admissions and Student Records. Adding more workflows before that would increase the amount of work awaiting acceptance.

This is a repository and evidence audit, with live process/container/HTTP checks. It is not a fresh full quality run, manual UAT certification, penetration test, or production readiness sign-off. No application code, database records, migrations, or deployment configuration were changed for this audit.

## Current position

| Area | Evidence present | Delivery assessment |
| --- | --- | --- |
| Core, academic setup, authorization | Accepted ADRs through ADR-0022; dynamic capabilities, maker-checker roles and assignments, Keycloak projection, academic governance; backend and browser tests | Substantial implementation. All 20 dedicated authorization UAT cases remain recorded as Not Run. |
| Admissions and application-fee Finance | Evidence capture, qualification rules, ordered choices, payment gate, rolling review, decisions, offers, conversion, capacity-aware reassignment | Release 1 candidate functionality exists. Recorded failures need retesting against subsequent fixes; provider and operator evidence remains incomplete. |
| Student Records and registration | Profile/lifecycle governance, official identity cards, automatic confirmation, windows, overrides, Finance clearance, amendments, transfers and report requests | Substantial Release 2 functionality exists. Actual requester-owned PDF/CSV/XLSX reporting acceptance remains recorded as blocked. |
| Assessment, results and exams | Assessment capture/amendment/calculation, result publication/correction, progression, timetables and invigilation services and workspaces | Implementation exists. The saved browser run includes exam operations, but does not establish complete assessment-to-progression acceptance. |
| Accommodation and dining | Allocation/check-in/check-out and meal assignment/session/attendance operations, with backend tests | Implementation exists. No dedicated accommodation or dining journey appears in the saved browser report. |
| Documents, communications and notifications | Stored official outputs, identity cards, reporting renderers, asynchronous integration and delivery services | Existing infrastructure for the other workstreams. Accept actual output bytes, ownership and failure recovery in each release journey. |
| Deployment and migration | Local Compose/Makefile, service-owned Flyway migrations, legacy mappings and requirements | Production deployment, recovery drills, load evidence and legacy data reconciliation were not established by this audit. |

The release order in `fresh-design/new-emhare-functional-requirements.md`, sections 32–33, remains the planning baseline. Later-release implementation does not remove the earlier acceptance gates.

## Evidence and constraints

### Working tree

- Repository HEAD: `98a5ede`, dated 2026-08-31.
- Before this audit document: 184 modified tracked files and 156 untracked status entries. Some entries represent entire directories.
- Tracked diff: 21,259 insertions and 7,751 deletions; this excludes untracked content.
- `git diff --check` passed. No tracked migration edits appeared in the migration-specific diff; new migrations are present.
- The release candidate must include the intended untracked implementation and migrations. Testing HEAD alone would omit substantial current work.
- Preserve all existing work. Group and review changes by feature; commit only when explicitly authorised.

### Saved automated evidence

- The September 3 Playwright report records **155 passed, 5 skipped, 0 failed and 0 flaky**, across desktop and mobile projects.
- Four skips concern retired selection/offer-batch workflows. The fifth skips repeating authorization side effects on mobile; it does not prove all mobile authorization operations.
- Saved Surefire XML across services and libraries records **3,114 tests, 0 failures, 0 errors and 2 skipped**. These are existing report totals, not tests rerun during this audit.
- No Java, Vue, TypeScript or SQL source file examined under services/libraries/apps/packages had a modification time later than the saved browser report. Modification times are a consistency check, not an immutable build fingerprint.
- Formatting was checked again during this audit and passed.
- Both coverage scripts were rerun successfully against existing reports: changed executable lines **92.03%**, changed branches **90.02%**; overall frontend **85.82% lines / 84.05% branches**, backend **87.30% lines / 82.70% branches**. The overall script requires above 80%; the changed-code gate requires 90%. These are aggregate gate results, not a claim that every file independently reaches 90% or that tests were freshly executed.
- Changed branch coverage has almost no margin. Prioritise meaningful negative-path tests in authorization, registration policy and transfers when those areas change; do not treat the aggregate percentage as proof of every business outcome.

### UAT record

The actual workbook `outputs/uat-execution-requirements-4-1-4-2-20260903/eMhare_UAT_Execution_Requirements_4.1_4.2_20260903.xlsx` contains:

| Workstream | Passed | Failed | Blocked | Not Run |
| --- | ---: | ---: | ---: | ---: |
| Admissions | 67 | 11 | 3 | 0 |
| Student Records | 59 | 0 | 1 | 0 |
| Authorization | 0 | 0 | 0 | 20 |
| Total | 126 | 11 | 4 | 20 |

Its defect log records four Critical and four High open defects; sign-offs remain unconfirmed. These are recorded dispositions, not a claim that all defects still reproduce. Current source contains subsequent curriculum immutability, independent requirement approval and pending-payment submission protections. Retest and update the evidence before closing the corresponding rows.

Explicit unresolved acceptance items include:

- `ADM-SETUP-001`: approved, documented clean UAT baseline.
- `ADM-SETUP-022`: independent Finance activation with two operator identities.
- `ADM-SETUP-023`: provider confirmation/receipt and ZWG effective-rate scenarios.
- `ADM-SETUP-028`: curriculum-year-aligned smoke intake visible to applicants.
- `STU-UAT-060`: generate, open and download actual PDF, CSV and XLSX report files as the requester; deny another user's download.
- All 20 authorization cases, plus the sign-off journeys for eligible academic routing and capacity-aware reassignment.

### Current local environment

All eight eMhare infrastructure containers were stopped when inspected. Some eMhare JVMs and portals were still responding, but the expected topology was not available:

- Port 8080 belongs to `uniadmin-keycloak`; the eMhare gateway health URL returned HTTP 404.
- Port 8761 belongs to UniAdmin discovery.
- Port 8088 belongs to the UniAdmin gateway, where eMhare expects Accommodation.

A listener or a readiness response is insufficient to identify the correct application and prove its database, authentication and messaging dependencies. Do not interrupt the other project as an implicit consequence of eMhare startup.

## Ordered delivery plan

| Order | Work package | Suggested owner | Required evidence to finish |
| --- | --- | --- | --- |
| 1 | Establish the release candidate and isolated UAT environment | Engineering + UAT manager | Inventory intended changes; record a source fingerprint; resolve port ownership through a dedicated environment or an agreed coexistence arrangement; verify the actual gateway/upstreams, Keycloak, databases, messaging and storage; retain the existing data. |
| 2 | Establish the UAT data and identities | UAT manager + Academic Setup + Identity | Disposable or separately restored UAT baseline with a recorded reset point; applicable approved curriculum and smoke intake; separate automated/manual identities; distinct maker, checker, Finance and academic-unit operators. Run `mvn flyway:info` before any migration work, then apply only new migrations to the correct owning databases. |
| 3 | Close Admissions and authorization UAT | Admissions + Finance + Identity | Retest the 11 recorded failures; execute the 20 authorization cases; prove exact scope, maker-checker, revocation and Keycloak projection; clear provider/rate cases; retain actor, build, input, expected/actual result and evidence for every case. |
| 4 | Accept the full applicant-to-registered-student journey | Registrar + Admissions + Finance + Documents | One eligible applicant completes payment, verification, academic recommendation, decision, stored offer, acceptance, conversion, Finance account provisioning and automatic registration. Also execute rejection/lower-choice/reassignment, last-place concurrency, amendments, transfer lineage, clearance refresh and official report downloads. |
| 5 | Seal the release candidate | Engineering + business owners | Run the complete `npm run quality` on the identified candidate and clean test baseline. Changed coverage meets 90% lines/branches and the overall gate passes. Resolve or explicitly disposition skips. Obtain representative-user usability evidence and process-owner sign-off. Any fix requires relevant regression and refreshed acceptance evidence. |
| 6 | Rehearse deployment and cutover | Operations + data owners | Reproducible staging deployment, intended public gateway/TLS, service isolation, managed secrets, database and object-storage restore drill, failure visibility and retry recovery, representative workload checks, rollback procedure and support ownership. If migrating legacy data, reconcile identities, student counts, balances and official records in a rehearsal. |
| 7 | Accept the next academic-cycle increment | Academic Records + Exams + Finance | Trace requirements to existing implementation before adding code. Execute registered roster → assessment → moderation → exams → published results → progression/carry/repeat → next registration and stored official outputs. Fill demonstrated gaps with focused tests. |
| 8 | Accept student services and remaining baseline scope | Accommodation + Dining + relevant owners | Execute allocations/occupancy, charges/clearance, meal eligibility/attendance and reversals; then assess awards, graduate tracing and other preserved legacy requirements against source and evidence. |

Steps 1–2 precede reliable acceptance. Steps 3–4 can share the same controlled data and operators. Step 6 preparation can proceed alongside UAT, but live cutover requires the relevant release acceptance and operational gates.

## Decisions to settle before execution

- Identify the first target intake and the first production scope. Recommended first acceptance milestone: Release 1 Admissions through conversion, followed by the already-built registration and Finance journey.
- Choose a dedicated eMhare UAT host or an explicit local port-coexistence arrangement.
- Name business acceptance owners and provide distinct checker/Finance identities.
- Confirm the payment provider and sandbox acceptance procedure.
- Decide whether the initial cutover includes existing students and balances or begins with a new intake; this determines the migration rehearsal scope.

Schedule estimates should follow environment restoration and failure reproduction. The current records mix fixed-but-not-retested defects, unexecuted cases and environment blockers; treating them all as new implementation would give misleading estimates.

## Primary evidence locations

- `fresh-design/adrs/README.md` and ADR-0019 through ADR-0022.
- `fresh-design/new-emhare-functional-requirements.md`, especially release scope and acceptance criteria.
- `fresh-design/core-and-admissions-data-model.md` and `fresh-design/legacy-requirements-and-data-model.md`.
- `docs/guides/student-registration-governance.md` and `docs/guides/dynamic-role-administration.md`.
- `playwright-report/index.html`, `test-results/.last-run.json`, and service/library `target/surefire-reports/TEST-*.xml`.
- The September 3 UAT execution workbook, including Defect Log and Sign-off sheets.
- `package.json`, `scripts/changed-coverage.mjs`, `scripts/overall-coverage.mjs`, `Makefile` and `infrastructure/dev/verify-service-topology.sh`.
