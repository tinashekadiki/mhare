// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("registration previews, generates and reopens an export without resubmitting", async ({
  page,
}) => {
  const id = "00000000-0000-4000-8000-000000000087";
  await page.route("**/api/**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await installStaffSession(page, id, "registration@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id, keycloakUserId: id, displayName: "Registration", status: "ACTIVE" },
        operationalAccess: true,
        effectivePermissionCodes: ["STUDENT_RECORDS_REPORT_READ"],
        realmRoles: [],
        roleAssignments: [],
      },
    }),
  );
  const base = "**/api/student-records/registration-reports/";
  const report = {
    columns: ["Programme"],
    rows: [{ Programme: "Mathematics" }],
    totalElements: 1,
    page: 0,
    size: 25,
  };
  const job = {
    id,
    outputFormat: "XLSX",
    reportType: "REGISTRATION_PROGRESS",
    scopeJson: "{}",
    status: "REQUESTED",
    requestedAt: "2027-01-01T12:00:00Z",
  };
  let submitted = 0;
  let checks = 0;
  await page.route(base + "register?**", (route) => route.fulfill({ json: report }));
  await page.route(base + "requests?**", (route) =>
    route.fulfill({ json: { content: [], totalElements: 0, first: true, last: true } }),
  );
  await page.route(base + "requests", (route) => {
    expect(route.request().postDataJSON()).toMatchObject({
      reportType: job.reportType,
      outputFormat: "XLSX",
    });
    submitted++;
    return route.fulfill({ json: job });
  });
  await page.route(base + "jobs/" + id, (route) =>
    route.fulfill({
      json: {
        ...job,
        ...(++checks === 1
          ? { status: "GENERATING" }
          : { status: "COMPLETED", generatedDocumentId: "file" }),
      },
    }),
  );
  await page.goto("/operations/registration-reports");
  const progress = page.getByRole("progressbar", { name: "Report progress" });
  await expect(page.getByText("Mathematics", { exact: true })).toBeVisible({ timeout: 30000 });
  await expect(progress).toHaveAttribute("value", "4");
  await page.getByLabel("Download format", { exact: true }).click();
  for (const name of ["CSV", "Excel", "PDF"])
    await expect(page.getByRole("option", { name, exact: true })).toBeVisible();
  await page.getByRole("option", { name: "Excel", exact: true }).click();
  await page.getByRole("button", { name: "Generate export" }).click();
  await expect(progress).toHaveAttribute("value", "1");
  await expect(progress).toHaveAttribute("value", "2");
  await expect(progress).toHaveAttribute("value", "4");
  await expect(page.getByRole("button", { name: "Download Excel" })).toBeVisible();
  await page.goto("/operations/registration-reports?job=" + id);
  await expect(page.getByRole("button", { name: "Download Excel" })).toBeVisible();
  expect(submitted).toBe(1);
});
