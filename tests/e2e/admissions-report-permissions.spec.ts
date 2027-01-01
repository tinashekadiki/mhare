import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("a summary reader opens the assigned admissions report without export or case controls", async ({
  page,
}) => {
  const readerId = "00000000-0000-4000-8000-000000000097";
  const definition = {
    code: "APPLICATION_DEMAND",
    family: "Application demand",
    title: "Programme and academic-unit demand",
    description: "Demand by programme",
    formats: ["SCREEN", "XLSX", "PDF"],
    variants: ["Programme demand"],
  };
  await installStaffSession(page, readerId, "reader@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: {
          id: readerId,
          keycloakUserId: readerId,
          username: "reader@example.test",
          email: "reader@example.test",
          displayName: "Report Reader",
          status: "ACTIVE",
        },
        realmRoles: [],
        roleAssignments: [],
        effectivePermissionCodes: ["ADMISSIONS_REPORT_APPLICATION_DEMAND_READ"],
        operationalAccess: true,
      },
    }),
  );
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, { json: { academicYears: [], academicPeriods: [], intakes: [] } }),
  );
  await page.route("**/api/admissions/reports/catalogue", (route) =>
    route.fulfill({ json: [definition] }),
  );
  await page.route("**/api/admissions/reports/lookups/**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  let submissions = 0;
  const reportId = "4546eda0-cd91-4005-b9d4-b3130f986425";
  const jobs = "**/api/admissions/reports/APPLICATION_DEMAND/jobs";
  await page.route(jobs, (route) => {
    submissions++;
    return route.fulfill({ status: 202, json: { id: reportId, state: "QUEUED" } });
  });
  const statusCheck = Promise.withResolvers<void>();
  await page.route(jobs + "/" + reportId, async (route) => {
    await statusCheck.promise;
    await route.fulfill({ json: { id: reportId, state: "SUCCEEDED", filters: {} } });
  });
  await page.route(jobs + "/" + reportId + "/page?**", (route) =>
    route.fulfill({
      json: {
        definition,
        generatedAt: "2026-12-07T10:00:00Z",
        metrics: [{ label: "Applications", value: "2" }],
        columns: [{ key: "programme", label: "Programme" }],
        rows: [["Bachelor of Science"]],
        totalElements: 1,
        chart: [],
        notes: [],
      },
    }),
  );
  await page.goto("/operations/admissions-reports");
  await expect(page.getByRole("link", { name: "Open report" })).toBeVisible({ timeout: 30000 });
  await expect(page.getByRole("link", { name: "Applicant registers", exact: true })).toHaveCount(0);
  await page.getByRole("link", { name: "Open report" }).click();
  const task = page.getByRole("progressbar", { name: "Report progress" });
  const pending = page.getByRole("progressbar", { name: "Processing requests" });
  try {
    await expect(task).toHaveAttribute("value", "1");
    await expect(pending).toBeVisible();
  } finally {
    statusCheck.resolve();
  }
  await expect(page.getByText("Bachelor of Science", { exact: true })).toBeVisible();
  await expect(task).toHaveAttribute("value", "4");
  await expect(page.getByLabel("Download format")).toHaveCount(0);
  await expect(pending).toHaveCount(0);
  const matching = page.waitForRequest(
    (request) => new URL(request.url()).searchParams.get("search") === "Science",
  );
  await page.getByLabel("Search report").fill("Science");
  const url = new URL((await matching).url());
  expect(url.searchParams.get("size")).toBe("25");
  expect(url.searchParams.get("page")).toBe("0");
  await expect(page.getByRole("heading", { level: 1 })).toHaveCount(1);
  await expect(page.getByRole("button", { name: /Export Excel workbook|Export PDF/ })).toHaveCount(
    0,
  );
  await expect(page.getByRole("link", { name: "Applications", exact: true })).toHaveCount(0);
  await page.goto("/operations/admissions-reports/application-demand?job=" + reportId);
  await expect(page.getByText("Bachelor of Science", { exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: /Export Excel workbook|Export PDF/ })).toHaveCount(
    0,
  );
  expect(submissions).toBe(1);
});

