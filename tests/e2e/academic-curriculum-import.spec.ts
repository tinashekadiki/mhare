import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("imports allocations across drafts after reviewing errors and existing links", async ({
  page,
}) => {
  const id = "00000000-0000-4000-8000-000000000089";
  const permission = "ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE";
  await installStaffSession(page, id, "allocations@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id, keycloakUserId: id, displayName: "Academic Staff", status: "ACTIVE" },
        realmRoles: [],
        roleAssignments: [],
        operationalAccess: true,
        effectivePermissionCodes: [permission, "ACADEMIC_SETUP_PROGRAMME_READ"],
      },
    }),
  );
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, { json: { programmes: [], modules: [] } }),
  );
  const columns =
    "programmeCode,versionCode,moduleCode,periodNumber,moduleType,creditValue,minimumMarkRequired,sortOrder".split(
      ",",
    );
  await page.route("**/api/academic/catalogue-imports/templates", (route) =>
    route.fulfill({
      json: [
        {
          path: "curriculum-modules",
          label: "Curriculum Modules",
          permission,
          columns,
          exampleCsv: "",
        },
      ],
    }),
  );
  const requests: string[] = [];
  const sample = Array.from({ length: 28 }, (_, i) => ({
    rowNumber: String(i + 3),
    programmeCode: i % 2 ? "BSC" : "BA",
    versionCode: "V1",
    moduleCode: "MOD" + i,
    periodNumber: "1",
    moduleType: "OPTIONAL",
    creditValue: "12",
    minimumMarkRequired: "",
    sortOrder: String(i + 1),
  }));
  const conflict = {
    row: 2,
    code: "BSC / V1 / OLD",
    message: "Module allocation already exists in this programme version.",
    existingCode: true,
  };
  await page.route("**/api/academic/catalogue-imports/curriculum-modules", (route) => {
    const body = route.request().postData() ?? "";
    requests.push(body);
    const skip = body.includes('name="skipExistingCodes"');
    return route.fulfill({
      json: {
        mode: body.includes("APPLY") ? "APPLY" : "PREVIEW",
        digest: skip ? "reviewed-allocations" : "",
        rowCount: sample.length,
        sample,
        errors: skip ? [] : [conflict],
        skipped: skip ? [conflict] : [],
      },
    });
  });
  await page.goto("/operations/curriculum");
  await page.getByRole("link", { name: "Import allocations by code" }).click();
  await expect(page.getByText(/2,000 data rows/)).toBeVisible();
  const records = [
    columns.join(","),
    "BSC,V1,OLD,1,OPTIONAL,12,,99",
    ...sample.map(({ rowNumber, ...row }) => Object.values(row).join(",")),
  ];
  await page.getByLabel("Catalogue file").setInputFiles({
    name: "allocations.csv",
    mimeType: "text/csv",
    buffer: Buffer.from(records.join("\n")),
  });
  await page.getByRole("button", { name: "Preview file" }).click();
  await expect(page.getByText(/BSC \/ V1 \/ OLD/)).toBeVisible();
  await expect(page.getByRole("button", { name: "Import records" })).toHaveCount(0);
  await page.getByRole("button", { name: "Skip existing allocations" }).click();
  await expect(page.getByText(/1 skipped/)).toBeVisible();
  await page.getByRole("button", { name: "Page 2", exact: true }).click();
  await expect(page.getByRole("row", { name: /30 BSC V1 MOD27/ })).toBeVisible();
  await page.getByRole("button", { name: "Import records" }).click();
  await page.getByRole("dialog").getByRole("button", { name: "Import records" }).click();
  await expect(page.getByRole("heading", { name: "Import complete" })).toBeVisible();
  expect(requests).toHaveLength(3);
  expect(requests[2]).toContain("reviewed-allocations");
  expect(requests[2]).toContain('name="skipExistingCodes"');
  for (const body of requests) expect(body).not.toContain('name="scopeId"');
  await page.getByRole("link", { name: "Back to Curriculum" }).click();
  await expect(page.getByRole("link", { name: "Import allocations by code" })).toBeVisible();
});
