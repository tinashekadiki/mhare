# eMhare Architecture Decision Records

Author: Tinashe K

Editors: Tinashe D

This folder records the architecture decisions for the new eMhare before implementation starts. These ADRs are binding for the first code phase unless a later ADR supersedes them.

## Index

| ADR                                                                       | Title                                                             | Status                         |
| ------------------------------------------------------------------------- | ----------------------------------------------------------------- | ------------------------------ |
| [ADR-0001](0001-single-institution.md)                                    | Single-institution eMhare                                         | Accepted                       |
| [ADR-0002](0002-split-service-architecture.md)                            | Split-service architecture                                        | Accepted                       |
| [ADR-0003](0003-service-owned-migrations-and-boundaries.md)               | Service-owned migrations and data boundaries                      | Accepted                       |
| [ADR-0004](0004-business-table-audit-standard.md)                         | Business table audit and Envers standard                          | Accepted                       |
| [ADR-0005](0005-preserve-legacy-baseline-requirements.md)                 | Preserve legacy-baseline requirements                             | Accepted                       |
| [ADR-0006](0006-module-terminology-and-academic-structure.md)             | Module terminology and configurable academic structure            | Accepted                       |
| [ADR-0007](0007-applicant-authentication-and-application-fees.md)         | Applicant authentication and application-fee gate                 | Accepted                       |
| [ADR-0008](0008-admissions-rules-model.md)                                | Admissions rules model                                            | Accepted                       |
| [ADR-0009](0009-generated-documents-for-official-outputs.md)              | Generated documents for official outputs                          | Accepted                       |
| [ADR-0010](0010-open-source-technology-stack.md)                          | Open-source technology stack                                      | Accepted                       |
| [ADR-0011](0011-object-storage-reference-implementation.md)               | Object storage reference implementation                           | Accepted                       |
| [ADR-0012](0012-intakes-as-the-sole-admissions-window.md)                 | Intakes as the sole admissions window                             | Accepted                       |
| [ADR-0013](0013-application-payment-evidence-and-hosted-card-payments.md) | Application payment evidence and hosted card payments             | Accepted                       |
| [ADR-0014](0014-rolling-per-applicant-admissions-processing.md)           | Rolling per-applicant admissions processing                       | Accepted                       |
| [ADR-0015](0015-standard-microservice-architecture.md)                    | Standard microservice architecture                                | Accepted                       |
| [ADR-0016](0016-single-public-gateway-and-communications-service.md)      | Single public gateway and Communications service                  | Accepted                       |
| [ADR-0017](0017-evidence-first-applicant-capture-and-ocr.md)              | Evidence-first applicant capture and OCR                          | Accepted                       |
| [ADR-0018](0018-applicant-reviewed-draft-names.md)                        | Applicant-reviewed draft names                                    | Accepted                       |
| [ADR-0019](0019-automatic-registration-completion.md)                     | Automatic registration completion                                 | Accepted                       |
| [ADR-0020](0020-capacity-aware-programme-reassignment.md)                 | Capacity-aware programme reassignment after rejection             | Accepted                       |
| [ADR-0021](0021-governed-dynamic-capability-authorization.md)             | Governed dynamic capability authorization and Keycloak projection | Accepted (amended by ADR-0023) |
| [ADR-0022](0022-complete-student-records-and-registration-governance.md)  | Complete student records and registration governance              | Accepted                       |
| [ADR-0023](0023-method-level-permissions-and-role-token.md)               | Method-level assignable permissions and role-only tokens          | Accepted                       |
| [ADR-0024](0024-independent-coolify-release-resources.md)                 | Independent Coolify release resources                             | Accepted                       |
| [ADR-0025](0025-gated-test-rollouts.md)                                   | Gated Test rollouts                                               | Accepted                       |
| [ADR-0026](0026-sysadmin-maker-checker-decisions.md)                      | Sysadmin decisions on their own workflow records                  | Accepted                       |
| [ADR-0027](0027-bounded-registers-and-lookups.md)                         | Server-side registers, search and lookups                         | Accepted                       |
| [ADR-0028](0028-background-work-and-continuity.md)                        | Background processing and TEST service continuity                 | Accepted                       |
| [ADR-0029](0029-finance-payment-method-settings.md)                       | Finance payment settings and registered applicant names           | Accepted                       |
| [ADR-0030](0030-test-service-monitoring.md)                               | TEST service monitoring                                           | Accepted                       |
| [ADR-0031](0031-current-user-permissions.md)                              | Resolve staff permissions from Core Identity                      | Accepted                       |
| [ADR-0032](0032-faculty-selection.md)                                     | Faculty selection after verification                              | Accepted                       |
| [ADR-0033](0033-offer-registration-numbers.md)                            | Offer notifications and registration numbers                      | Accepted                       |
| [ADR-0034](0034-admissions-programme-assignment.md)                       | Admissions programme assignment                                   | Amended by ADR-0035            |
| [ADR-0035](0035-concurrent-faculty-selection-and-rejection-reversal.md)   | Concurrent faculty selection and rejection reversal               | Accepted                       |
| [ADR-0036](0036-exclusive-portal-access.md) | Exclusive portal access and further studies | Accepted |
| [ADR-0037](0037-first-choice-applicant-counts-and-payments-received-report.md) | First-choice applicant counts and payments received report | Accepted |

## Rules

- Do not start implementation that conflicts with an accepted ADR.
- If an implementation need conflicts with an ADR, write a new ADR that supersedes the old one before changing code.
- Enhancements must preserve the extracted legacy-baseline requirements unless an ADR explicitly supersedes a requirement with a replacement and rationale.

## Revision history

| Version | Date       | Changed by | Changes                          |
| ------- | ---------- | ---------- | -------------------------------- |
| 1.1     | 2027-01-01 | Tinashe D  | Indexed ADR-0035 and ADR-0037.   |
