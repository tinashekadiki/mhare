# eMhare AI Coding Assistant Instructions

Author: Tinashe K

## Project Context

eMhare is being rebuilt fresh from the legacy `emhare_2_9` CakePHP application. The legacy checkout is a requirements baseline only; do not continue the new system in CakePHP.

Before implementing code, read these files:

- `fresh-design/adrs/README.md`
- `fresh-design/new-emhare-functional-requirements.md`
- `fresh-design/core-and-admissions-data-model.md`
- `fresh-design/legacy-requirements-and-data-model.md`

The legacy checkout at `sparse-emhare/` is read-only reference material unless explicitly instructed otherwise.

## Binding Architecture Decisions

- eMhare is single-institution. Do not add multi-tenancy or repeated `institution_id` ownership columns.
- The system is split into services, not a modular monolith.
- Preserve original legacy-baseline requirements unless an accepted ADR explicitly supersedes them.
- Use `Module` terminology, not `Course`, except in migration mappings and legacy extraction notes.
- Applicants must sign up or log in before applying.
- One applicant may have at most one application per intake. Use only the application number as the Admissions reference on all staff and applicant screens, search results, reports, downloads, letters and notifications. Keep the applicant number internal. If no application exists, omit the reference.
- Application fees are required where configured; fee-required applications cannot enter review, evaluation, or selection without confirmed payment or authorised waiver.
- Admissions rules use relational tables plus small versioned `jsonb` rule expressions for advanced local cases.
- Official outputs must be generated and stored as documents, not browser print pages.
- Object storage must use the S3-compatible API. RustFS is the default self-hosted reference implementation; Garage is an approved alternative.

## Approved Technology Stack

- Backend: Java, Spring Boot 4.x, Maven.
- API: REST with OpenAPI documentation.
- Gateway: Spring Cloud Gateway.
- Auth: Keycloak with OpenID Connect and OAuth 2.0.
- Authorization: Spring Security OAuth2 Resource Server plus local RBAC and workflow permissions.
- Database: PostgreSQL 18.
- Persistence: Spring Data JPA, Hibernate ORM, Hibernate Envers.
- Migrations: Flyway Community with service-owned migration history.
- Messaging: RabbitMQ with transactional outbox/inbox tables.
- Cache and rate limits: Valkey.
- Frontend: TypeScript, Vue 3, Nuxt 4, Nuxt UI, Tailwind CSS, Pinia where needed.
- Reports and PDFs: JasperReports Library and Apache PDFBox.
- Testing: JUnit 5, Spring Boot Test, Testcontainers, Playwright, and contract tests.
- Observability: OpenTelemetry, Prometheus-compatible metrics, Grafana dashboards, structured JSON logs.
- Packaging: OCI containers. Use Docker Compose or Podman Compose for local development.

## Service Split

Expected services are:

- Core and Identity
- Academic Setup
- Admissions
- Finance
- Student Records and Registration
- Assessment and Results
- Exams and Timetabling
- Accommodation
- Dining
- Documents and Reporting
- Notifications

Keep each service's database private to that service. Cross-service access must use APIs, events, or reporting projections.

## Database Rules

- Always create migrations for database changes.
- Never edit an existing migration. Create a new migration to fix or evolve schema.
- Run `mvn flyway:info` before migration work once a service exists and database configuration is available.
- Every business table must include:
  - `id`
  - `created_at`
  - `updated_at`
  - `created_by_user_id`
  - `modified_by_user_id`
  - `deleted_at`
  - `deleted_by_user_id`
  - `version`
- Every business entity must have a Hibernate Envers audit table named `<table_name>_aud`.
- Use `version` for optimistic locking.
- Use soft delete for business records unless an ADR or explicit requirement says otherwise.
- Prefer UUID identifiers for new business entities.
- Store advanced admissions rules in PostgreSQL `jsonb` only where relational requirement tables are not expressive enough.

## Finance And Currency Rules

- Transaction base currency is USD.
- ZWG transactions must use the available effective exchange rate.
- If no effective rate exists, do not hardcode `1`; leave the transaction unrated until a valid rate is captured.
- Finance remains the source of truth for payment details, receipts, exchange rates, and posting.

## Frontend Rules

