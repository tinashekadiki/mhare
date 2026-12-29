// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("staff with setup access can preview and save application numbering under Admissions", async ({
  page,
}) => {
  await installStaffSession(page, "manager", "manager@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: "manager", displayName: "Admissions Manager", status: "ACTIVE" },
        roleAssignments: [],
        realmRoles: ["admissions-officer"],
        operationalAccess: true,
        effectivePermissionCodes: ["ADMISSIONS_SETUP_MANAGE"],
      },
    }),
  );
  let stored = { prefix: "A", sequenceDigits: 5, version: 0 };
  await page.route("**/api/admissions/defaults/application-number", async (route) => {
    if (route.request().method() === "PUT") {
      expect(route.request().postDataJSON()).toEqual({
        prefix: "UZ",
        sequenceDigits: 4,
        version: 0,
      });
      stored = { prefix: "UZ", sequenceDigits: 4, version: 1 };
    }
    await route.fulfill({ json: stored });
  });
  await page.goto(
    (process.env.ADMIN_PORTAL_URL ?? "http://localhost:3100") + "/operations/admissions-defaults",
  );
  await expect(page.getByText("A2700001", { exact: true })).toBeVisible();
  await page.getByLabel("Prefix", { exact: true }).fill("UZ");
  await page.getByLabel("Minimum sequence digits", { exact: true }).fill("4");
  await expect(page.getByText("UZ270001", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: "Save defaults" }).click();
  await expect(page.getByText("Application numbering saved", { exact: true })).toBeVisible();
  await page.reload();
  await expect(page.getByLabel("Prefix", { exact: true })).toHaveValue("UZ");
  await expect(page.getByRole("button", { name: "Save defaults" })).toBeDisabled();
});
