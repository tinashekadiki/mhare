# eMhare Admissions — User Manual and End-to-End Test Record

Author: Tinashe K

Editors: Tinashe D

Version: 1.6 (26 December 2026). The recorded test runs below describe their original local Docker environment.

## Revision history

Every change to this manual, or to the system behaviour it describes, gets a row here: the version, the date, who made the change and what changed. Newest first.

| Version | Date | Changed by | Changes |
|---|---|---|---|
| 1.6 | 26 Dec 2026 | Tinashe K | Explained submission with pending bank evidence and the separate clearance needed for Admissions review. |
| 1.5 | 8 Dec 2026 | Tinashe K | Added direct EcoCash payment, official application-fee receipts, programme date exceptions, individual offer conditions and withdrawal instructions. |
| 1.4 | 7 Dec 2026 | Tinashe K | Added role assignments for caseworkers, research clerks, reference reviewers, report readers and dispatch staff. Updated route and intake setup, applicant capture and postal recording. |
| 1.3 | 7 Dec 2026 | Tinashe K | Corrected the fee clearance and submission sequence, and clarified which operators may activate a fee under ADR-0026. |
| 1.2 | 1 Dec 2026 | Tinashe D | A.3 updated for ADR-0023:<br/>• staff sign in with their **email**, which is also their username (the wizard no longer asks for a username);<br/>• roles are composed from permissions, approved and assigned in **Roles and access**; the classic RBAC tab is read-only;<br/>• the admin menu and Operations dashboard only show what the signed-in user can open.<br/>Added the companion [test script](../testing/ADMISSIONS-TEST-SCRIPT.md). |
| 1.1 | 11 Nov 2026 | Tinashe D | Rewrote Part A as a from-scratch installation and configuration guide (A.0–A.13):<br/>• reset of the local databases;<br/>• first administrator in Keycloak;<br/>• table of what a fresh install seeds and what it doesn't;<br/>• one section per setup screen with exact values: institution profile, staff, academic structure, calendar, programme levels and types, modules, programmes and curricula, application fee, application route, requirement sets, intake wizard;<br/>• a final checklist.<br/>Added 21 setup screenshots (S05–S08, S10–S13, S20–S24, S30–S35, S40–S41). |
| 1.0 | 11 Nov 2026 | Tinashe D | First edition. End-to-end admissions test from application to acceptance:<br/>• scenarios S-1 (accepted offer, student R260001E) and S-2 (ineligible choice, declined offer);<br/>• user manual Parts B–G with screenshots;<br/>• defects F-1 to F-7 fixed with tests (section 11);<br/>• open issues O-1 to O-18 (section 12);<br/>• README background service credentials section. |

This manual takes an administrator through everything needed to run undergraduate admissions in eMhare, from one-time setup to an applicant becoming a registered student. The steps were run end to end with realistic test data, and every screenshot comes from that run. The manual also records the test scenarios, the results, the defects fixed during testing, and the issues that remain open before go-live.

> All people, ID numbers and documents in this manual are test data. The uploaded "documents" are generated PDFs marked **SPECIMEN – TEST DATA ONLY**.

---

## Contents

