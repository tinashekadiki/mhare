# ADR-0036 First-choice applicant counts and payments received report

Author: Tinashe K

Editors: Tinashe D

Status: Accepted.

## Context

Applicants rank up to three programmes. Admissions reports counted every distinct person who chose a programme at any rank. This counted a person under each of their choices, so programme and academic-unit applicant totals added up to more than the real number of applicants. Admissions treats the number of 1st choices as the true number of applicants.

Admissions also has no report of the application fees that Finance has confirmed as paid.

## Decision

1. **An applicant is counted once, by their 1st choice.** Every admissions applicant total counts the application's rank-1 programme choice only. This applies to:
   - the admissions dashboard totals, intakes and programmes
   - application demand
   - executive statistics
   - admissions analysis
   - the applicant metric on prepared report snapshots

   Category and gender applicant breakdowns follow the same rule. An application without a 1st choice adds no applicant. Applications and ranked choices are still counted at every rank, so demand by preference stays visible.
2. **Payments received report.** A new report family, `PAYMENTS_RECEIVED`, lists every application payment reference in `PAID` status that has a paid date and is not deleted. It is offered as a screen view, an Excel workbook and a PDF.
   - **Columns:** paid on, payment reference, application, applicant, intake, route, category, 1st-choice programme, academic unit, amount, currency and base-currency amount.
   - **Filters:** intake, route, applicant category, gender, academic unit (with subunits) and programme, and a paid-from and paid-to date range. The academic-unit and programme filters match the 1st choice, so each payment is attributed once.
   - **Paid dates** use the Africa/Harare calendar. Both range dates are inclusive, and the from date must not be after the to date.
   - **Totals** give the number of payments and applications, the total received per currency, and the base-currency total.
   - **Access:** the report needs `ADMISSIONS_REPORT_PAYMENTS_RECEIVED_READ` or `ADMISSIONS_APPLICATION_REVIEW`.

## Consequences

- Applicant totals drop to the 1st-choice count. A programme's applicant count is now the number of applications that ranked it 1st.
- The dashboard Applicants card says "Counted by 1st choice".
- The payments report reads the admissions payment projection (`application_payment_references`). It shows what Finance has confirmed to Admissions, not the Finance ledger itself.
- The new permission must be synced to Core from the service manifest and granted to the roles that need it.

## Revision history

| Version | Date       | Changed by | Changes           |
| ------- | ---------- | ---------- | ----------------- |
| 1.0     | 2027-01-01 | Tinashe D  | Initial decision. |
