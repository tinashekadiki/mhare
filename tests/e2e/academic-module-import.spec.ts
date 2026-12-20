import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("reviews a paginated Module file across departments and skips only existing codes", async ({
  page,
}) => {
  const id = "00000000-0000-4000-8000-000000000099";
  const permission = "ACADEMIC_SETUP_MODULE_CREATE";
  await installStaffSession(page, id, "module-import@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id, keycloakUserId: id, displayName: "Academic Staff", status: "ACTIVE" },
        realmRoles: [],
        roleAssignments: [],
        operationalAccess: true,
        effectivePermissionCodes: [permission],
      },
    }),
  );
  const columns = [
    "code",
    "name",
    "ownerCode",
    "description",
    "creditValue",
    "academicLevel",
    "legacyCourseCode",
  ];
  const sample = Array.from({ length: 28 }, (_, index) => ({
    rowNumber: String(index + 3),
    code: "MOD" + (101 + index),
    name: "Module " + (index + 1),
    ownerCode: index % 2 ? "BIO" : "PHY",
    description: "Foundations",
    creditValue: "12",
    academicLevel: "1",
    legacyCourseCode: "",
  }));
  const rows = [
    columns.join(","),
    "OLD1,Existing,BIO,Foundations,12,1,",
    ...sample.map((row) =>
      [
        row.code,
        row.name,
        row.ownerCode,
        row.description,
        row.creditValue,
        row.academicLevel,
        "",
      ].join(","),
    ),
  ];
  const conflict = {
    row: 2,
    code: "OLD1",
    existingCode: true,
    message: "Module code already exists.",
  };
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, {
      json: {
        academicUnitTypes: [{ id: "dept", status: "ACTIVE", leafAllowed: true }],
        academicUnits: ["BIO", "PHY"].map((code) => ({
          id: code,
          code,
          name: code,
          academicUnitTypeId: "dept",
          status: "ACTIVE",
          parentId: null,
        })),
      },
    }),
  );
  await page.route("**/api/academic/catalogue-imports/templates", (route) =>
    route.fulfill({
      json: [
        { path: "modules", label: "Modules", permission, columns, exampleCsv: rows.join("\n") },
      ],
    }),
  );
  const requests: string[] = [];
  await page.route("**/api/academic/catalogue-imports/modules", (route) => {
    const body = route.request().postData() ?? "";
    requests.push(body);
    const skip = body.includes('name="skipExistingCodes"');
    return route.fulfill({
      json: {
        mode: body.includes("APPLY") ? "APPLY" : "PREVIEW",
        rowCount: 28,
        sample,
        digest: skip ? "module-digest" : "",
        errors: skip ? [] : [conflict],
        skipped: skip ? [conflict] : [],
      },
    });
  });
  await page.goto("/operations/catalogue-imports?dataset=modules&byOwnerCode=1&from=modules");
  await page.getByLabel("Catalogue file").setInputFiles({
    name: "modules.csv",
    mimeType: "text/csv",
    buffer: Buffer.from(rows.join("\n")),
  });
  await page.getByRole("button", { name: "Preview file" }).click();
  await expect(page.getByText(/Module code already exists/)).toBeVisible();
  await expect(page.getByRole("button", { name: "Import records" })).toHaveCount(0);
  await page.getByRole("button", { name: "Page 2", exact: true }).click();
  await expect(page.getByRole("row", { name: /30 MOD128 Module 28 BIO/ })).toBeVisible();
  expect(requests).toHaveLength(1);
  await page.getByRole("button", { name: "Skip existing codes" }).click();
  await expect(page.getByText(/1 skipped/)).toBeVisible();
  await expect(page.getByRole("row", { name: /3 MOD101 Module 1 PHY/ })).toBeVisible();
  await page.getByLabel("Rows per page").click();
  await page.getByRole("option", { name: "50 per page", exact: true }).click();
  await expect(page.getByRole("row", { name: /30 MOD128 Module 28 BIO/ })).toBeVisible();
  await page.getByRole("button", { name: "Import records" }).click();
  await page.getByRole("dialog").getByRole("button", { name: "Import records" }).click();
  await expect(page.getByRole("heading", { name: "Import complete" })).toBeVisible();
  expect(requests).toHaveLength(3);
  expect(requests[2]).toContain("module-digest");
  expect(requests[2]).toContain('name="skipExistingCodes"');
  for (const request of requests) expect(request).not.toContain('name="scopeId"');
});