test("an application reviewer downloads the detailed register from Applicant registers", async ({
  page,
}) => {
  const userId = "00000000-0000-4000-8000-000000000098";
  await installStaffSession(page, userId, "reviewer@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: userId, keycloakUserId: userId, displayName: "Reviewer", status: "ACTIVE" },
        realmRoles: [],
        roleAssignments: [],
        operationalAccess: true,
        effectivePermissionCodes: ["ADMISSIONS_APPLICATION_REVIEW"],
      },
    }),
  );
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, { json: { academicYears: [], academicPeriods: [], intakes: [] } }),
  );
  await page.route("**/api/admissions/reports/lookups/**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  const lookups = "**/api/admissions/reports/lookups/";
  await page.route(lookups + "academicUnits?**", (route) => {
    const parent = new URL(route.request().url()).searchParams.get("parentId");
    const unit =
      parent === "faculty"
        ? { id: "dept", name: "Computing", hasChildren: false }
        : { id: "faculty", name: "Science", hasChildren: true };
    return route.fulfill({ json: { items: [unit], totalElements: 1 } });
  });
  await page.route(lookups + "statuses?**", (route) =>
    route.fulfill({ json: { items: [{ id: "SUBMITTED", name: "Submitted" }], totalElements: 1 } }),
  );
  await page.route(lookups + "programmes?**", (route) => {
    expect(new URL(route.request().url()).searchParams.get("academicUnitId")).toBe("dept");
    return route.fulfill({
      json: { items: [{ id: "hcs", name: "Computer Science" }], totalElements: 1 },
    });
  });
  let scoped = false;
  const rows = Array.from({ length: 14 }, (_, index) => [
    "A" + String(index + 1).padStart(7, "0"),
    index < 7 ? "SUBMITTED" : "DRAFT",
    index < 7 ? "1. HCS | 2. LAW" : "",
  ]);
  const jobs = "**/api/admissions/reports/APPLICANT_REGISTERS/jobs";
  const filters = { academicUnitId: "dept", applicationStatus: "SUBMITTED", programmeId: "hcs" };
  await page.route(jobs + "?**", (route) => {
    expect(Object.fromEntries(new URL(route.request().url()).searchParams)).toEqual(filters);
    scoped = true;
    return route.fulfill({ json: { id: "snapshot", state: "SUCCEEDED" } });
  });
  await page.route(jobs, (route) =>
    route.fulfill({ json: { id: "snapshot", state: "SUCCEEDED" } }),
  );
  await page.route(jobs + "/snapshot/page?**", (route) =>
    route.fulfill({
      json: {
        definition: {
          code: "APPLICANT_REGISTERS",
          family: "Applicant registers",
          title: "Applicant status registers",
          description: "",
          formats: ["SCREEN", "PDF", "XLSX"],
          variants: [],
        },
        generatedAt: "2026-12-01T12:00:00Z",
        metrics: [
          { label: "Applications", value: scoped ? "7" : "14" },
          { label: "Applicants", value: scoped ? "7" : "14" },
        ],
        columns: [
          { key: "applicationNumber", label: "Application" },
          { key: "status", label: "Current status" },
          { key: "programmes", label: "Programme choices" },
        ],
        rows: scoped ? rows.slice(0, 7) : rows,
        totalElements: scoped ? 7 : rows.length,
        chart: [],
        notes: [],
      },
    }),
  );
  await page.route("**/api/admissions/reports/detailed-export/jobs?format=pdf**", (route) => {
    expect(Object.fromEntries(new URL(route.request().url()).searchParams)).toEqual({
      format: "pdf",
      ...filters,
    });
    expect(route.request().method()).toBe("POST");
    return route.fulfill({ status: 202, json: { id: "detail", state: "QUEUED" } });
  });
  await page.route(jobs + "/detail", (route) =>
    route.fulfill({ json: { id: "detail", state: "SUCCEEDED", format: "D_PDF" } }),
  );
  await page.route(jobs + "/detail/file", (route) =>
    route.fulfill({ contentType: "application/pdf", body: "%PDF-1.4\n%%EOF" }),
  );
  await page.goto("/operations/admissions-reports/applicant-registers");
  await expect(page.getByText("14 rows", { exact: true })).toBeVisible({ timeout: 30000 });
  const table = page.getByLabel("Admissions report results table");
  await expect(table.getByRole("cell", { name: /^A[0-9]{7}$/ })).toHaveCount(14);
  await expect(table.getByText("1. HCS | 2. LAW", { exact: true })).toHaveCount(7);
  await expect(page.getByText("Report rows", { exact: true })).toHaveCount(0);
  for (const [label, option] of [
    ["Academic unit 1", "Science"],
    ["Academic unit 2", "Computing"],
    ["Programme", "Computer Science"],
    ["Application status", "Submitted"],
  ] as const) {
    await page.getByLabel(label, { exact: true }).first().click();
    await page.getByRole("option", { name: option, exact: true }).click();
  }
  await page.getByRole("button", { name: "Apply filters" }).click();
  await expect(page.getByText("7 rows", { exact: true })).toBeVisible();
  await expect(table.getByRole("cell", { name: /^A[0-9]{7}$/ })).toHaveCount(7);
  const download = page.waitForEvent("download");
  await page.getByRole("button", { name: "Detailed register PDF" }).click({ timeout: 30000 });
  expect((await download).suggestedFilename()).toMatch(/^admissions-application-register-.*\.pdf$/);
});

