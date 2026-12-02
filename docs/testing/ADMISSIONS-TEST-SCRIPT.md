# eMhare Admissions — Test Script

Author: Tinashe K

Editors: Tinashe D

Version: 1.0 (1 December 2026)

## Revision history

| Version | Date | Changed by | Changes |
|---|---|---|---|
| 1.0 | 1 Dec 2026 | Tinashe D | First edition: admissions end to end, staff accounts with email as username, assignable permissions (ADR-0023), menu and dashboard access. |

## How to use this script

There are **69 tests in 12 phases**. Run them **in order**: each test lists what it depends on in *Depends on*, and a later phase uses records created by an earlier one.

For every test:

1. Sign in as the account in **Who** (sign out first, or use a private window — otherwise Keycloak reports *already authenticated as a different user*).
2. Do the **Steps** exactly.
3. Compare what you see with **Expected result**.
4. Mark the result in the tracker (`ADMISSIONS-TEST-TRACKER.xlsx`, same folder) or tick a box in the *Result* column of a printed copy:
   - **Pass** — everything in *Expected result* happened.
   - **Fail** — anything differs. Add a defect (see [Defect log](#defect-log)), and write its ID in *Notes*.
   - **Blocked** — you couldn't run it because a test it depends on failed. Write the blocking test ID in *Notes*.
5. Take a screenshot of every **Fail** and attach it to the defect.

Detailed screen-by-screen instructions and screenshots are in the [Admissions user manual](../admissions/ADMISSIONS-USER-MANUAL.md); this script refers to its sections (A.2, B.3 …) instead of repeating them.

## Environment

| Item | Value |
|---|---|
| Admin portal | http://localhost:3100 |
| Applicant portal | http://localhost:3001 |
| Student portal | http://localhost:3002 |
| Identity (Keycloak) | https://egate.uz.ac.zw (realm `emhare`) |
| Test emails | The mailbox each test account uses (local runs: Mailpit, http://localhost:8025) |
| Health check | `make health` must pass before you start |

## Test accounts

Create the staff accounts in **P1** and **P3-03**; applicants register themselves in **P4** and **P10**. Record the emails you used here.

| Account | Role | Scope | Email used |
|---|---|---|---|
| System admin | System Admin | Institution | `smtp@admin.uz.ac.zw` |
| Admissions officer | Admissions Officer | Institution | |
| Finance officer | Finance Officer | Institution | |
| Academic reviewer – Science | Academic Unit Staff | Faculty of Science | |
| Academic reviewer – Commerce | Academic Unit Staff | Faculty of Commerce | |
| Applicant 1 (Tendai) | Applicant | Self | |
| Applicant 2 (Chipo) | Applicant | Self | |

## Test data

| Applicant | A Level results | Points | Choices (in order) | Expected outcome |
|---|---|---|---|---|
| Applicant 1 | Maths A, Physics B, Chemistry B | 13 | BSCCS, BSMAT, BACC | All eligible; BSCCS reviewed by Science; offer accepted; becomes a student |
| Applicant 2 | Maths C, Physics C, Chemistry D | 8 | BSMAT, BSCCS | BSMAT ineligible; BSCCS reviewed; offer declined |

## Order of testing

| Phase | What it covers | Depends on |
|---|---|---|
| [P0](#p0--before-you-start) | Before you start | — |
| [P1](#p1--staff-accounts-email-is-the-username) | Staff accounts (email is the username) | P0 |
| [P2](#p2--assignable-permissions-roles-and-access) | Assignable permissions (Roles and access) | P0, P1 |
| [P3](#p3--configuration-for-an-intake) | Configuration for an intake | P0, P1 |
| [P4](#p4--applying-applicant-portal) | Applying (applicant portal) | P3 |
| [P5](#p5--confirming-the-application-fee-finance) | Confirming the application fee (Finance) | P4 |
| [P6](#p6--verification-and-eligibility-admissions-officer) | Verification and eligibility (Admissions officer) | P5 |
| [P7](#p7--academic-recommendation-faculty-reviewer) | Academic recommendation (faculty reviewer) | P6 |
| [P8](#p8--decision-offer-letter-and-publication-admissions-officer) | Decision, offer letter and publication (Admissions officer) | P7 |
| [P9](#p9--accepting-the-offer-and-becoming-a-student) | Accepting the offer and becoming a student | P8 |
| [P10](#p10--alternative-paths) | Alternative paths | P3, P5 |
| [P11](#p11--access-checks-after-the-run) | Access checks after the run | P1–P9 |

```mermaid
flowchart LR
  P0[P0 Start] --> P1[P1 Staff accounts] --> P2[P2 Permissions]
  P1 --> P3[P3 Configuration] --> P4[P4 Apply] --> P5[P5 Payment] --> P6[P6 Verify] --> P7[P7 Recommend] --> P8[P8 Offer] --> P9[P9 Accept → student]
  P3 --> P10[P10 Alternative paths]
  P9 --> P11[P11 Access checks]
```

## P0 — Before you start

The system is running and the people who will test have working accounts.

| ID | Depends on | Who | Steps | Expected result | Result | Notes |
|---|---|---|---|---|---|---|
| P0-01 | — | Technical admin | Confirm the stack is healthy: run `make health`. | Every service shows UP, the topology check passes and all portals respond. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P0-02 | P0-01 | System admin (`smtp@admin.uz.ac.zw`) | Open http://localhost:3100 and sign in with the system admin email and password. | The Operations dashboard opens. The sidebar shows every module group. No card shows *Metrics not available* or a 403. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P0-03 | P0-02 | System admin (`smtp@admin.uz.ac.zw`) | Select your name (bottom left) → **My profile**. | Your name, email (marked as the sign-in username), status *Active*, your roles and your permissions grouped by area are shown. **Change password** opens the identity account page in a new tab. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P0-04 | P0-02 | System admin (`smtp@admin.uz.ac.zw`) | Roles and access → **Capability catalogue** → **Sync service manifests**. | A success message appears. The catalogue lists permissions for every service (Core, Admissions, Finance, Academic Setup, Student Records, Documents, Assessment, Exams, Communications, Accommodation, Dining, Notifications). | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |

## P1 — Staff accounts (email is the username)

Staff are created once, sign in with their email, and see only what their role allows.

| ID | Depends on | Who | Steps | Expected result | Result | Notes |
|---|---|---|---|---|---|---|
| P1-01 | P0-02 | System admin (`smtp@admin.uz.ac.zw`) | Core and Identity → Core Identity → Users → **Create user**. | The identity step asks for **Email**, Display name and Phone. There is **no Username field**. Email and Display name inputs are level with each other. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P1-02 | P1-01 | System admin (`smtp@admin.uz.ac.zw`) | Create `Admissions officer` (your test email), role **Admissions Officer**, institution-wide. Complete the wizard. | *User provisioned*. A temporary password is shown once. The user list shows the new user with username = the email. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P1-03 | P1-02 | System admin (`smtp@admin.uz.ac.zw`) | Roles and access → **Assignments** → look up the new user. | The user has an **ACTIVE** *Admissions Officer* assignment (created automatically during provisioning). | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P1-04 | P1-01 | System admin (`smtp@admin.uz.ac.zw`) | Create `Finance officer`, role **Finance Officer**, institution-wide. | As P1-02. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P1-05 | P1-02 | Admissions officer | Sign out. Sign in with the officer's **email** and temporary password; set a new password. | Sign-in succeeds with the email. The password change is required once, then the Operations dashboard opens. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P1-06 | P1-05 | Admissions officer | Look at the sidebar and the Operations dashboard. | Sidebar: **Core and Identity → Core Identity** (workflow tasks only) and all six **Admissions** pages. No Finance, Academic Setup, Core overview or Roles and access. Dashboard: only the Admissions card; no red *Metrics not available* cards. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P1-07 | P1-05 | Admissions officer | Type http://localhost:3100/operations/authorization in the address bar. | The page does not show other people's roles or capabilities (empty or a permission message); nothing can be changed. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |

## P2 — Assignable permissions (Roles and access)

The system admin grants an extra duty without any code change, and can take it away again.

| ID | Depends on | Who | Steps | Expected result | Result | Notes |
|---|---|---|---|---|---|---|
| P2-01 | P0-04 | System admin (`smtp@admin.uz.ac.zw`) | Roles and access → Roles → **Create role bundle**. Role code `APPLICATION_FEE_SETUP`, name *Application fee setup*, purpose *Prepare application fees*. Scope slot `institution` (Institution). **Add capability** → `FINANCE_FEE_STRUCTURE_READ` and `FINANCE_FEE_STRUCTURE_CREATE`. Change summary, then **Create draft role**. | The role appears as a draft with the two permissions. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P2-02 | P2-01 | System admin (`smtp@admin.uz.ac.zw`) | Select **Submit for approval**. Open **Approvals** and **Approve** it yourself. | Approval succeeds (one administrator may approve their own change). The role shows a **Published** version 1. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P2-03 | P2-02 | System admin (`smtp@admin.uz.ac.zw`) | **Assignments** → User = the Admissions officer, Role bundle = *Application fee setup*, Bound scope Institution, Starts at now → **Request assignment**. Approve it in **Approvals**. | The assignment is **ACTIVE**. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P2-04 | P2-03 | Admissions officer | Wait 30 seconds, then refresh the admin portal. | A **Finance** group appears with only **Fee catalogue**. My profile → What I can do lists *View fee structures* and *Create fee structures*. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P2-05 | P2-04 | Admissions officer | Finance → Fee catalogue. | Only the **Application fees** and **Student fee structures** tabs are shown (no Line-item catalogue or Student discounts). No **Verify and activate** or **Retire** buttons. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P2-06 | P2-05 | Admissions officer | Application fees → **Configure application fee**. Fee code `PG-APPLICATION-LOCAL`, Postgraduate, Local, amount 30 USD. Save. | A **draft** fee structure is saved. It cannot be activated by this user. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P2-07 | P2-06 | System admin (`smtp@admin.uz.ac.zw`) | Roles and access → Assignments → the officer's *Application fee setup* assignment → **Request revocation**, then approve. | The assignment becomes **REVOKED**. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P2-08 | P2-07 | Admissions officer | Wait 30 seconds and refresh. | The Finance group disappears. Opening /operations/finance-fees no longer lists fee structures. (Re-assign the role if you want to keep using it.) | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P2-09 | P0-02 | System admin (`smtp@admin.uz.ac.zw`) | Core and Identity → Core Identity → **RBAC** tab. | A banner says *Roles are managed in Roles and access*. There are no Create/Edit/Delete/Grant/Assign buttons. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |

## P3 — Configuration for an intake

Everything an applicant needs exists and is active. Follow the user manual sections A.2–A.12 for exact values.

| ID | Depends on | Who | Steps | Expected result | Result | Notes |
|---|---|---|---|---|---|---|
| P3-01 | P0-02 | System admin (`smtp@admin.uz.ac.zw`) | Institution profile (manual A.2): set the registrar name, upload logo and signature, check bank accounts. Save. | Saved. Values are shown on the profile. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P3-02 | P0-02 | System admin (`smtp@admin.uz.ac.zw`) | Academic structure (A.4): hierarchy levels FACULTY, DEPARTMENT; units SCI, COM, CS, MATH, ACC. | Units appear in the tree under the right parents and are active. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P3-03 | P3-02 | System admin (`smtp@admin.uz.ac.zw`) | Create the two academic reviewers (P1 wizard): role **Academic Unit Staff**, scope Faculty of Science / Faculty of Commerce. | Both users provisioned with faculty-scoped assignments (check Roles and access → Assignments). | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P3-04 | P0-02 | System admin (`smtp@admin.uz.ac.zw`) | Academic calendar (A.5): years 2026 and 2027 (open), period type SEMESTER, periods 2026-S2 and 2027-S1 (open). | Years and periods show **Open**. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P3-05 | P0-02 | System admin (`smtp@admin.uz.ac.zw`) | Programme levels and types (A.6): UG; BSC and BACC. | Listed and active. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P3-06 | P3-02 | System admin (`smtp@admin.uz.ac.zw`) | Modules (A.7): CS101, MATH101, ACC101; **Activate** each. | Each module shows **Active**. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P3-07 | P3-06 | System admin (`smtp@admin.uz.ac.zw`) | Programmes and curriculum (A.8): BSCCS, BSMAT, BACC; curriculum 2026.1 with the module; **Approve curriculum**; **Activate** programme. | All three programmes **ACTIVE** with an approved curriculum. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P3-08 | P1-04 | System admin (`smtp@admin.uz.ac.zw`) | Application fee (A.9): Finance → Fee catalogue → Configure application fee: `UG-APPLICATION-LOCAL`, UG, Local, USD 20. Save draft. | Draft saved. The admin who drafted it does **not** get an activate option that succeeds (four-eyes). | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P3-09 | P3-08 | Finance officer | Sign in as the Finance officer → Fee catalogue → **Verify and activate** the UG fee. | Fee becomes **ACTIVE**. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P3-10 | P3-09 | Admissions officer | Admissions → **Application types** (officer account). | The page loads (no *Application types unavailable* / 403). Types are listed; the fee column shows e.g. `USD 20.00 · UG · ACTIVE · LOCAL` for UNDERGRAD. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P3-11 | P3-10 | Admissions officer | **New application type** (do not save): look at the form. | Code and Name inputs are level (the Code hint is under its input). The Fee structure list shows code, name **and amount**. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P3-12 | P3-09 | System admin (`smtp@admin.uz.ac.zw`) | Application route (A.10): link UNDERGRAD to `UG-APPLICATION-LOCAL`; Configure: programmes BSCCS, BSMAT, BACC; documents NATIONAL_ID, BIRTH_CERTIFICATE, PASSPORT; save with reason; **Activate application route**. | UNDERGRAD shows **Active** with the fee linked. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P3-13 | P3-07 | System admin (`smtp@admin.uz.ac.zw`) | Programme requirements (A.11): BSCCS 8 pts (A Level Maths ≥ C), BSMAT 10 pts (Maths ≥ B), BACC 6 pts; **Approve requirements** for each. | Each programme has an **Approved** requirement set. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P3-14 | P3-12, P3-13 | System admin (`smtp@admin.uz.ac.zw`) | Intake (A.12): `DEC-2026`, window covering today, 3 choices, UG, route UNDERGRAD, quotas 100 each; **Open intake**. | Intake shows **OPEN** with today inside the application window. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P3-15 | P3-14 | System admin (`smtp@admin.uz.ac.zw`) | Run the manual's A.13 checklist. | Every item is ticked. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |

## P4 — Applying (applicant portal)

An applicant can register, complete every section, pay and submit. Applicant portal: http://localhost:3001.

| ID | Depends on | Who | Steps | Expected result | Result | Notes |
|---|---|---|---|---|---|---|
| P4-01 | P3-15 | Applicant 1 (Tendai) | **Create account** with a new email; verify the email; set the password. | Account works; the applicant home opens. If the link expires, *Forgot password* sends a new one. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P4-02 | P4-01 | Applicant 1 (Tendai) | **Start application**: Local applicant, UNDERGRAD, December 2026 Intake → Create draft. | An application number such as `EMH-DEC-2026-…` is shown. The fee note shows USD 20. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P4-03 | P4-02 | Applicant 1 (Tendai) | Applicant details: upload National ID and Birth Certificate; check pre-filled values; complete contact details; Save and next. | Documents upload; pre-filled values can be corrected; the section saves. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P4-04 | P4-03 | Applicant 1 (Tendai) | Next of kin: first try without a phone number, then complete it. | Missing phone is highlighted and not saved; after completing, it saves. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P4-05 | P4-04 | Applicant 1 (Tendai) | Qualifications: O Level (English, Maths) and A Level Maths A, Physics B, Chemistry B (principal subjects). | Both sittings saved. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P4-06 | P4-05 | Applicant 1 (Tendai) | Programme choices: BSCCS, BSMAT, BACC in that order. | Choices saved in that order. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P4-07 | P4-06 | Applicant 1 (Tendai) | Application fee: note the payment reference; upload a deposit slip as proof of payment. | Reference such as `EMH-PAY-…` shown; proof shows as uploaded. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P4-08 | P4-07 | Applicant 1 (Tendai) | Review → **Accept declaration** → **Submit application** → confirm. | Status *Submitted*; the application can no longer be edited; a *submitted* email arrives. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |

## P5 — Confirming the application fee (Finance)

Finance confirms the bank payment so Admissions can continue.

| ID | Depends on | Who | Steps | Expected result | Result | Notes |
|---|---|---|---|---|---|---|
| P5-01 | P4-08 | Finance officer + Technical admin | There is no screen for this yet (open issue O-1). The technical admin calls `POST /api/finance/application-payment-references/reconciled-payments` signed in as the Finance officer, with the application id, BANK_TRANSFER, the slip reference, 20 USD and the paid date (see manual Part C). | Response shows `"status": "PAID"` and `"workflowCleared": true`. The applicant receives *Payment confirmed*. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |

## P6 — Verification and eligibility (Admissions officer)

The officer checks evidence; eligibility then runs by itself.

| ID | Depends on | Who | Steps | Expected result | Result | Notes |
|---|---|---|---|---|---|---|
| P6-01 | P5-01 | Admissions officer | Admissions → **Admissions workflow**; open Applicant 1's case. | The case shows the current action *Verification* and the workflow timeline. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P6-02 | P6-01 | Admissions officer | Academic evidence: **Verify qualification** for both sittings with a note. | Both sittings show Verified. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P6-03 | P6-02 | Admissions officer | Documents: preview and **Verify** the National ID; **Reject** the Birth Certificate with a reason. | ID Verified. Birth Certificate Rejected; the applicant gets an email with the reason. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P6-04 | P6-03 | Applicant 1 (Tendai) | Open the application; replace the rejected Birth Certificate. | The reason is shown under the document; the replacement uploads; other fields stay locked. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P6-05 | P6-04 | Admissions officer | Verify the replacement. | All checks clear. Eligibility runs automatically: all three choices *Eligible*; BSCCS moves to **Academic review** with the Faculty of Science. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |

## P7 — Academic recommendation (faculty reviewer)

Only the owning faculty sees and recommends the case.

| ID | Depends on | Who | Steps | Expected result | Result | Notes |
|---|---|---|---|---|---|---|
| P7-01 | P6-05 | Academic reviewer – Commerce | Sign in as the Commerce reviewer; open Admissions workflow. | Applicant 1's BSCCS case is **not** listed (it belongs to Science). | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P7-02 | P6-05 | Academic reviewer – Science | Sign in as the Science reviewer; open the case → **Record recommendation** → *Recommend admission* with a reason. | The recommendation is recorded; the case leaves the reviewer's queue and moves to Decision. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |

## P8 — Decision, offer letter and publication (Admissions officer)

The officer admits, prepares the letter and sends it.

| ID | Depends on | Who | Steps | Expected result | Result | Notes |
|---|---|---|---|---|---|---|
| P8-01 | P7-02 | Admissions officer | Open the case → **Record final decision** → *Admit* with a reason. | A draft offer such as `OFR-DEC-2026-…` is created. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P8-02 | P8-01 | Admissions officer | Try **Generate and preview offer letter** before saving terms. | It is refused with *Complete offer terms are required* (known issue O-6). | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P8-03 | P8-02 | Admissions officer | **Edit offer terms → Save terms**, then **Generate and preview offer letter**. | The PDF opens with the registrar's name, signature, logo and the programme. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P8-04 | P8-03 | Admissions officer | **Publish and send** → confirm. | Offer status Published; the applicant receives an email with the letter attached. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |

## P9 — Accepting the offer and becoming a student

Accepting creates the student record automatically.

| ID | Depends on | Who | Steps | Expected result | Result | Notes |
|---|---|---|---|---|---|---|
| P9-01 | P8-04 | Applicant 1 (Tendai) | Applicant portal → **Admission offers**: preview and download the letter. | The offer shows the response deadline and commencement date; the PDF downloads. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P9-02 | P9-01 | Applicant 1 (Tendai) | **Accept offer** → confirm. | Response recorded permanently. Within seconds the card shows **Student registration complete** with a student number (e.g. `R26…`). | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P9-03 | P9-02 | Applicant 1 (Tendai) | Sign in to the student portal (http://localhost:3002). | The student portal opens for the new student. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P9-04 | P9-02 | System admin (`smtp@admin.uz.ac.zw`) | Admin portal → Student Records: find the new student. | The student exists with the programme, intake and student number from P9-02. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |

## P10 — Alternative paths

The less common routes behave as designed. Uses Applicant 2.

| ID | Depends on | Who | Steps | Expected result | Result | Notes |
|---|---|---|---|---|---|---|
| P10-01 | P3-15 | Applicant 2 (Chipo) | Apply with A Level Maths C, Physics C, Chemistry D (8 pts); choices BSMAT then BSCCS; submit; Finance confirms (P5-01); officer verifies all evidence. | BSMAT is **Ineligible** (points and Maths grade shown); the case moves to BSCCS for academic review. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P10-02 | P10-01 | Academic reviewer – Science | Recommend admission for BSCCS. | Recorded. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P10-03 | P10-02 | Admissions officer | Admit, save terms, generate and publish the offer. | Offer published. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P10-04 | P10-03 | Applicant 2 (Chipo) | **Decline** the offer with a note. | Response recorded permanently; no student record is created; the place is released. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P10-05 | P6-05 | Admissions officer | (Optional, separate applicant) Record *Reject and continue to next eligible choice*. | The case moves to the next eligible choice and its owning faculty. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |

## P11 — Access checks after the run

Nobody sees menus or data they should not; nothing shows a 403 to a normal user.

| ID | Depends on | Who | Steps | Expected result | Result | Notes |
|---|---|---|---|---|---|---|
| P11-01 | P1-05 | Admissions officer | Click through every page in the sidebar. | Every page loads its data. No *permission* / 403 errors anywhere. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P11-02 | P3-03 | Academic reviewer – Science | Look at the sidebar and dashboard. | Core and Identity → Core Identity (workflow tasks) and Admissions → Admissions overview, Admissions workflow, Applicant register, Admissions reports. **Not shown:** Application types, Programme requirements, Finance, Academic Setup, Core overview, Roles and access. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P11-03 | P1-04 | Finance officer | Look at the sidebar and dashboard. | The full Finance group (Overview, Fee catalogue, Billing, Collections, Corrections, Accounts, Clearance policies). Every Finance page loads without a permission error. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P11-04 | P4-01 | Applicant 1 (Tendai) | Open http://localhost:3100 with the applicant account. | The admin portal does not give the applicant operational access. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |
| P11-05 | P0-02 | System admin (`smtp@admin.uz.ac.zw`) | Core and Identity → Core Identity → Users → create a user, then open My profile as that user. | Username equals the email; profile shows the assigned role. | ☐ Pass<br/>☐ Fail<br/>☐ Blocked | |

## Known limitations during this test cycle

Don't log these as new defects; note the ID instead.

| ID | Limitation | Affects |
|---|---|---|
| O-1 | No screen to confirm a bank-transfer application fee; a technical admin uses the API. | P5-01 |
| O-6 | Offer terms must be saved before the letter can be generated. | P8-02 |
| KC-1 | Keycloak role projection on `egate.uz.ac.zw` is not yet configured (ADR-0023 checklist). Access still works because services ask Core directly; tokens just don't carry role codes yet. | — |
| P-1 | Permission changes take up to **30 seconds** to apply (cache). Refresh after waiting. | P2-04, P2-08 |

## Defect log

| Defect ID | Test ID | Severity (Critical / High / Medium / Low) | What happened | Expected | Screenshot | Raised by | Date | Status |
|---|---|---|---|---|---|---|---|---|
| D-01 | | | | | | | | |
| D-02 | | | | | | | | |
| D-03 | | | | | | | | |

Severity guide: **Critical** — blocks the admissions flow or exposes data to the wrong person; **High** — a step can't be completed but there's a workaround; **Medium** — wrong or confusing behaviour that doesn't stop the flow; **Low** — cosmetic.

## Summary and sign-off

| Phase | Tests | Pass | Fail | Blocked |
|---|---|---|---|---|
| P0 Before you start | 4 | | | |
| P1 Staff accounts (email is the username) | 7 | | | |
| P2 Assignable permissions (Roles and access) | 9 | | | |
| P3 Configuration for an intake | 15 | | | |
| P4 Applying (applicant portal) | 8 | | | |
| P5 Confirming the application fee (Finance) | 1 | | | |
| P6 Verification and eligibility (Admissions officer) | 5 | | | |
| P7 Academic recommendation (faculty reviewer) | 2 | | | |
| P8 Decision, offer letter and publication (Admissions officer) | 4 | | | |
| P9 Accepting the offer and becoming a student | 4 | | | |
| P10 Alternative paths | 5 | | | |
| P11 Access checks after the run | 5 | | | |
| **Total** | **69** | | | |

| Role | Name | Signature | Date |
|---|---|---|---|
| Tester | | | |
| Admissions lead | | | |
| System owner | | | |
