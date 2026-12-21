// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("an application type covers 901 programmes with one rule and saves only the exception", async ({
  page,
}) => {
  test.setTimeout(90_000);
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
  await drawer
    .getByLabel("Change reason")
    .fill("Exclude the specialist programme from this route.");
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
