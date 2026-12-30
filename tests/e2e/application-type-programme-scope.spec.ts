// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test.beforeEach(async ({ page }) => {
  const staffId = "00000000-0000-4000-8000-000000000099";
  await installStaffSession(page, staffId, "admissions-setup@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: {
          id: staffId,
          keycloakUserId: staffId,
          displayName: "Admissions setup",
          status: "ACTIVE",
        },
        realmRoles: [],
        roleAssignments: [],
        effectivePermissionCodes: ["ADMISSIONS_SETUP_MANAGE"],
        operationalAccess: true,
      },
    }),
  );
});

test("an application type covers 901 programmes with one rule and saves only the exception", async ({
  page,
}) => {
  test.setTimeout(90_000);
  const applicationType = {
    id: "undergrad",
    code: "UNDERGRAD",
    name: "Undergraduate",
    active: false,
    version: 0,
  };
  await page.route("**/api/admissions/registers/applicationTypes?*", (route) =>
    route.fulfill({
      json: {
        items: [applicationType],
        totalElements: 1,
        counts: { total: 1, active: 0, additional: 0 },
      },
    }),
  );
  await page.route("**/api/admissions/application-fee-structures*", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  const programmes = Array.from({ length: 901 }, (_, i) => ({
    id: "p" + i,
    code: "PRG" + i,
    name: "Programme " + i,
    status: "ACTIVE",
    programmeLevelId: "ug",
  }));
  await page.route("**/api/academic/lookups/programmeLevels?*", (route) =>
    route.fulfill({
      json: {
        items: [{ id: "ug", code: "UG", name: "Undergraduate", status: "ACTIVE" }],
        totalElements: 1,
      },
    }),
  );
  await page.route("**/api/academic/lookups/programmes?*", (route) => {
    const params = new URL(route.request().url()).searchParams;
    const ids = params.get("ids")?.split(",");
    const rows = programmes.filter(
      (p) => (!ids || ids.includes(p.id)) && p.code.includes(params.get("search") ?? ""),
    );
    return route.fulfill({ json: { items: rows.slice(0, 25), totalElements: rows.length } });
  });
  await page.route("**/api/academic/lookups/route-programmes", (route) => {
    const { programmeLevelIds, excludedProgrammeIds } = route.request().postDataJSON();
    const programmeIds = programmes
      .filter(
        (p) =>
          programmeLevelIds.includes(p.programmeLevelId) && !excludedProgrammeIds.includes(p.id),
      )
      .map((p) => p.id);
    return route.fulfill({ json: { programmeIds, programmeLevelIds } });
  });
  const configuration = {
    ...applicationType,
    applicationTypeId: applicationType.id,
    readyForActivation: false,
    readinessBlockers: [],
    programmes: [],
    sections: [],
    documents: [],
    feePolicyStatus: "FEE_STRUCTURE",
  };
  const writes: Record<string, unknown>[] = [];
  await page.route("**/api/admissions/application-types/undergrad/route-configuration", (route) => {
    if (route.request().method() === "PUT") writes.push(route.request().postDataJSON());
    return route.fulfill({ json: { ...configuration, ...writes.at(-1) } });
  });
  await page.goto("/operations/application-types");
  const configure = page.getByRole("button", { name: "Configure", exact: true });
  await configure.click({ timeout: 45000 });
  const drawer = page.getByRole("region", { name: "Configure Undergraduate" });
  await drawer.getByLabel("Programme levels").click();
  await page.getByRole("option", { name: /UG · Undergraduate/ }).click();
  await drawer.getByLabel("Programme levels").click();
  await expect(page.getByRole("listbox")).toBeHidden();
  await expect(drawer).toContainText("901 active programmes match");
  await drawer.getByLabel("Exclude programmes").click();
  await page.keyboard.type("PRG900");
  await page.getByRole("option", { name: /PRG900 · Programme 900/ }).click();
  await drawer.getByLabel("Exclude programmes").click();
  await expect(page.getByRole("listbox")).toBeHidden();
  await expect(drawer).toContainText("900 active programmes match");
  await expect(drawer.getByLabel("Change reason")).toHaveCount(0);
  await drawer.getByRole("button", { name: "Save route configuration" }).click();
  await expect.poll(() => writes.length).toBe(1);
  await expect(drawer).toBeHidden();
  expect(writes).toMatchObject([
    {
      programmes: [],
      programmeScope: { programmeLevelIds: ["ug"], excludedProgrammeIds: ["p900"] },
    },
  ]);
  await configure.click();
  await expect(drawer).toContainText("900 active programmes match");
  await drawer.locator("summary").filter({ hasText: "900 active" }).click();
  await expect(
    drawer
      .locator("details")
      .filter({ hasText: "900 active" })
      .locator("li")
      .filter({ hasText: "PRG24 · Programme 24" }),
  ).toBeVisible();
  await expect(
    drawer
      .locator("details")
      .filter({ hasText: "900 active" })
      .getByText("PRG900 · Programme 900", { exact: true }),
  ).toHaveCount(0);
});

test("deletes unused types and keeps archived types read-only", async ({ page }, testInfo) => {
  test.setTimeout(90000);
  const types = [
    {
      id: "edu",
      code: "EDUCATION",
      name: "Education",
      active: false,
      hasHistory: false,
      requiresEmploymentHistory: true,
      requiresReferees: true,
    },
    {
      id: "mba",
      code: "MBA",
      name: "Master of Business Administration",
      active: true,
      hasHistory: true,
      requiresReferees: true,
      feePolicyStatus: "FEE_FREE",
    },
    {
      id: "ug",
      code: "UNDERGRAD",
      name: "Undergraduate and Diploma",
      active: false,
      hasHistory: false,
      financeFeeStructureId: "appf",
      financeFeeStructureCode: "APPF",
      financeFeeStructureName: "APPF",
    },
  ].map((row) => ({ ...row, version: 4, archived: false, deleted: false }));
  const actions: unknown[] = [];
  await page.route("**/api/admissions/registers/applicationTypes?*", (route) => {
    const archived = new URL(route.request().url()).searchParams.get("archived") === "true";
    const items = types.filter((row) => !row.deleted && row.archived === archived);
    return route.fulfill({
      json: { items, totalElements: items.length, counts: { total: types.length } },
    });
  });
  await page.route("**/api/admissions/application-fee-structures*", (route) =>
    route.fulfill({
      json: {
        items: [
          {
            id: "appf",
            status: "ACTIVE",
            programmeLevelCode: "UG",
            transactionCurrencyCode: "USD",
            totalTransactionAmount: 100,
          },
        ],
        totalElements: 1,
      },
    }),
  );
  await page.route("**/api/admissions/application-types/*/retire", (route) => {
    const id = route.request().url().split("/").at(-2);
    const row = types.find((item) => item.id === id)!;
    const data = route.request().postDataJSON();
    actions.push({ id, ...data });
    row.deleted = data.action === "DELETE";
    row.archived = data.action === "ARCHIVE";
    row.active = false;
    return route.fulfill({ status: 204 });
  });
  await page.goto("/operations/application-types");
  const education = page.getByRole("row", { name: /EDUCATION/ });
  const mba = page.getByRole("row", { name: /MBA/ });
  await expect(education).toBeVisible({ timeout: 45000 });
  await expect(mba).toContainText("No fee");
  await expect(page.getByText("USD 100.00", { exact: false })).toBeVisible();
  await expect(page.getByText("Govern applicant routes", { exact: false })).toHaveCount(0);
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
    ),
  ).toBeLessThanOrEqual(1);
  await expect(education.getByRole("button", { name: "Delete", exact: true })).toBeInViewport();
  const controls = education.getByRole("button");
  await expect(controls).toHaveCount(3);
  const tops = await controls.evaluateAll((buttons) =>
    buttons.map((b) => b.getBoundingClientRect().top),
  );
  expect(new Set(tops).size).toBe(1);
  const configure = education.getByRole("button", { name: "Configure" });
  await expect(configure.locator('[data-slot="label"]')).toHaveClass(/sr-only/);
  if (!testInfo.project.use.isMobile) {
    await configure.hover();
    await expect(
      page
        .locator('[data-slot="content"] [data-slot="text"]:visible')
        .filter({ hasText: /^Configure$/ }),
    ).toBeVisible();
    await page.mouse.move(0, 0);
  }
  await page.screenshot({ path: testInfo.outputPath("register.png") });
  const dialog = page.getByRole("dialog");
  await education.getByRole("button", { name: "Delete", exact: true }).click();
  await dialog.getByRole("button", { name: "Cancel" }).click();
  await expect(dialog).toBeHidden();
  expect(actions).toEqual([]);
  await education.getByRole("button", { name: "Delete", exact: true }).click();
  await dialog.getByRole("button", { name: "Delete", exact: true }).click();
  await expect(education).toHaveCount(0);
  await mba.getByRole("button", { name: "Archive", exact: true }).click();
  await dialog.getByRole("button", { name: "Archive", exact: true }).click();
  await expect(mba).toHaveCount(0);
  expect(actions).toEqual([
    { id: "edu", action: "DELETE", expectedVersion: 4 },
    { id: "mba", action: "ARCHIVE", expectedVersion: 4 },
  ]);
  await page.getByLabel("Filter by status").click();
  await page.getByRole("option", { name: "Archived", exact: true }).click();
  await expect(mba).toContainText("Archived");
  await expect(mba.getByRole("button", { name: /Edit|Delete|Archive|Configure/ })).toHaveCount(0);
});

test("an access error on Application types clears on refresh without suggesting an empty register", async ({
  page,
}) => {
  let denied = true;
  await page.route("**/api/admissions/registers/applicationTypes?*", (route) =>
    denied
      ? route.fulfill({ status: 403, json: { detail: "Access denied" } })
      : route.fulfill({
          json: {
            items: [{ id: "ug", code: "UG", name: "Undergraduate", active: true, version: 1 }],
            totalElements: 1,
            counts: { total: 1, active: 1, additional: 0 },
          },
        }),
  );
  await page.goto(
    (process.env.ADMIN_PORTAL_URL ?? "").replace(/\/$/, "") + "/operations/application-types",
  );
  await expect(page.getByText("Application types unavailable")).toBeVisible();
  await expect(page.getByText("No application types found")).toHaveCount(0);
  const create = page.getByRole("button", { name: "New application type" });
  await expect(create).toHaveCount(0);
  denied = false;
  await page.getByRole("button", { name: "Refresh", exact: true }).click();
  await expect(page.getByText("Application types unavailable")).toHaveCount(0);
  await expect(page.getByText("Undergraduate", { exact: true })).toBeVisible();
  await expect(create).toBeVisible();
});