test("offer status downloads the previewed report in all formats without generating letters", async ({
  page,
}) => {
  const id = "00000000-0000-4000-8000-000000000077";
  const jobs = "**/api/admissions/reports/OFFER_LETTERS/jobs";
  const exports: string[] = [];
  await page.route("**/api/**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await installStaffSession(page, id, "reporter@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id, keycloakUserId: id, displayName: "Report officer", status: "ACTIVE" },
        operationalAccess: true,
        effectivePermissionCodes: [
          "ADMISSIONS_REPORT_OFFER_LETTERS_READ",
          "ADMISSIONS_REPORT_EXPORT",
        ],
        realmRoles: [],
        roleAssignments: [],
      },
    }),
  );
  await page.route(jobs, (route) => route.fulfill({ json: { id: "report", state: "SUCCEEDED" } }));
  await page.route(jobs + "/report/page?**", (route) =>
    route.fulfill({
      json: {
        definition: {
          code: "OFFER_LETTERS",
          title: "Offer status register",
          formats: ["SCREEN", "CSV", "XLSX", "PDF"],
        },
        columns: [{ key: "offerNumber", label: "Offer" }],
        rows: [["OFF-001"]],
        totalElements: 1,
        generatedAt: "2027-01-01T12:00:00Z",
        metrics: [],
        notes: [],
        chart: [],
      },
    }),
  );
  await page.route(jobs + "/report/exports?**", (route) => {
    exports.push(new URL(route.request().url()).searchParams.get("format")!);
    return route.fulfill({ json: { id: "export", state: "SUCCEEDED" } });
  });
  await page.route(jobs + "/export/file", (route) =>
    route.fulfill({ contentType: "application/octet-stream", body: "fixture" }),
  );
  await page.goto("/operations/admissions-reports/offer-letters");
  await expect(page.getByText("OFF-001", { exact: true })).toBeVisible({ timeout: 30000 });
  for (const [label, extension] of [
    ["CSV", "csv"],
    ["Excel", "xlsx"],
    ["PDF", "pdf"],
  ] as const) {
    await page.getByLabel("Download format", { exact: true }).click();
    await page.getByRole("option", { name: label, exact: true }).click();
    const download = page.waitForEvent("download");
    await page.getByRole("button", { name: "Export " + label }).click();
    expect((await download).suggestedFilename()).toMatch(
      new RegExp("^offer-status-.*\\." + extension + "$"),
    );
    await expect(page.getByRole("progressbar", { name: "Report progress" })).toHaveAttribute(
      "value",
      "4",
    );
  }
  expect(exports).toEqual(["csv", "xlsx", "pdf"]);
});
