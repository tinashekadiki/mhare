# ADR-0036. Exclusive portal access and further studies

Author: Tinashe K

Accepted. Amends ADR-0023 for authenticated self-service methods.

Core Identity decides one portal per active account. Operational grants (including System Administrator) are staff-only. Local student access supersedes a legacy applicant grant. Accounts without an entitlement receive no private portal. Keycloak's default applicant claim can bootstrap a new self-registration only. Core checks current assignments even when a token predates conversion.

Admissions owns offer responses and conditions. Core prepares access when requested by Student Records. The existing provisioning acknowledgement confirms readiness. Only a matching completed conversion after Finance and enrolment activation can switch roles. Core consumes its own copy of the completion event through the transactional inbox. Expire Applicant and activate Student together, retain history and project assignments to Keycloak after commit.

Both personal portals reuse the same owner-checked Admissions workflows. A student uses the Student Portal for history and further study. Student Records checks eligibility before a new application and again during Registry verification. Provisioning, active, suspended and deferred enrolments occupy the single programme place protected by the existing unique index. Graduation closes the programme. Registry reviews a returning learner against the permanent number. A withdrawal requires Registry clearance before readmission.