0. [Revision history](#revision-history)
1. [How admissions works](#1-how-admissions-works)
2. [Roles and who does what](#2-roles-and-who-does-what)
3. [Part A – Fresh installation and system configuration](#3-part-a--fresh-installation-and-system-configuration)
4. [Part B – Applying (Applicant)](#4-part-b--applying-applicant)
5. [Part C – Confirming the application fee (Finance)](#5-part-c--confirming-the-application-fee-finance)
6. [Part D – Verifying an application (Admissions officer)](#6-part-d--verifying-an-application-admissions-officer)
7. [Part E – Academic recommendation (Academic reviewer)](#7-part-e--academic-recommendation-academic-reviewer)
8. [Part F – Decision, offer letter and publication (Admissions officer)](#8-part-f--decision-offer-letter-and-publication-admissions-officer)
9. [Part G – Accepting or declining an offer (Applicant)](#9-part-g--accepting-or-declining-an-offer-applicant)
10. [Test scenarios and results](#10-test-scenarios-and-results)
11. [Defects found and fixed during testing](#11-defects-found-and-fixed-during-testing)
12. [Open issues before go-live](#12-open-issues-before-go-live)
13. [Troubleshooting](#13-troubleshooting)
14. [Appendix – Test environment and data](#14-appendix--test-environment-and-data)

---

## 1. How admissions works

```mermaid
flowchart LR
  A[Applicant registers<br/>and verifies email] --> B[Draft application<br/>route, details, next of kin,<br/>qualifications, choices]
  B --> C[Application fee<br/>bank proof of payment]
  C --> D[Applicant declares and submits]
  C --> E[Finance confirms payment<br/>or records authorised waiver]
  D --> Ready[Submitted and fee cleared]
  E --> Ready
  Ready --> F{Admissions verifies<br/>documents and results}
  F -- rejected document --> B2[Applicant uploads<br/>replacement] --> F
  F --> G[Automatic eligibility<br/>per choice, in preference order]
  G -- first eligible choice --> H[Academic review<br/>owning faculty recommends]
  H --> I{Admissions decision}
  I -- reject --> G2[Next eligible choice] --> H
  I -- admit --> J[Offer terms, registration number,<br/>staff PDF, publication and email]
  J --> K{Applicant responds}
  K -- accept --> L[Student record created<br/>reserved number reused]
  K -- decline --> M[Place released]
```

Key rules:

- **Eligibility is automatic.** It runs once payment, documents, qualifications and duplicate checks are clear. Choices are checked in the applicant's order of preference against the *approved* programme requirement set.
- **Academic recommendations are advisory.** The owning faculty recommends, and Admissions records the final decision.
- **Offer responses are permanent.** Once an applicant accepts or declines, the response can't be changed.
- A different authorised Finance operator normally activates a drafted fee. An authenticated Sysadmin with the activation permission can approve their own fee with the override recorded under ADR-0026.

## 2. Roles and who does what

| Role | Portal | Responsibilities |
|---|---|---|
| System administrator (`SYSTEM_ADMIN`) | Admin portal (http://localhost:3100) | Creates staff accounts, application types, routes and programme requirements |
| Finance officer (`FINANCE_OFFICER`) | Admin portal | Activates fees; confirms bank-transfer payments |
| Admissions officer (`ADMISSIONS_OFFICER`) | Admin portal | Verifies documents and results; records decisions; generates and publishes offers |
| Academic reviewer (`ACADEMIC_UNIT_STAFF`, scoped to a faculty) | Admin portal | Records the academic recommendation for programmes owned by that faculty |
| Applicant | Applicant portal (http://localhost:3001) | Registers, applies, pays, replaces rejected documents, responds to offers |

The table shows the participants in the recorded undergraduate journey. The full requirements cover billing, reconciliation, confidential referees, exceptions, Registry and read-only audit. [Role responsibilities](../../fresh-design/new-emhare-functional-requirements.md#61-primary-user-groups)

> **Reviewer scope matters.** A case goes to the faculty that owns the admitted programme. Every faculty that offers programmes needs at least one `ACADEMIC_UNIT_STAFF` user scoped to it. In the test run only the Faculty of Science had a reviewer, so Commerce (BACC) cases would have had no one to review them.

---

## 3. Part A – Fresh installation and system configuration

This part takes you from **empty databases** to an intake that is open for applications. Work through it in order: each step depends on the ones before it.

| Step | What you configure | Who | Screen |
|---|---|---|---|
| A.0 | Reset the databases and start the stack | Technical admin | Terminal |
| A.1 | First system administrator | Technical admin | Keycloak console |
| A.2 | Institution profile (registrar, logo, signature, bank accounts) | System admin | Core and Identity → Core Identity |
| A.3 | Staff accounts and roles | System admin | Core and Identity → Core Identity |
| A.4 | Academic structure (faculties, departments) | System admin | Academic Setup → Academic structure |
| A.5 | Academic calendar (years, semesters) | System admin | Academic Setup → Academic calendar |
| A.6 | Programme levels and types | System admin | Academic Setup → Programmes |
| A.7 | Modules | System admin | Academic Setup → Modules |
| A.8 | Programmes, curriculum versions, activation | System admin | Academic Setup → Programmes / Curriculum |
| A.9 | Application fee (four-eyes) | Finance | Finance → Fee catalogue |
| A.10 | Application route: programmes, documents, fee, activation | System admin | Admissions → Application types |
| A.11 | Programme entry requirements | System admin | Admissions → Programme requirements |
| A.12 | Intake (dates, programmes, route, quotas) and opening | System admin | Academic Setup → Academic calendar → Intakes |
| A.13 | Final checks | System admin | — |

### What a fresh install already contains

The database migrations seed the following, so you **don't** create them:

| Area | Seeded on a fresh database |
|---|---|
| Core Identity | Roles: System Admin, Admissions Officer, Finance Officer, Applicant, Student, Academic Unit Staff, Communications Author/Approver. Permissions and role grants. Countries and lookup values (gender, marital status, etc.). An institution profile for *University of Zimbabwe* (code `UZ`, base currency USD, timezone Africa/Harare, CBZ USD and ZWG bank accounts, registrar shown only as "Registrar"). |
| Admissions | Application types `UNDERGRAD` (Undergraduate and Diploma), `POSTGRAD`, `MBA` and `EDUCATION`, all **inactive**, with their application sections. Exam body ZIMSEC, the O and A Level grading scales (A Level A=5 … E=1 points) and the O/A Level subject catalogue. |
| Notifications | Email templates for every admissions notice. |
| Keycloak | Realm `emhare`, the portal clients, the realm roles and self-registration with email verification. **No user accounts.** |

**Nothing** is seeded in Academic Setup or Finance: the whole academic structure, calendar, programmes, curricula and fees are configured by you.

### A.0 Reset the databases and start the stack

> ⚠️ This permanently deletes every application, student, user account (including Keycloak users), uploaded document and configuration record. Only the `mhare_*` volumes are removed; other projects on the machine aren't affected.

Keep your `.env` file. It holds the Keycloak admin password, the SMTP settings, `CORE_IDENTITY_KEYCLOAK_CLIENT_SECRET` and `ADMISSIONS_SERVICE_CLIENT_SECRET`, all of which are reused.

```bash
make down-docker
docker volume rm mhare_postgres-data mhare_rabbitmq-data mhare_valkey-data mhare_rustfs-data
make up-docker
```

- Keep `mhare_clamav-data`. It only holds virus signatures, and re-downloading them makes the first start much slower.
- `make up-docker` does the rest:
  - recreates every database;
  - re-imports the Keycloak realm;
  - provisions the Keycloak service clients and realm email;
  - runs all migrations (seeding the data above);
  - starts every service and portal.
- When it finishes, check the portals:
  - admin portal: http://localhost:3100
  - applicant portal: http://localhost:3001
  - Mailpit (local email inbox): http://localhost:8025
  - Keycloak admin console: http://localhost:8099/admin
- If a page reports *"service is temporarily unavailable"* in the first minute, the gateway is still discovering services. Wait 30 seconds and refresh.

### A.1 Create the first system administrator (Keycloak console)

A fresh realm has no users, so the first administrator is created in Keycloak. eMhare picks up the role at first sign-in.

1. Open http://localhost:8099/admin and sign in with `KEYCLOAK_ADMIN_USERNAME` / `KEYCLOAK_ADMIN_PASSWORD` from `.env` (default `admin` / `admin`).
2. Switch the realm (top-left) from **master** to **emhare**.
3. **Users → Add user:**
   - username and email (e.g. `registry.admin@uz.ac.zw`), first and last name;
   - tick **Email verified**;
   - select **Create**.
4. **Credentials → Set password:** enter a password and switch **Temporary** off.
5. **Role mapping → Assign role → Filter by realm roles:** tick `system-admin`, then **Assign**.
6. Sign in to the admin portal (http://localhost:3100) with this account. Core Identity creates the local profile and the *System Admin* assignment. The **Operations** dashboard and the full menu confirm it worked.

> Create every **other** staff account from the admin portal (A.3), not from Keycloak. The portal creates the Keycloak user, the local profile and the role assignments together.

### A.2 Institution profile (System admin)

**Core and Identity → Core Identity → Institution Profile → Edit profile.**

![Institution profile](images/S05-institution-profile.jpg)

| Field | Value used in testing | Notes |
|---|---|---|
| Institution code / Legacy code | `UZ` / `UZ` | Seeded |
| Operating name / Legal name | University of Zimbabwe | Seeded |
| **Registrar name** | *the actual registrar's name* | **Change this.** It's printed above "Registrar" on offer letters (seeded as just "Registrar"). |
| Country / Timezone | ZW · Zimbabwe / Africa/Harare | Seeded |
| Transaction base currency | USD | Seeded |
| Bank details | CBZ ZWG account and CBZ USD (Nostro) account, with branch, sort code, SWIFT and payment reference instructions | Seeded. At least one USD and one ZWG account are required. Check the numbers. |
| Public contact details | Admissions email and phone | Shown on official documents |
| Brand and official documents | **Choose logo**, **Choose registrar signature**, primary and accent colours | Upload the crest and the registrar's signature for offer letters |

![Edit institution profile](images/S06-institution-profile-edit.jpg)
![Bank details](images/S07-institution-bank-details.jpg)

Select **Save record**.

### A.3 Staff accounts and roles (System admin)

The seeded roles (System Admin, Admissions Officer, Finance Officer, Academic Unit Staff …) are ready to use; you don't need to create roles for admissions. To give someone an extra duty — for example letting Admissions officers prepare application fee structures — compose a role from permissions in **Core and Identity → Roles and access**, approve it and assign it (ADR-0023). The **Core Identity → RBAC** tab is read-only.

Use a dedicated role for a narrower assignment. In **Roles and access**, select the permissions below, approve the role, assign it to the staff member and verify access using that account. Check the person's other assignments too. Grants from multiple roles add together.

| Duty | Permissions to select | Where to work |
| --- | --- | --- |
| Inspect admissions cases | `ADMISSIONS_CASE_READ` | Open **Admissions workflow** and search for the application. |
| Assist with an applicant-owned draft | `ADMISSIONS_CASE_READ` and `ADMISSIONS_DRAFT_ASSIST` | In **Admissions workflow**, open the draft and use **Assisted draft entry**. Enter the profile, qualification or ranked choices, identify the applicant’s source and save. The applicant reviews the changes and completes their declaration and submission. |
| Correct applicant profiles | `ADMISSIONS_CASE_READ` and `ADMISSIONS_APPLICANT_CORRECT` | Open the applicant register, select the person and record the correction reason. |
| Confirm general applications | `ADMISSIONS_CASE_READ`, `ADMISSIONS_QUALIFICATION_VERIFY` and `DOCUMENTS_APPLICATION_EVIDENCE_VERIFY` | Open the case and review the documents and qualification sittings. The academic recommendation and final decision have their own assignments. |
| Confirm research applications only | `ADMISSIONS_RESEARCH_CASE_READ`, `ADMISSIONS_RESEARCH_QUALIFICATION_VERIFY` and `DOCUMENTS_RESEARCH_APPLICATION_EVIDENCE_VERIFY` | Open **Admissions workflow**. The case keeps the research classification it had when the draft was created. |
| Review confidential references | `ADMISSIONS_CASE_READ` and `ADMISSIONS_REFERENCE_VERIFY` | Open the case and its **Referees** section. Read the response and letter, then verify it or give a confidential rejection reason. On a draft, **Follow up with referee** sends a fresh invitation. Return a submitted case for correction before requiring a replacement. |
| Record postal dispatch | `ADMISSIONS_CASE_READ` and `ADMISSIONS_OFFER_POSTAL_DISPATCH` | Open the case and select **Record postage** on the current published offer. Enter the recipient and address used, the actual posting time and any tracking reference. Earlier entries remain under their original publication. |
| Read a specific report | Select its named permission, for example `ADMISSIONS_REPORT_APPLICATION_DEMAND_READ` or `ADMISSIONS_REPORT_EXECUTIVE_STATISTICS_READ`. For an authorised download, also select `ADMISSIONS_REPORT_EXPORT`. | Open **Admissions reports** and select the assigned report. Applicant registers and special-category registers each have a separate permission. |

To process withdrawals, assign **Record application withdrawal** (`ADMISSIONS_APPLICATION_WITHDRAW`) together with the appropriate general or research case-reading duty. An applicant can choose **Request withdrawal** on their application. The request appears in the authorised operator’s work queue. Open the case and use **Record withdrawal** to enter the authority. For an institutional withdrawal, record the decision directly in the case. An in-flight conversion must be reconciled with Registry. After conversion, Registry handles withdrawal from the student programme.

**Correct a decision.** Open the case and enter the supporting evidence under **Decision corrections**. The correction approver reviews the original stage and records a reason. Approval before Registry handoff reopens the applicant’s existing case, withdraws current offers, releases their places and asks the applicant to review and resubmit. A case already handed over displays **Awaiting Registry decision**. Registry opens **Admission correction reviews** in Student Records. Check the original enrolment and choose the applied programme transfer, registration amendment, student status change, or **No change required** with a reason. Finance then opens the same review in Finance and confirms the posted credit note, payment reversal, or the reason the existing account stands. Enter the ID of the applied or posted record when linking a change. Finance requires a third operator to reverse a payment after capture and reconciliation. These checks preserve the student number and the original postings. The case shows the two decisions and the applicant receives a notification when both are confirmed.

**Move to another intake.** Open an individual case, or select several cases from the Admissions work list, then choose **Move to another intake**. Select an open intake that offers the route, record the authority and review the case numbers. Check the result for each applicant. A completed move keeps the application number and past preferences. The applicant chooses from the destination catalogue and submits a fresh declaration. A pending conversion or an existing enrolment goes to Registry. Cases with a financial obligation require Finance to determine the treatment of the existing reference.


In **Application types**, select **Research-only route** on the approved research routes before applicants start. Registry and Admissions must reconcile older cases against source records before enabling research-clerk access to them. Record each migrated operator's ordinary duty, data scope and agreed exceptions using the role crosswalk in the [functional requirements](../../fresh-design/new-emhare-functional-requirements.md#331-legacy-admissions-coverage).

![Roles](images/S08-rbac-roles.jpg)

Create the staff accounts with **Core Identity → Users → Create user** (*Provision user access* wizard). Enter the person's **email** — it is also the username they sign in with:

![Provision user – identity](images/A04-core-provision-user-identity.jpg)
![Provision user – role](images/A05-core-provision-user-role.jpg)
![Provision user – review](images/A06-core-provision-user-review.jpg)

| Account (testing) | Role | Scope | Why it's needed |
|---|---|---|---|
| `admissions.officer@…` | Admissions Officer | Institution-wide | Verification, decisions, offers |
| `finance.officer@…` | Finance Officer | Institution-wide | Acts as the independent checker in this test and confirms payments |
| `academic.reviewer@…` (one per faculty) | Academic Unit Staff | **The faculty**, e.g. Faculty of Science | Academic recommendations for programmes owned by that faculty. **Create these after A.4**, because the scope list needs the faculties. |

After **Create and activate user**, the screen shows a temporary password once. Give it to the user, who sets a new password at first sign-in.

![Sign in](images/A07-sign-in.jpg)
![Update password](images/A08-first-sign-in-update-password.jpg)

> Sign out of the portal (user menu → **Sign out**) before signing in as a different user in the same browser, or use a private window. Otherwise Keycloak reports *"already authenticated as a different user"*.

### A.4 Academic structure (System admin)

**Academic Setup → Academic structure.**

**1. Hierarchy levels** (tab *Hierarchy levels* → **Create unit type**). Create them top-down; level order can't be changed later.

| Level order | Code | Name | "Units at this level may own programmes and Modules" |
|---|---|---|---|
| 1 | `FACULTY` | Faculty | **Off** (container only) |
| 2 | `DEPARTMENT` | Department | **On** (eligible owner) |

![Hierarchy levels](images/S11-hierarchy-levels.jpg)
![Create unit type](images/S12-create-unit-type.jpg)

**2. Academic units** (tab *Academic units* → **Create academic unit**). Create the faculties first, then the departments with their parent faculty.

| Unit type | Code | Name | Parent unit |
|---|---|---|---|
| Faculty | `SCI` | Faculty of Science | — |
| Faculty | `COM` | Faculty of Commerce | — |
| Department | `CS` | Department of Computer Science | SCI |
| Department | `MATH` | Department of Mathematics and Statistics | SCI |
| Department | `ACC` | Department of Accountancy | COM |

![Create academic unit](images/S13-create-academic-unit.jpg)
![Academic unit tree](images/S10-academic-units.jpg)

> Only departments (leaf units) can own programmes and modules. Academic reviewers are scoped to the **faculty** at the top of the programme's hierarchy.

Now go back to A.3 and create one Academic Unit Staff reviewer for each faculty (SCI and COM).

### A.5 Academic calendar (System admin)

**Academic Setup → Academic calendar.**

**1. Academic years** → **Create academic year**, then **Open** each one:

| Name | Start date | End date |
|---|---|---|
| 2026 Academic Year | 01/01/2026 | 31/12/2026 |
| 2027 Academic Year | 01/01/2027 | 31/12/2027 |

![Academic years](images/S20-academic-years.jpg)

**2. Period types** → **Create period type**: Code `SEMESTER`, Name *Semester*, Sort order 1.

![Period types](images/S21-period-types.jpg)

**3. Academic periods** → **Create academic period**, then **Open**. Dates must fall inside their academic year.

| Academic year | Period type | Code | Name | Start | End |
|---|---|---|---|---|---|
| 2026 Academic Year | Semester | `2026-S2` | Semester 2 | 01/07/2026 | 15/12/2026 |
| 2027 Academic Year | Semester | `2027-S1` | Semester 1 | 01/02/2027 | 30/06/2027 |

![Academic periods](images/S22-academic-periods.jpg)

The **intake** is created last (A.12), once programmes, the fee and the application route exist.

### A.6 Programme levels and types (System admin)

**Academic Setup → Programmes.**

- Tab **Programme levels → New programme level:** Code `UG`, Name *Undergraduate*, Sort order 1.
- Tab **Programme types → New programme type:**
  - `BSC` · Bachelor of Science
  - `BACC` · Bachelor of Accountancy

![Programme levels](images/S31-programme-levels.jpg)
![Programme types](images/S32-programme-types.jpg)

### A.7 Modules (System admin)

**Academic Setup → Modules → New Module**, then **Activate** each one. Curriculum approval requires **active** Modules. You can activate a programme before setting up its curriculum.

| Owning academic unit | Module code | Module name | Academic level | Credit value |
|---|---|---|---|---|
| Department of Computer Science | `CS101` | Programming Fundamentals | 1 | 12 |
| Department of Mathematics and Statistics | `MATH101` | Calculus I | 1 | 12 |
| Department of Accountancy | `ACC101` | Financial Accounting I | 1 | 12 |

![Modules](images/S34-modules.jpg)

### A.8 Programmes, curriculum and activation (System admin)

**1. Create each programme** (**Programmes → New programme**). It's saved as a **draft**.

| Owning unit | Type | Level | Code (max 5 chars) | Programme name | Award name | Min / max duration (years) |
|---|---|---|---|---|---|---|
| CS | Bachelor of Science | Undergraduate | `BSCCS` | Bachelor of Science Honours in Computer Science | BSc Hons Computer Science | 4 / 6 |
| MATH | Bachelor of Science | Undergraduate | `BSMAT` | Bachelor of Science Honours in Mathematics | BSc Hons Mathematics | 4 / 6 |
| ACC | Bachelor of Accountancy | Undergraduate | `BACC` | Bachelor of Accountancy Honours | BAcc Hons | 4 / 6 |

![Create programme](images/S33-create-programme.jpg)

**2. Activate the programme** (**Programmes →** row → **Activate**). Check the code first. Activation locks the code. Repeat steps 1 and 2 for each programme.

![Programme catalogue](images/S30-programme-catalogue.jpg)

**3. Set up the curriculum before Module registration.** You can complete admissions and student conversion first.

**Curriculum version** (**Academic Setup → Curriculum**). Select the programme, then:
1. **New version** → Version code `2026.1`, Effective from `01/01/2026` → **Create draft version**.
2. **Add Module:** the programme's module, Year of study 1, Semester 1, Requirement type *Compulsory*, Credit value 12, Minimum pass mark 50, Sort order 1.
3. **Approve curriculum.**

![Curriculum](images/S35-curriculum.jpg)

If an enrolment has no assigned curriculum, the first registration draft uses the approved version effective on the academic period start date.

### Bulk entry for college setup

Use the import action on the destination register under **Staff → Academic Setup** to enter new academic records from Excel or UTF-8 CSV. For illustrated instructions, download links for all eight templates, worked examples and common validation errors, see the [College setup and academic catalogue imports guide on shared TEST](https://events.uz.ac.zw/mhare/staff/college-setup-guide/guide.html).

1. Define the institution's hierarchy levels. Import top-level units from the academic unit tree, then open each parent to import its child units. A college is an academic unit at the configured level. The legal institution profile is maintained under **Core Identity**.
2. Create programme levels and types. Open the owning department or other eligible leaf unit to import its Modules and programmes. Use the existing catalogue forms when correcting a record.
3. Activate Modules intended for use. Create a draft programme version and attach its curriculum Modules. Activate the programme independently. Review and approve its curriculum before Module registration.
4. For each file, download the template from the destination and complete it using that destination’s codes. Select **Preview file** and review the count and sample. Select **Import records** and confirm. Look up an imported code in the catalogue before moving to the next dataset. A validation failure identifies the row and saves no part of the file. If the connection drops during confirmation, check the catalogue before retrying.

Each dataset requires its existing create permission. Preparing the catalogue does not publish an admissions intake or register students. Complete intake, admissions and finance setup separately as described below.

### A.9 Application fee (Finance – two people)

**Finance → Fee catalogue → Configure application fee.**

| Field | Value |
|---|---|
| Fee code | `UG-APPLICATION-LOCAL` |
| Fee name | Undergraduate application fee (local applicants) |
| Programme level | UG |
| Applicant category | Local |
| Amount | USD 20 |

1. The **system admin** (or a first finance officer) saves the draft.

   ![Fee catalogue](images/A01-finance-fee-catalogue-empty.jpg)
   ![Configure application fee](images/A02-finance-configure-application-fee.jpg)
   ![Draft saved](images/A03-finance-fee-draft-saved.jpg)
2. For the independent-checker path in this guide, a different authorised Finance officer signs in and selects **Verify and activate**.

   ![Activate](images/A09-finance-activate-fee.jpg)
   ![Fee active](images/A10-finance-fee-active.jpg)

### A.10 Application route (System admin)

**Admissions → Application types.**

**Delete** removes an unused type from the register. Its code stays reserved. If an application, fee, admission cycle or entry requirement has ever used the type, choose **Archive** instead. This stops new applications and preserves existing records. Select **Archived** in the status filter to view them. To pause applications temporarily, deactivate the type under **Configure**.

1. On **UNDERGRAD** select **Edit**: under **Fee structure**, choose `UG-APPLICATION-LOCAL`, enter a change reason (at least 10 characters) and save. Leave the type inactive for now.

   ![Application types](images/A11-application-types-register.jpg)
   ![Link fee](images/A12-application-type-link-fee.jpg)
2. On **UNDERGRAD** select **Configure:**
   - Under **Eligible Programmes**, choose **Undergraduate** in **Programme levels**. Newly active undergraduate programmes qualify automatically. To offer only BSCCS, BSMAT and BACC in this intake, choose those three under **Specific Programmes** in the intake.
   - **Programme types** and **Academic units** add more matches. A faculty includes its departments. Choosing both Undergraduate and a faculty includes postgraduate programmes in that faculty too. A priced route must cover a single programme level.
   - Use **Include individual programmes** to add exceptions. **Exclude programmes** overrides every inclusion. Expand the count to see up to 25 matches. Applicants can choose only programmes on offer in their intake. Existing drafts retain their original choices.
   - **Governed application sections:** keep the seeded sections. Applicant details, Next of kin (min 1), Qualifications (min 1), Programme choices (min 1), Supporting documents (min 0), Application fee and Review and declaration are all required.
   - **Supporting documents** (**Add document**). At least one required document is needed before activation:

     | Document code | Applicant-facing name | Capture section | Applicant categories | Required |
     |---|---|---|---|---|
     | `NATIONAL_ID` | National ID | Personal Details | Local | Yes |
     | `BIRTH_CERTIFICATE` | Birth Certificate | Personal Details | Local | Yes |
     | `PASSPORT` | Passport | Personal Details | SADC, International | Yes |
   - **Fee policy:** confirm the linked fee ("Finance fee structure linked"), or **Record fee-free decision** with a reason.
   - Enter a change reason and select **Save route configuration**, then **Activate application route**.

   ![Route programmes and sections](images/S40-route-programmes-sections.jpg)
   ![Route documents](images/S41-route-documents.jpg)
   ![Fee policy and activation](images/A14-route-fee-policy-activate.jpg)

### A.11 Programme entry requirements (System admin)

**Admissions → Programme requirements → Add programme requirement**, then **Approve requirements**. Every programme on the route needs an approved set. Otherwise its applicants come back as *"No approved requirement set applies"*.

When programmes share criteria, choose an approved version from the same application route and academic unit. Review its subject and alternative-entry rules, enter the new version and effective date, and save the draft. Its detail page links to the source and shows which rule groups changed. Approve the draft before using it in an intake.

A **Weighted** subject contributes its passing points multiplied by the configured reporting weight to the selection schedule. Use **Compulsory** for a subject the applicant must pass. A repeated subject contributes once, using its latest recorded result.

![Requirements – empty](images/A15-programme-requirements-empty.jpg)
![New requirement](images/A16-programme-requirement-new-form.jpg)

| Programme | Version code | Intake scope | Effective from | Min total points | Baseline passes | Subject rule |
|---|---|---|---|---|---|---|
| BSCCS | `BSCCS-UG-2026.1` | All intakes | today | 8 | English, Mathematics | A Level · Mathematics · Compulsory · min grade C |
| BSMAT | `BSMAT-UG-2026.1` | All intakes | today | 10 | English, Mathematics | A Level · Mathematics · Compulsory · min grade B |
| BACC | `BACC-UG-2026.1` | All intakes | today | 6 | English, Mathematics | — |

![Subject rules and points](images/A17-programme-requirement-subject-rules.jpg)
![Draft saved](images/A18-programme-requirement-draft-saved.jpg)
![Approve](images/A19-programme-requirement-approve-confirm.jpg)
![Approved](images/A20-programme-requirement-approved.jpg)

> - Tick the checkbox **itself**; clicking the label doesn't toggle it.
> - Check the summary card **before** approving. Drafts can't be edited or deleted, so a mistake means saving a new version (e.g. `.2`) and approving that one.
> - A Level points come from the applicant's verified A Level results (A=5, B=4, C=3, D=2, E=1). In testing, three principal subjects graded A, B and B gave 13 points.
> - Set *Effective from* on or before the day applications will be assessed. A version that only takes effect in the future isn't used.

Applicants enter a mobile number, work telephone and postal address for each referee where available. A telephone number already used by another current referee on the application must be corrected before saving. The Referees section shows how many current nominees have been invited and how many qualifying responses have been received. Resending to the same nominee does not increase either count. Use **Withdraw nomination** on a draft to remove a referee from that count. If you nominate that contact again, they must respond to the new invitation.

For a route that requires references, enable **Require a confidential reference letter** in **Application Types** if each referee must also supply a file. This setting applies when the applicant creates a draft. The referee uploads the file from their invitation. The applicant sees the review outcome and any need for a replacement.

### A.12 Create and open the intake (System admin)

[Illustrated staff guide to setting up an intake and adding programmes](../../apps/admin-portal/public/intake-setup-guide/guide.html) · [Download the PDF](../../apps/admin-portal/public/intake-setup-guide/guide.pdf). The guide covers route mappings, adding to an existing draft and verifying the open intake.

**Academic Setup → Academic calendar → Intakes → Create intake.** The setup wizard has five stages, and each must be complete before the next.

| Stage | Field | Value used in testing |
|---|---|---|
| 1. Intake details | Academic year | 2026 Academic Year (must be **open**) |
| | Intake code / Applicant-facing name | `DEC-2026` / December 2026 Intake |
| | Applications open / close | 01/11/2026 – 30/11/2026 (inside the academic year) |
| | Offer acceptance deadline | 07/12/2026 |
| | Registration / Orientation / Commencement date | 10/12/2026 / 11/12/2026 / 14/12/2026 |
| | Maximum Programme choices | 3 |
| 2. Programme eligibility | Programme Levels | UG · Undergraduate |
| | Specific Programmes | Search by code or name across all pages. Select individual programmes, a page, or all matches. An empty selection includes all active programmes in the level. |
| 3. Routes and fees | UNDERGRAD route | Must show **ACTIVE** with the `UG-APPLICATION-LOCAL` fee (A.10) |
| 4. Programme quotas | Total / reserved capacity | Enter capacity for programmes that can receive automatic reassignment. Zero leaves the programme available for original applications. |
| 5. Review and open | Opening reason | e.g. "December 2026 undergraduate intake approved by Senate." |

At **Review and open**, select **Save draft** or **Create and open intake**. For an existing draft, select **Save and open intake**. The intake list shows **OPEN** with the application window.

![Intakes](images/S23-intakes.jpg)
![Intake details](images/S24-intake-details.jpg)

> Once opened, the academic year, intake code and programme eligibility are locked. Dates can still be corrected through **Edit**, with a change reason.

### A.13 Final checks before applicants arrive

- [ ] Signed in as each staff account at least once (password changed).
- [ ] Institution profile: real registrar name, logo and signature uploaded, bank accounts correct.
- [ ] Faculties and departments active; one academic reviewer per faculty.
- [ ] Academic year and current semester **open**.
- [ ] Every eligible programme **ACTIVE**. Curriculum approval can follow admissions.
- [ ] Application fee **active** and linked; the UNDERGRAD route **active** with its programmes and documents.
- [ ] An **approved** entry requirement set for every programme.
- [ ] Intake **OPEN**, and today falls inside its application window.
- [ ] Applicant portal → **Start application** lists the route and the intake ("3 eligible Programmes · up to 3 choices").
- [ ] Email arrives in Mailpit (or the real mailbox) when an applicant registers.
- [ ] *(Production only)* SMTP points to the real mail server, `KEYCLOAK_PUBLIC_URL` is the public Keycloak URL, and the admissions service client credentials are configured (see README → *Background service credentials*).
- [ ] *(Optional, for complete offer letters)* Finance has published the tuition and other fee structures, so the letter's fee table isn't blank.

---

## 4. Part B – Applying (Applicant)

### B.1 Create an account and verify the email

1. Open the applicant portal and select **Create account**.

   ![Applicant landing page](images/B01-applicant-landing.jpg)
2. Enter your email, first name and last name, then **Register**.

   ![Register](images/B02-register.jpg)
3. Open the verification email and select **Link to e-mail address verification**. The link expires in 5 minutes.

   ![Verify email](images/B03-verify-email-sent.jpg)
   ![Verification email](images/B04-mailpit-verify-email.jpg)
4. Set your password when prompted.

> If the link fails or expires before the password is set, use **Forgot Password?** on the sign-in page to receive a new link.
>
> ![Sign in](images/B05-sign-in.jpg) ![Forgot password](images/B06-forgot-password.jpg)

### B.2 Start the application

1. Select **Start application**. Choose the applicant category (*Local applicant*), the application type and the intake. A note shows when an application fee is required. Select **Create draft**.

   ![Applicant home](images/B07-applicant-home-empty.jpg)
   ![Application route](images/B08-application-route.jpg)
2. The application number (e.g. `EMH-DEC-2026-00000021`) is shown at the top. Work is saved step by step, so you can return later.

### B.3 Applicant details

1. Upload your **National ID** and **Birth Certificate** (PDF, JPEG or PNG, up to 10 MB). Uploading starts immediately.

   ![Identity documents](images/B09-identity-documents.jpg)
2. eMhare reads the documents and pre-fills details such as date of birth and gender. **Check every pre-filled value.** If reading takes longer than expected you can carry on typing.

   ![OCR pre-filled details](images/B10-ocr-prefilled-details.jpg)
3. Complete the title, national ID number, country of residence, nationality, phone and residential address, then **Save and next**.

   ![Contact details](images/B11-contact-details.jpg)

Record University employment and dependency separately. Supply the employment code if either applies and the relationship if the applicant is a dependant. Enter any support the applicant needs, including when they have no declared disability. The case displays age at application.

For an employment record, save the employer and position, then attach its work experience document. Admissions can open the file from that employer on the current application and record a verification decision.

### B.4 Next of kin

Enter the full name, relationship and phone number (required), and optionally mark the primary contact. Missing fields are highlighted.

![Next of kin](images/B12-next-of-kin.jpg)
![Validation](images/B13-validation-error.jpg)

### B.5 Qualifications

Use **Schools attended → Add school** for each school. Select its country and the attendance dates. Leave the end date blank for a current school. Enter each examination sitting separately, even when the examination centre was the same school. The latest recorded A Level attempt for a repeated subject determines the counted grade. The applicant and the reviewer can see which earlier results were excluded.

1. Choose **O Level** and upload the results slip. Subjects and grades are proposed from the slip. Check them, add the school and candidate number, and select **Save**.

   ![Qualifications](images/B14-qualifications-empty.jpg)
   ![O Level read from slip](images/B15-o-level-ocr.jpg)
   ![O Level saved](images/B16-o-level-saved.jpg)
2. Select **Add another qualification** → **A Level**, upload the slip, and enter each subject and grade. Mark principal subjects. A-Level subjects may not be read automatically (O-5).

   ![A Level entry](images/B17-a-level-ocr-partial.jpg)
   ![Qualifications saved](images/B18-qualifications-saved.jpg)

### B.6 Programme choices

Pick up to three programmes **in order of preference**. The order matters, because Admissions considers your first eligible choice first.

![Programme list](images/B19-programme-choices-list.jpg)
![Ranked choices](images/B20-programme-choices-ranked.jpg)

### B.7 Application fee

The fee step shows the amount, currency and Finance payment reference. For a bank transfer, quote that reference and upload the deposit slip under **Proof of payment**. When Finance enables EcoCash, the same step offers **Pay with EcoCash** and **Check EcoCash payment**.

![Application fee](images/B21-application-fee.jpg)
![Proof uploaded](images/B22-proof-of-payment-uploaded.jpg)

You can submit while Finance checks your uploaded bank receipt. If Finance has rejected the receipt, upload a replacement. For an online payment without uploaded proof, wait for confirmation. An authorised waiver or override also clears this step. A fee-free route skips it.

### B.8 Review, declaration and submission

1. Review every section and preview each uploaded file.

   ![Review](images/B23-review-overview.jpg)
2. Once all required sections are complete, select **Accept declaration**, then **Submit application** and confirm. You can't edit the application after submitting.

   ![Declaration](images/B24-declaration.jpg)
   ![Submit confirmation](images/B25-submit-confirm.jpg)
   ![Submitted](images/B26-submitted.jpg)
3. Your dashboard shows the status, payment and document progress. You receive emails when the application is submitted, when payment is confirmed, when documents are needed, and when an offer is made.

   ![Dashboard after submission](images/B27-applicant-dashboard-submitted.jpg)

### B.9 Replacing a rejected document

If Admissions rejects a document, you receive an email with the reason, and the dashboard shows **replacement required**.

![Replacement required](images/B28-dashboard-replacement-required.jpg)

Open the application. The rejected document shows **Rejected – replace this file** with the reason underneath. Upload the corrected file; other fields stay locked.

![Replace rejected document](images/B29-rejected-document-replace.jpg)
![Replacement uploaded](images/B30-replacement-uploaded.jpg)

---

### Changing preferences after confirmation

Admissions configures **Programme choice-change period** in the intake editor. An applicant with a confirmed, undecided case can choose **Request a choice change**, revise the ranks and entry preferences, and submit a reason. A reviewer with **Review applicant choice changes** and the relevant case scope opens the request from their workflow queue. Check the original and requested lists before approving or rejecting. Approval sends the revised choices back through eligibility.

### Verifying a returning student

On **Student conversion operations**, Registry reviews applicants who declared earlier study or already have a student account. Check the historical identity, enter the permanent registration number and record the evidence reviewed. A mismatched account or a conflicting current enrolment keeps the case pending. When the match is verified, the original number and Finance account are used for the new enrolment. This queue handles an existing accepted application. The rollout allows one non-deleted application per applicant account. If an applicant already has a case, look it up before advising them to apply.


## 5. Part C – Confirming the application fee (Finance)

### EcoCash and fee receipts

On the **Application fee** step, enter the EcoCash mobile number, check the amount and currency, and choose **Pay with EcoCash**. Approve the prompt on the phone. If confirmation takes time, return to the same step and choose **Check EcoCash payment**. The last four digits identify the pending attempt. After a confirmed payment, **Download fee receipt** retrieves the stored PDF. If it is still being prepared, use the same button again. A confirmed ZWG fee awaits an effective rate before Finance can clear it for review.

Finance enables this method on the Finance service with `ECOCASH_ENABLED` and `ECOCASH_CURRENCIES`. Supply the assigned Basic username and password, merchant code, merchant PIN, merchant number, terminal ID, location, super-merchant name and merchant name through the service’s secret configuration. The default base URL is the EcoCash sandbox. Use the production base URL issued to the institution after merchant acceptance. A missing merchant setting keeps the payment method unavailable. [EcoCash Online Payments contract](https://developers.ecocash.co.zw/docs/online-payments)

### Bank evidence

The applicant's proof of payment is held against the Finance payment reference. Once Finance confirms the payment, the fee is **cleared**. Admissions can then review the submitted case. The applicant does not need to submit again.

Open **Finance → Application fee payments** and find the exact Finance reference. Billing staff with payment-reference read access can inspect its amount, currency and status. Accounts staff with payment confirmation access can also enter the amount, currency, transaction reference and posting time from the bank statement. Choose **Confirm bank payment** after matching the statement. The fee remains uncleared while its exchange rate is missing.

The same page lists unresolved EcoCash attempts with the last four digits of the payer’s number. Choose **Check with EcoCash** to query the original charge. A conflicting settlement remains visible for Accounts to investigate using the displayed correlator and provider reference. An uploaded slip on its own does not confirm settlement.

---

## 6. Part D – Verifying an application (Admissions officer)

### D.1 Work queue

**Admissions → Admissions workflow** lists rolling cases with points, payment status and stage. Select **Open**.

![Admissions queue](images/C01-admissions-queue.jpg)

The case page shows the **Current Admissions action**, review readiness and the workflow timeline (Verification → Eligibility → Academic review → Decision → Offer → Response).

If you can read and confirm Finance payments, select **Verify payment** beside the payment status. The application number appears once in the page heading. Review any visible proof, then match the bank statement and choose **Confirm bank payment**. For a pending EcoCash attempt, choose **Check with EcoCash** to check the existing charge. The case refreshes after confirmation. If Finance has confirmed payment and the case still shows **Payment pending**, select **Refresh** to check for clearance.

![Case – verification](images/C02-case-verification.jpg)

### D.2 Verify qualification sittings

Under **Academic evidence**, compare each sitting with the uploaded slip, then select **Verify qualification** and add a note. Use **Reject qualification** if the results don't match.

![Academic evidence](images/C03-academic-evidence.jpg)
![Verify qualification](images/C04-verify-qualification-dialog.jpg)
![Qualifications verified](images/C05-qualifications-verified.jpg)

### D.3 Verify or reject documents

In the **Documents** panel, select each document to preview it inline. Then:

- **Verify**, with an optional comment, or
- **Reject**, with a reason the applicant will see (e.g. *"The certificate is not certified. Please upload a certified copy…"*).

![Document preview](images/C06-document-preview.jpg)
![Reject with reason](images/C07-reject-document-reason.jpg)
![Replacement requested](images/C08-replacement-requested.jpg)

When the applicant uploads a replacement, it appears as *Pending*. Verify it the same way.

### D.4 Eligibility

When the last check clears, eligibility runs automatically. Each choice shows *Eligible*, *Ineligible* (with the unmet requirements) or *Requires review*. The first eligible choice moves to academic review with its owning faculty.

![Eligible – academic review](images/C09-eligible-academic-review.jpg)

Ineligible first choice (scenario S-2): BSMAT failed on points and the Mathematics grade, so the case moved to BSCCS.

![Ineligible first choice](images/E01-ineligible-first-choice-case.jpg)
![Choice fall-through](images/E02-choice-fallthrough.jpg)

If a case shows *Requires review / No approved requirement set applies*, the programme has no approved requirement set. Approve one (A.4) and select **Recalculate eligibility**.

---

## 7. Part E – Academic recommendation (Academic reviewer)

1. The reviewer signs in and opens the case from **Admissions workflow** (cases are scoped to the reviewer's faculty).

   ![Reviewer queue](images/D01-reviewer-queue.jpg)
   ![Reviewer case](images/D02-reviewer-case.jpg)
2. Select **Record recommendation**, choose *Recommend admission* or *Recommend rejection*, then record the academic reason.

   ![Select recommendation](images/D03-recommendation-select.jpg)
   ![Academic reason](images/D04-recommendation-reason.jpg)
   ![Recommendation recorded](images/D05-recommendation-recorded.jpg)

---

## 8. Part F – Decision, offer letter and publication (Admissions officer)

1. **Record final decision:** choose *Admit*, or *Reject and continue to next eligible choice*, and give the reason.

   ![Decision step](images/C10-decision-step.jpg)
   ![Final decision](images/C11-final-decision-admit.jpg)
   ![Decision reason](images/C12-decision-reason.jpg)
2. Admitting creates a **draft offer** (e.g. `OFR-DEC-2026-00000002`).

   ![Admitted – draft offer](images/C13-admitted-draft-offer.jpg)
   Calendar staff can open a saved intake and select **Programme date exceptions**. Choose the programme and enter only the registration, orientation or commencement dates that differ. Clear a field to restore its intake date. A saved change applies to subsequently generated letters.
3. **Edit offer terms → Save terms.** Do this even when the defaults (*Firm*, no conditions) are right. Otherwise letter generation fails with *"Complete offer terms are required"* (O-6). For a conditional offer, enter one condition per line. Set a due date where applicable. After publication, use **Verify condition** to record the evidence checked or **Waive condition** to record the authority and reason. Conversion waits for all required conditions.

   ![Offer terms](images/C14-offer-terms.jpg)
   ![Error if terms not saved](images/C15-offer-terms-required-error.jpg)
4. **Generate and preview offer letter.** Check that the PDF shows the applicant’s name followed by the registration number in parentheses.

   ![Letter generated](images/C16-offer-letter-generated.jpg)
   ![Offer letter PDF](images/C17-offer-letter-pdf.jpg)
5. **Publish and send.** The offer appears in the applicant portal. The email has no attachments. The letter remains available to authorised staff.

   ![Publish confirmation](images/C18-publish-confirm.jpg)
   ![Offer published](images/C19-offer-published.jpg)

---

## 9. Part G – Accepting or declining an offer (Applicant)

1. The offer appears under **Admission offers**, with the response deadline and commencement date. The registration number appears in parentheses after your name. If you declared prior study, Registry may need to verify your number first.

   ![Offer received](images/B31-applicant-offer-received.jpg)
2. **Accept offer** → confirm. The response is permanent, and student registration starts automatically.

   ![Accept confirmation](images/B32-accept-offer-confirm.jpg)
   ![Offer accepted](images/B33-offer-accepted.jpg)
3. Within seconds the card shows **Student registration complete** with the student number (e.g. `R260001E`). Student portal access is then active.

   ![Student registration complete](images/B34-student-registration-complete.jpg)

To **decline**, select **Decline**, optionally add a note for Admissions, and confirm. The place is released.

![Offer to decline](images/E03-second-offer-received.jpg)
![Decline confirmation](images/E04-decline-offer-confirm.jpg)
![Offer declined](images/E05-offer-declined.jpg)

---

## 10. Test scenarios and results

| ID | Scenario | Data | Expected result | Result |
|---|---|---|---|---|
| S-1 | Happy path: register → apply → pay by bank → submit → verify → eligible first choice → recommend → admit → offer → accept → student | Tendai Moyo, EMH-DEC-2026-00000021; A Level Maths A, Physics B, Chemistry B (13 pts); choices BSCCS, BSMAT, BACC | All three choices eligible; BSCCS reviewed by Science; offer OFR-DEC-2026-00000002 accepted; student R260001E | **Pass** after fixes F-1 to F-5 |
| S-2 | Ineligible first choice falls through; applicant declines | Chipo Ncube, EMH-DEC-2026-00000041; Maths C, Physics C, Chemistry D (8 pts); choices BSMAT, BSCCS | BSMAT ineligible (points, Maths grade); BSCCS reviewed; offer OFR-DEC-2026-00000003 declined | **Pass** after fix F-7 |
| S-3 | Email verification interrupted; recovery via *Forgot password* | Tendai | Account usable after reset link | **Pass** |
| S-4 | Required-field validation | Next of kin without phone | Field highlighted; step not saved | **Pass** |
| S-5 | Document rejected → applicant replaces → re-verified | Tendai's birth certificate | Reason emailed and shown; replacement accepted; case advances | **Pass** after fix F-2 |
| S-6 | Proof of payment chosen while the step is still loading | Tendai, Chipo | File uploads once the page is idle | **Pass** after fix F-3 |
| S-7 | Offer letter generated by an admissions officer (not admin) | Tendai | PDF stored and previewable | **Pass** after fix F-5 |
| S-8 | Four-eyes fee activation | Fee drafted by one user, activated by another | Same user can't activate | **Pass** |
| S-9 | Emails at each stage | Mailpit | Submitted, payment confirmed, documents required, offer (with PDF), response recorded | **Pass** |
| — | Not tested | Duplicate national ID, return-to-draft/correction request, payment waiver, card payment, international applicants, batch offer printing, offer expiry | — | Not run |

## 11. Defects found and fixed during testing

All fixes are covered by automated tests. Results after the fixes: admissions service 912 tests, core identity 212, service foundation, and applicant portal 190 — all passing.

| ID | Defect | Impact | Fix |
|---|---|---|---|
| F-1 | Requirement sets saved for **all intakes** never matched an application, because every application has an intake | Every choice showed *No approved requirement set applies* and needed manual resolution | New evaluation query matches intake-bound **and** all-intake sets, preferring intake-bound (`AdmissionRequirementSetRepository.findApprovedApplicableForUpdate`). The approval-time retirement query is unchanged. |
| F-2 | Applicant couldn't replace a rejected document after submission (uploader disabled), and the rejection reason wasn't shown in the portal | Document-rejection path was a dead end | Uploader enabled for rejected evidence while the application is *Submitted*; reason shown under the document |
| F-3 | Proof of payment selected while the step was still loading was silently dropped | Applicant believes the proof was uploaded | Upload waits until the page is idle; a failed file isn't retried in a loop |
| F-4 | After a replacement upload, the old rejection reason stayed on screen | Confusing | Reason cleared locally on upload |
| F-5 | Offer letter generation failed for admissions officers (403 from Core Identity, shown as "Core Identity is unavailable") | Only system admins could generate letters | New read-only permission `CORE_INSTITUTION_READ` (migration V10) for System Admin and Admissions Officer; maintaining the profile still needs `CORE_INSTITUTION_MANAGE` |
| F-6 | Requirement-set approval and eligibility used inconsistent intake rules | — | Covered by F-1 |
| F-7 | Applications stuck at *"Review starts automatically"* after the last verification: the event-driven advance called Academic Setup without a token (401) and the message was dead-lettered | Every fully verified application would stall | Service-account client per ADR 0015:<br/>• `academic-setup-background` client group;<br/>• `OAuth2AuthorizedClientManager` that works outside HTTP requests;<br/>• Keycloak client `emhare-admissions-service` (`make keycloak-provisioner-config`);<br/>• `KC_HOSTNAME` pinned so service tokens carry the same issuer as user tokens;<br/>• settings enabled for admissions in Docker. |

Earlier in the same testing cycle (before this manual) further fixes were made to:
- application-type versioning;
- intake academic-year filtering;
- service call timeouts;
- offer-letter failure handling;
- gateway 503/504 mapping;
- required Title and year grouping;
- Keycloak realm-role synchronisation.

## 12. Open issues before go-live

**Blockers**

| ID | Issue | Recommendation |
|---|---|---|
| O-1 | Original exercise required API confirmation. | The staff portal now supports bank-statement reconciliation in **Application fee payments**. Validate the local proof-review procedure at acceptance. |
| O-2 | Card payments (CBZ iVeri) not configured | Obtain merchant credentials, or launch with bank transfer only (with O-1 built) |
| O-3 | Fix F-7 is only switched on for the Docker runtime; the local `make up` runtime and production need `EMHARE_CLIENT_CREDENTIALS_ENABLED`, `EMHARE_CLIENT_CREDENTIALS_GROUP_NAMES=academic-setup-background`, `EMHARE_SERVICE_TOKEN_URI` and `ADMISSIONS_SERVICE_CLIENT_SECRET` for the admissions service | Add to deployment configuration; check other event listeners for the same token gap |
| O-4 | Only the Faculty of Science has an academic reviewer | Provision reviewers for every owning faculty (e.g. Commerce for BACC) |

**Should fix**

| ID | Issue |
|---|---|
| O-5 | A-Level subjects and grades aren't read from the slip (O-Level works; one O-Level subject, Accounting, was missed) |
| O-6 | *Generate offer letter* is available before terms are saved, and the default terms aren't saved automatically |
| O-7 | Offer letter: the fee table is blank until Finance publishes tuition fees, and the signatory shows "Registrar" (registrar name not set in the institution profile) |
| O-8 | The dashboard previously described all payments as online. Verify the updated pending payment message with bank evidence in TEST. |
| O-9 | Temporary staff passwords are shown on screen only, not emailed |
| O-10 | API errors for wrong methods or missing parameters return 500 instead of 405/400 |
| O-11 | Finance user's Operations home shows red "Metrics not available … 403" cards with raw API URLs for modules they can't access ([screenshot](images/F01-finance-home-403-cards.jpg)) |
| O-12 | Programme requirement checkboxes: clicking the label doesn't toggle the box; requirement drafts can't be edited or discarded |
| O-13 | Breadcrumbs show raw UUIDs on case and requirement detail pages |
| O-14 | Documents-required email shows the raw code `BIRTH_CERTIFICATE` and ends with ".." |
| O-15 | Staff sign-in page offers "New user? Register" (shared Keycloak client with applicants) |
| O-16 | Application fee column overlaps "Additional sections" on Application types |
| O-17 | Signing in as a different user in the same browser fails with *"You are already authenticated as different user"*; staff must sign out first (see §13) |
| O-18 | "Qualifications: 2 of 1 required record(s) captured" wording |

## 13. Troubleshooting

| Symptom | Cause | What to do |
|---|---|---|
| *"You are already authenticated as different user"* ([screenshot](images/T01-already-authenticated-error.jpg)) | Another account is signed in on the same browser | Sign out from the portal's user menu (or use a private window), then sign in again |
| Verification link expired or password not set | 5-minute link expiry or interrupted flow | Use **Forgot Password?** on the sign-in page |
| Case stuck at *"Review starts automatically"* with everything verified | Background service credentials missing (O-3) | Check admissions logs for *"Academic Setup is unavailable"*; configure credentials; re-drive the dead-lettered `admissions.document-verification-changed.v1` message |
| *Requires review – No approved requirement set applies* | Programme has no approved requirement set | Approve one (A.4), then **Recalculate eligibility** |
| *Offer letter could not be generated – complete offer terms are required* | Terms not saved | **Edit offer terms → Save terms**, then generate |
| *Applicant application unavailable* right after a deployment | Gateway hasn't yet discovered the restarted service | Wait 30 seconds and refresh |

## 14. Appendix – Test environment and data

- Runtime: `make up-docker`.
  - Admin portal: http://localhost:3100
  - Applicant portal: http://localhost:3001
  - Gateway: http://localhost:8080
  - Keycloak: http://localhost:8099
  - Mailpit: http://localhost:8025
- Intake: DEC-2026 (2026 academic year, 1–30 November 2026, undergraduate).
- Programmes: BSCCS (Dept. of Computer Science, Faculty of Science), BSMAT (Dept. of Mathematics and Statistics, Faculty of Science), BACC (Dept. of Accountancy, Faculty of Commerce).
- Accounts (all `@example.test`; passwords are kept outside the repository):
  - `admissions.officer`
  - `finance.officer`
  - `academic.reviewer` (Faculty of Science)
  - applicants `tendai.moyo` and `chipo.ncube`
- Specimen documents were generated for each applicant: national ID, birth certificate, O and A Level slips, and a bank deposit slip.
