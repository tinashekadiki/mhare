// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
import { installStaffSession } from "./support/staff-session-fixture";

for (const [pageName, collection, title, label, newCode, tab] of [
  ["academic-structure", "units", "academic unit", "Code", "SCIT"],
  ["modules", "modules", "Module", "Module code", "CSC102"],
  ["programmes", "programmes", "programme", "Programme code", "BSCS"],
  ["academic-structure", "unit-types", "academic unit type", "Code", "FAC", "Hierarchy levels"],
  ["programmes", "programme-levels", "programme level", "Code", "UGRAD", "Programme levels"],
  ["programmes", "programme-types", "programme type", "Code", "DEGR", "Programme types"],
] as const) {
  test(`staff can correct the active ${title} code and retry after a duplicate`, async ({
    page,
  }) => {
    const staffId = "00000000-0000-4000-8000-000000000097";
    await installStaffSession(page, staffId, "catalogue-editor@example.test");
    await page.route("**/api/core/me", (route) =>
      route.fulfill({
        json: {
          user: {
            id: staffId,
            keycloakUserId: staffId,
            displayName: "Catalogue Staff",
            status: "ACTIVE",
          },
          realmRoles: [],
          roleAssignments: [],
          operationalAccess: true,
          effectivePermissionCodes: [
            "ACADEMIC_SETUP_UNIT_UPDATE",
            "ACADEMIC_SETUP_UNIT_TYPE_UPDATE",
            "ACADEMIC_SETUP_PROGRAMME_LEVEL_UPDATE",
            "ACADEMIC_SETUP_PROGRAMME_TYPE_UPDATE",
            "ACADEMIC_SETUP_PROGRAMME_UPDATE",
            "ACADEMIC_SETUP_MODULE_UPDATE",
          ],
        },
      }),
    );
    const active = { status: "ACTIVE", version: 3 };
    const unit = {
      ...active,
      id: "science",
      name: "Science",
      code: "FAEFS",
      academicUnitTypeId: "school",
      academicUnitTypeCode: "SCHOOL",
      parentId: null,
    };
    const ownership = {
      ...active,
      owningAcademicUnitId: unit.id,
      owningAcademicUnitName: unit.name,
    };
    const module = {
      ...ownership,
      id: "module",
      name: "Programming",
      code: "CSC101",
      description: "Introduction to programming",
      creditValue: 12,
      academicLevel: 1,
    };
    const programme = {
      ...ownership,
      id: "programme",
      name: "Computing",
      code: "BSC",
      programmeTypeId: "degree",
      programmeLevelId: "ug",
      programmeLevelName: "Undergraduate",
      awardName: "Bachelor of Science",
      minimumDurationPeriods: 8,
      maximumDurationPeriods: 12,
    };
    const unitType = {
      ...active,
      id: "school",
      name: "School",
      code: "SCHOOL",
      levelOrder: 1,
      leafAllowed: true,
    };
    const programmeType = { ...active, id: "degree", name: "Degree", code: "DEG" };
    const programmeLevel = { ...active, id: "ug", name: "Undergraduate", code: "UG", sortOrder: 1 };
    const record = {
      units: unit,
      modules: module,
      programmes: programme,
      "unit-types": unitType,
      "programme-types": programmeType,
      "programme-levels": programmeLevel,
    }[collection];
    await page.route(academicPageRoute, (route) =>
      fulfillAcademicPage(route, {
        json: {
          academicUnitTypes: [unitType],
          academicUnits: [unit],
          modules: [module],
          programmes: [programme],
          programmeTypes: [programmeType],
          programmeLevels: [programmeLevel],
          academicYears: [],
          academicPeriods: [],
        },
      }),
    );
    const updates: unknown[] = [];
    await page.route(`**/api/academic/${collection}/${record.id}`, (route) => {
      const request = route.request();
      const body = request.postDataJSON();
      updates.push({ method: request.method(), ...body });
      if (body.code === "TAKEN")
        return route.fulfill({ status: 400, json: { detail: "Code already exists." } });
      record.code = body.code;
      return route.fulfill({ json: record });
    });

    await page.goto(`/operations/${pageName}`);
    if (tab) await page.getByRole("tab", { name: new RegExp(tab) }).click();
    await page.getByRole("button", { name: "Edit", exact: true }).click();
    const editor = page.getByRole(tab ? "dialog" : "region", {
      name: `Edit ${title}`,
      exact: true,
    });
    const code = editor.getByLabel(label, { exact: true });
    await expect(code).toBeEditable();
    if (collection === "units") await expect(code).toHaveValue("FAEFS");
    if (collection === "unit-types") await expect(editor.getByLabel("Level order")).toBeDisabled();
    const save = editor.getByRole("button", { name: "Save changes" });
    const cancel = editor.getByRole("button", { name: "Cancel" });
    if (tab) await expect(editor).toHaveAttribute("data-state", "open");
    if (page.viewportSize()!.width >= 640 && collection === "units") {
      const faculty = editor.getByLabel("Legacy faculty code");
      const department = editor.getByLabel("Legacy department code");
      expect((await faculty.boundingBox())!.y).toBe((await department.boundingBox())!.y);
    }
    if (
      page.viewportSize()!.width >= 640 &&
      (collection === "unit-types" || collection === "programmes")
    ) {
      const pairedInput = editor.getByLabel(
        collection === "unit-types" ? "Level order" : "Legacy programme code",
      );
      expect((await code.boundingBox())!.y).toBe((await pairedInput.boundingBox())!.y);
    }
    await expect(save).toBeInViewport({ ratio: 1 });
    const cancelRect = (await cancel.boundingBox())!;
    const saveRect = (await save.boundingBox())!;
    expect(saveRect.y).toBe(cancelRect.y);
    expect(saveRect.height).toBe(cancelRect.height);
    expect(saveRect.x - cancelRect.x - cancelRect.width).toBeGreaterThanOrEqual(8);
    expect(saveRect.x + saveRect.width).toBeLessThanOrEqual(page.viewportSize()!.width);
    expect(await save.evaluate((button) => getComputedStyle(button).backgroundColor)).not.toBe(
      await cancel.evaluate((button) => getComputedStyle(button).backgroundColor),
    );
    const originalCode = record.code;
    await code.fill("TEMP");
    await cancel.click();
    await expect(editor).toBeHidden();
    await page.getByRole("button", { name: "Edit", exact: true }).click();
    await expect(code).toHaveValue(originalCode);
    expect(updates).toHaveLength(0);

    if (collection === "programmes")
      await editor.getByLabel("Change reason").fill("Correcting the programme code");
    await code.fill("TAKEN");
    await save.click();
    await expect(page.getByText("Code already exists.", { exact: true })).toBeVisible();
    await page.getByRole("button", { name: "OK", exact: true }).click();
    await expect(code).toHaveValue("TAKEN");
    await code.fill(newCode);
    await save.click();
    await expect(editor).toBeHidden();
    await expect(page.getByText(newCode, { exact: true }).first()).toBeVisible();
    expect(updates).toEqual(
      ["TAKEN", newCode].map((code) =>
        expect.objectContaining({ method: "PUT", code, expectedVersion: 3 }),
      ),
    );
  });
}
