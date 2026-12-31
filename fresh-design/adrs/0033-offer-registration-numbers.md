# ADR 0033. Offer notifications and registration numbers

Author: Tinashe K

Status: Accepted

## Decision

Publication makes the offer and its response actions available. The stored letter remains available to authorised staff for printing and dispatch. Applicants receive an email without attachments and cannot preview or download the letter. This replaces the earlier PDF delivery requirements in FR-NOTIF-004 and FR-NOTIF-006.

Student Records reserves the permanent number during letter preparation or, for an existing letter without a reservation, at dispatch. The official letter and published portal offer show the applicant’s name followed by the registration number in parentheses. The offer number stays unchanged. This moves first allocation forward from conversion in FR-CONV-004. Use the authenticated Admissions service identity and the applicant's user ID for idempotency. A failed publication can retry with the same reservation. Reuse a linked student's number. If prior study is declared without a linked profile, leave the identity with Registry under FR-CONV-011 and never publish an unverified number.

Only acceptance can trigger conversion, enrolment and account provisioning. Conversion reuses the reservation and retains allocation for earlier offers without one.
