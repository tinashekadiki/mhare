// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

for (const [screen, endpoint, key] of [
  ["admissions", "work-items", "applicantName"],
  ["applicants", "applicants", "applicantNumber"],
  ["core", "workflow-tasks", "applicantName"],
] as const) {
  test(screen + " requests sorted and filtered server pages", async ({ page }) => {
    const id = "00000000-0000-4000-8000-000000000095";
    await installStaffSession(page, id, "registers@example.test");
    await page.route("**/api/core/me", (route) =>
      route.fulfill({
        json: {
          user: { id, keycloakUserId: id, displayName: "Register staff", status: "ACTIVE" },
          realmRoles: [],
          roleAssignments: [],
          effectivePermissionCodes: ["ADMISSIONS_APPLICATION_REVIEW"],
          operationalAccess: true,
        },
      }),
    );
    await page.route("**/api/academic/overview", (route) =>
      route.fulfill({ json: { academicYears: [], academicPeriods: [], intakes: [] } }),
    );
    const rows = Array.from({ length: 28 }, (_, index) => {
      const name = "Candidate " + String(index + 1).padStart(2, "0");
      return {
        id: String(index),
        applicationId: String(index),
        applicantNumber: "P" + index,
        applicantName: name,
        displayName: name,
        applicationNumber: "A" + index,
        applicantCategoryCode: "LOCAL",
        profileCompletenessPercentage: 30,
        stage: "VERIFICATION",
        blockers: [],
        outcome: "SUBMITTED",
        paymentState: "NOT_REQUIRED",
        updatedAt: "2026-01-01",
        lastActivityAt: "2026-01-01",
      };
    });
    const requests: URLSearchParams[] = [];
    await page.route("**/api/admissions/" + endpoint + "?*", (route) => {
      const query = new URL(route.request().url()).searchParams;
      requests.push(query);
      const index = Number(query.get("page")),
        size = Number(query.get("size"));
      const values = rows.filter((row) =>
        row.applicantName.includes(query.get("filter." + key) ?? ""),
      );
      if (query.get("direction") === "desc") values.reverse();
      return route.fulfill({
        json: {
          content: values.slice(index * size, (index + 1) * size),
          page: index,
          size,
          totalPages: Math.ceil(values.length / size),
          totalElements: values.length,
        },
      });
    });
    await page.goto("/operations/" + screen);
    const table = page.locator("table").filter({ hasText: "Candidate" }).first();
    await expect(table.getByText("Candidate 25", { exact: true })).toBeVisible({ timeout: 25000 });
    const sort = page.getByRole("button", { name: "Sort by Applicant", exact: true });
    await sort.click();
    await expect.poll(() => requests.at(-1)?.get("direction")).toBe("asc");
    await sort.click();
    await expect(table.getByText("Candidate 28", { exact: true })).toBeVisible();
    expect(requests.at(-1)?.get("sort")).toBe(key);
    if (screen === "admissions")
      await page.getByRole("button", { name: "Next", exact: true }).click();
    else await page.locator('[data-emhare-pagination] [data-slot="next"]').click();
    await expect(table.getByText("Candidate 01", { exact: true })).toBeVisible();
    expect(requests.at(-1)?.get("direction")).toBe("desc");
    await page.getByRole("button", { name: "Filter Applicant", exact: true }).click();
    await page
      .getByRole("searchbox", { name: "Filter Applicant", exact: true })
      .fill("Candidate 28");
    await expect(table.getByText("Candidate 28", { exact: true })).toBeVisible();
    expect(requests.at(-1)?.get("page")).toBe("0");
    expect(requests.at(-1)?.get("filter." + key)).toBe("Candidate 28");
    await expect(table.locator("tbody tr")).toHaveCount(1);
    await page.getByRole("button", { name: "Clear filter for Applicant", exact: true }).click();
    await expect(table.locator("tbody tr")).toHaveCount(25);
  });
}