- Prefer UZ colours for UI components.
- Use common/shared components rather than app-specific duplicates.
- Use SweetAlert modals instead of JavaScript `alert` or `confirm`.
- Do not import `useRuntimeConfig`.
- Use `Module` in user-facing labels, not `Course`.
- Build operational screens first, not marketing pages.
- Keep forms dense, clear, and suitable for repeated administrative use.
- No AI slop in screens or mockups. Use short, specific labels. Remove filler, repeated headings, redundant counters and explanations of obvious controls.
- Put optional guidance behind an accessible info icon next to the relevant field or action. Show the tooltip on hover, keyboard focus or tap. Keep validation errors and essential warnings visible.
- Use the standard shared table layout. When a row or action group has more than three actions, keep the primary actions visible and put the rest in a labelled More (…) menu. Count the More icon toward the three visible controls.
- Make approval mockups interactive. Include creation, line items and the actions under review so users can try the workflow before approving it.

## System-wide report standard

- Every existing and future staff report in every module, including Finance and background reports, follows **Generate → Preview → Download**. Use the shared portal-shell `EmhareReportPage`, `useReportRuns` and `EmhareReportPreview` at `/operations/report-preview`. Filter first and start only on explicit Generate. Show the generated PDF with pagination and zoom before offering CSV, Excel (.xlsx) or PDF in the Download dialog. Keep read-only permissions intact.
- Use one requester-scoped task per run. Check the owning service's current permissions and data scope before generating or retrieving files. Freeze rows, totals, filter labels and generation time once. Generate every format from that snapshot. Never rerun a live query when reopening a preview or choosing another format.
- Progress must reflect measured work or confirmed server milestones, including loading the preview. Never simulate it with timers. Let staff leave, resume from Tasks or Recent reports, and retry failures. A transient polling error must recheck the same job. Completed reports always reopen Preview. Never expose direct download shortcuts in Tasks.
- Use the shared `ReportHeader`, `ReportWorkbook.write` and `ReportPdf.write` for Excel and PDF. Match the first PDF page in Excel. Place the eMhare wordmark, vertical divider and UZ crest with university caption on the left, using the same source assets, point sizes, proportions and spacing. Right-align the title and reporting period or snapshot date above the gold and navy rule. Put the Harare generation time in the footer. Include the selected Unit tree from parent to child and programme code and name when selected. Resolve labels before saving a run. Keep CSV a plain machine-readable table and guard against spreadsheet formulas. Freeze and repeat headings in Excel. When a PDF includes a signature panel, use the same signatories, roles, names and designations in Excel. Leave room for handwritten names where applicable, signatures and dates. Show the panel once, after the last record and outside filters and repeated headings. Keep unsigned reports and CSV free of signing panels.
- Register every report with its module, provide the shared history and task links, and verify authorisation, retry, snapshot consistency, all three actual files and the browser flow. Dedicated official documents keep their own templates and workflows.

## Report PDF Standard

- Use the shared `libraries/report-pdf` writer (`ReportHeader` and `ReportPdf.write`) for every existing and future report PDF, including background exports. Use A4 portrait only when the table fits comfortably. Switch to A4 landscape for wide tables before reducing legibility. Keep report data, calculations, permissions and storage in the owning service.
- Render report data in proper tables with one row per record, aligned columns and repeated column headings. Never stack labelled record details, cards or paragraphs in place of a table. Wrap long values inside cells without clipping. Use the shared table writer for the detailed application register in landscape. Group personal details in one applicant column. Include each application’s O Level, A Level and other captured qualifications by sitting with subjects, grades and recorded marks. Preserve repeat sittings and zero marks.
- Apply this layout only to reports. Offer letters (including merged exports), receipts, statements, transcripts, result slips, identity cards, certificates and other dedicated documents keep their own templates. Keep CSV and spreadsheet exports usable as data.
- Use the UZ crest, University of Zimbabwe, the report name, and the actual reporting period or an “As at” snapshot date. Show relevant filters with readable labels. Repeat a compact header and the table headings on continuation pages. Wrap long values and keep the body clear of the footer. Before moving a complete final row to the next page, use available space in the signature area while preserving legible text and room to sign.
- Use UZ navy `#001F6E` and gold `#CB920E`, dark text, white space and subtle row shading. Keep wording factual and concise. Omit filler, decorative cards, redundant counts or headings, raw JSON, sample text and instructions about using the screen. Preserve material counting rules and data availability warnings.
- Show the eMhare wordmark, generation time in Harare (CAT) and Page X of Y on every page. Signatories are optional and appear only at the bottom of the final page. Supply the required role, effective office holder and designation through the report's `ReportSignatories` policy with space for signature and date. Never hardcode names or imply approval. Omit the entire block when unsigned.
- Test the actual generated PDF, including empty data, long rows, page breaks, scope, page counts and any signatories. Check both orientations when changing the shared layout. Keep previously stored documents unchanged.

