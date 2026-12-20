import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";
test("an intake officer reviews and moves selected cases, with a separate outcome for Registry", async ({
  page,
}) => {
  const readerId = "00000000-0000-4000-8000-000000000097";
  await installStaffSession(page, readerId, "reader@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: {
          id: readerId,
          keycloakUserId: readerId,
          username: "reader@example.test",
          email: "reader@example.test",
          displayName: "Admissions officer",
          status: "ACTIVE",
        },
        realmRoles: [],
        roleAssignments: [],
        effectivePermissionCodes: ["ADMISSIONS_CASE_READ", "ADMISSIONS_INTAKE_MOVE"],
        operationalAccess: true,
      },
    }),
  );
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, { json: { academicYears: [], academicPeriods: [], intakes: [] } }),
  );

  const origin = "00000000-0000-4000-8000-000000000010",
    destination = "00000000-0000-4000-8000-000000000011";
  const rows = ["A01", "A02"].map((number, i) => ({
    applicationId: "00000000-0000-4000-8000-00000000000" + (i + 1),
    intakeId: origin,
    intakeCode: "OLD",
    applicationTypeName: "Undergraduate",
    applicantNumber: "P" + number,
    applicantName: "Applicant " + number,
    applicationNumber: number,
    paymentState: "FEE_FREE",
    outcome: "UNDECIDED",
    stage: "VERIFICATION",
    lastActivityAt: "2026-12-01T00:00:00Z",
    blockers: [],
  }));
  await page.route("**/api/admissions/work-items?*", (route) =>
    route.fulfill({ json: { content: rows, totalElements: 2, totalPages: 1, page: 0, size: 25 } }),
  );
  await page.route("**/api/academic/lookups/intakes?**", (route) =>
    route.fulfill({
      json: { items: [{ id: destination, name: "August intake" }], totalElements: 1 },
    }),
  );
  let posts = 0;
  await page.route("**/api/admissions/intake-moves", (route) => {
    const payload = route.request().postDataJSON();
    expect(payload.destination).toBe(destination);
    expect(payload.cases.map((item: { applicationId: string }) => item.applicationId)).toEqual(
      rows.map((row) => row.applicationId),
    );
    posts++;
    return route.fulfill({
      json: [
        { applicationId: rows[0]!.applicationId, movement: { movementId: "move" }, problem: null },
        {
          applicationId: rows[1]!.applicationId,
          movement: null,
          problem: "Registry must decide a change to this enrolment.",
        },
      ],
    });
  });
  await page.goto("/operations/admissions");
  for (const row of rows)
    await page
      .getByLabel("Select " + row.applicationNumber + " for intake move")
      .check({ timeout: 30000 });
  await page.getByRole("button", { name: "Move to another intake" }).click();
  await page.getByRole("combobox", { name: "Destination intake" }).click();
  const intakeSearch = page.getByRole("listbox").getByRole("combobox", { expanded: true });
  await intakeSearch.fill("Aug");
  await page.getByRole("option", { name: "August intake" }).click();
  await expect(page.getByRole("listbox")).toHaveCount(0);
  const reason = page.getByLabel("Authority and reason for the move");
  await reason.click();
  await reason.fill("Approved intake movement instruction");
  await expect(reason).toHaveValue("Approved intake movement instruction");
  await page.getByRole("button", { name: "Review move" }).click();
  await page.getByRole("button", { name: "Move applications", exact: true }).click();
  await expect(page.getByText(/A01 · Moved/)).toBeVisible();
  await expect(page.getByText(/A02 · Registry must decide/)).toBeVisible();
  expect(posts).toBe(1);
});
