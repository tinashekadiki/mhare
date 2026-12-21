// Author: Tinashe K
import { test, expect } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";
import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";

test("runs a background assessment calculation and searches its paged evidence", async ({
  page,
}) => {
  const id = "00000000-0000-4000-8000-000000000099";
  await installStaffSession(page, id, "assessor@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id, keycloakUserId: id, displayName: "Assessor", status: "ACTIVE" },
        realmRoles: [],
        roleAssignments: [],
        operationalAccess: true,
        effectivePermissionCodes: [
          "ASSESSMENT_RESULTS_COMPONENT_ROSTER_READ",
          "ASSESSMENT_RESULTS_OPERATION_CALCULATE",
          "ASSESSMENT_RESULTS_CALCULATION_READ",
          "ASSESSMENT_RESULTS_OFFERING_READ",
        ],
      },
    }),
  );
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, { json: { academicPeriods: [], academicYears: [] } }),
  );
  const run = {
    id: "job-one",
    offeringId: "offering",
    status: "COMPLETED",
    rosterCount: 26,
    completeResultCount: 26,
    incompleteResultCount: 0,
    initiatedAt: "2027-01-10T00:00:00Z",
  };
  let submissions = 0;
  await page.route("**/api/assessment-results/**", (route) => {
    const url = new URL(route.request().url());
    const resource = url.pathname.split("/").at(-1);
    if (resource === "calculation-jobs" && route.request().method() === "POST") {
      submissions++;
      return route.fulfill({ status: 202, json: { ...run, status: "RUNNING" } });
    }
    if (resource === run.id) return route.fulfill({ json: run });
    const rows: Record<string, unknown[]> = {
      approvedOfferings: [
        {
          id: "offering",
          moduleCode: "ACC101",
          moduleName: "Accounting",
          academicPeriodCode: "S1",
        },
      ],
      components: [
        {
          id: "exam",
          code: "EXAM",
          name: "Examination",
          weightPercent: 100,
          maximumMark: 100,
          captureOpensAt: "2026-01-01",
          captureClosesAt: "2028-01-01",
        },
      ],
      roster: [{ rosterEntryId: "first", studentNumber: "R0001", score: 74, status: "SUBMITTED" }],
      "calculation-jobs": [],
      outcomes: Array.from({ length: 26 }, (_, i) => ({
        rosterEntryId: String(i),
        studentNumber: "STUDENT-" + (100 + i),
        weightedTotal: 74,
        complete: true,
      })).filter((r) => r.studentNumber.includes(url.searchParams.get("search") ?? "")),
    };
    const result = rows[resource!] ?? [];
    return route.fulfill({ json: { items: result.slice(0, 25), totalElements: result.length } });
  });
  await page.goto("/operations/assessment-capture");
  await page.getByLabel("Module offering").click();
  await page.getByRole("option", { name: /ACC101/ }).click();
  await page.getByLabel("Assessment component").click();
  await page.getByRole("option", { name: /Examination/ }).click();
  await page.getByRole("button", { name: "Run aggregate calculation" }).click();
  await expect(page.getByText("Calculating results")).toBeVisible();
  await expect(page.getByText("STUDENT-100")).toBeVisible();
  await expect(page.getByText("STUDENT-125")).toHaveCount(0);
  await page.getByRole("searchbox").last().fill("STUDENT-125");
  await expect(page.getByText("STUDENT-125")).toBeVisible();
  await expect(page.getByText("STUDENT-100")).toHaveCount(0);
  await page.goto("/operations/assessment-capture?job=" + run.id + "&offeringId=" + run.offeringId);
  await expect(page.getByText("STUDENT-100")).toBeVisible();
  await expect(page.getByText("Run " + run.id, { exact: false })).toBeVisible();
  expect(submissions).toBe(1);
});