## Documentation Rules

- Only create new Markdown files when they materially help implementation or decision-making.
- New architecture or technology changes require an ADR before code changes.
- Put `Author: Tinashe K` in new project documents.
- Prefer updating existing design documents over creating duplicate documents.

## Coding Workflow

- For this project, you may commit and push task-related changes to non-main branches without further approval. This overrides the general no-commit default. Only commit to, merge into, or push to `main` with explicit user approval.
- Preserve unrelated local changes.
- Keep changes narrow and aligned to the existing ADRs.
- Use descriptive names for classes, packages, modules, migrations, tests, and database objects.
- Add tests proportional to risk and service boundary impact.
- For service integrations, include contract tests or explicit API/event schema validation.
- Before claiming completion, run the narrowest meaningful verification available and report exactly what was and was not verified.

## Engineering Quality Standard

- Follow the professional discipline described in [*The Clean Coder*](https://github.com/efeozazar/oop-books/blob/main/The%20Clean%20Coder-A%20Code%20of%20Conduct%20for%20Professional%20Programmers.pdf): make evidence-based commitments, keep the build releasable, communicate risks early, and never claim unverified work as complete.
- Apply SOLID at service, class, component, and composable boundaries. Keep responsibilities cohesive, depend on explicit contracts, and extend behaviour without weakening established service ownership.
- Apply DRY to stable, proven duplication. Do not introduce speculative abstractions merely to remove superficial similarity.
- Use red-green-refactor TDD for new behaviour: write a focused failing test, implement the smallest correct change, then improve the design under green tests.
- Begin every defect fix with a test that reproduces the failure. Refactors must start and finish with the relevant regression suite green.
- Prefer focused unit and domain tests, then add integration or contract tests at persistence and service boundaries. Add Playwright coverage whenever a critical browser journey changes.
- Changed executable backend and frontend code must maintain at least 90% line coverage and 90% branch coverage. Lines without executable statements and files without branches are not penalised.
- Playwright is a separate acceptance gate and is not counted toward the numerical unit/integration coverage percentage.
- Run `npm run quality` before declaring a change ready. Use `QUALITY_BASE_REF` when the comparison base is not `HEAD`.

<!-- local-graphify:start -->
## Automatic code graph

Author: Tinashe K

- Use Graphify automatically for codebase architecture, relationships, and change-impact questions. Consult the graph before broad source searches; do not wait for the user to request Graphify.
- At the start of project work, register the project root idempotently with `/Users/tinashekadiki/.local/share/uv/tools/graphifyy/bin/python3 "/Users/tinashekadiki/Library/Application Support/GraphifyAuto/graphify_auto.py" register "$PWD"` from that root. This also enrolls new projects in background updates.
- When `graphify-out/graph.json` exists, use `graphify query "<terms>"`, `graphify explain "<symbol>"`, or `graphify path "<A>" "<B>"`. Use the installed Graphify skill for query guidance.
- A login-started local service checks saved source changes every minute, coalesces edits, and refreshes graphs, reports, and HTML sequentially. Larger rebuilds can take several minutes.
- After editing code, run `graphify update .` if a fresh graph is needed immediately; otherwise the service handles it. Check maintenance status with `/Users/tinashekadiki/.local/share/uv/tools/graphifyy/bin/python3 "/Users/tinashekadiki/Library/Application Support/GraphifyAuto/graphify_auto.py" status`.
- Verify consequential graph claims against source. During a pending refresh, or for unsupported formats and missing edges, inspect the current source directly; absence from the graph does not prove absence of a dependency.
- Preserve `.graphifyignore` exclusions. Automatic updates use local code extraction without LLM API calls. Follow the branch permissions in Coding Workflow.
<!-- local-graphify:end -->
