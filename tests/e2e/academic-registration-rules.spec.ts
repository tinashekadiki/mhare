// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";
import { academicPageFixture } from "../support/academic-page-fixture";

test("works with one registration table at a time and preserves the curriculum and search", async ({
  page,
}) => {
  const id = "00000000-0000-4000-8000-000000000098";
  await installStaffSession(page, id, "registrar@example.test");
  const catalogue = {
    programmes: [
      {
        id: "bsc",
        code: "BCS",
        name: "Bachelor of Science Honours Degree in Computer Science",
        owningAcademicUnitName: "Computer Science",
        programmeLevelName: "Undergraduate",
        status: "ACTIVE",
      },
      {
        id: "aero",
        code: "AEROV",
        name: "Aeronautical Engineering",
        owningAcademicUnitName: "Engineering",
        programmeLevelName: "Undergraduate",
        status: "ACTIVE",
      },
    ],
    programmeVersions: [{ id: "v1", programmeId: "bsc", versionCode: "2026", status: "APPROVED" }],
    academicPeriods: [{ id: "s1", code: "2026-S1", name: "Semester 1" }],
    curriculumModules: [
      { id: "algorithms", moduleCode: "CSC201", moduleName: "Algorithms" },
      { id: "programming", moduleCode: "CSC101", moduleName: "Programming" },
    ],
    registrationRequirements: [
      {
        id: "r1",
        moduleCode: "CSC201",
        requiredModuleCode: "CSC101",
        requirementType: "PREREQUISITE",
        minimumMark: 50,
        status: "ACTIVE",
      },
      {
        id: "r2",
        moduleCode: "CSC211",
        requiredModuleCode: "CSC201",
        requirementType: "COREQUISITE",
        minimumMark: null,
        status: "DRAFT",
      },
    ],
    registrationOfferings: [
      {
        id: "o1",
        academicPeriodId: "s1",
        moduleCode: "CSC101",
        capacityLimit: 40,
        timetableSlotsJson: '[{"dayOfWeek":"MONDAY","startsAt":"08:00","endsAt":"10:00"}]',
        status: "ACTIVE",
      },
    ],
  };
  await page.route("**/api/**", (route) => {
    const url = new URL(route.request().url());
    if (url.pathname.startsWith("/api/notifications/")) return route.fallback();
    if (url.pathname === "/api/core/me")
      return route.fulfill({
        json: {
          user: { id, keycloakUserId: id, displayName: "Academic officer", status: "ACTIVE" },
          realmRoles: [],
          roleAssignments: [],
          operationalAccess: true,
          effectivePermissionCodes: [
            "ACADEMIC_SETUP_PROGRAMME_VERSION_CREATE",
            "ACADEMIC_REGISTRATION_RULE_READ",
            "ACADEMIC_REGISTRATION_RULE_MANAGE",
            "ACADEMIC_REGISTRATION_RULE_APPROVE",
          ],
        },
      });
    const resource = url.pathname.split("/").pop()!;
    return route.fulfill({
      json: academicPageFixture(catalogue, resource, Object.fromEntries(url.searchParams)),
    });
  });
  await page.goto("/operations/academic-registration-rules");
  const programmeSearch = page.getByRole("searchbox", { name: "Search programmes" });
  const programmeLink = page.getByRole("link", { name: /Bachelor of Science/ });
  await expect(programmeLink).toBeVisible({ timeout: 30000 });
  await expect(page.getByRole("table")).toHaveCount(1);
  await expect(page.getByRole("tab")).toHaveCount(0);
  await expect(page.getByRole("combobox", { name: "Curriculum version" })).toHaveCount(0);
  catalogue.programmes.push(
    ...Array.from({ length: 24 }, (_, index) => ({
      id: "programme-" + index,
      code: "ZZ" + index,
      name: "Additional programme " + index,
      owningAcademicUnitName: "Engineering",
      programmeLevelName: "Undergraduate",
      status: "ACTIVE",
    })),
  );
  await page.reload();
  const pagination = page.locator("[data-emhare-pagination]:visible");
  await expect(pagination).toContainText("Page 1 of 2");
  expect(
    await pagination.evaluate((element) => {
      const panel = element.closest("section")!;
      return panel.scrollHeight <= panel.clientHeight + 1;
    }),
  ).toBe(true);
  await pagination.scrollIntoViewIfNeeded();
  await expect(pagination).toBeInViewport({ ratio: 0.8, timeout: 3000 });
  await pagination.getByText("2", { exact: true }).click();
  await page.getByRole("link", { name: "Additional programme 23" }).click();
  await expect(page.getByRole("heading", { name: /ZZ23/ })).toBeVisible();
  await page.goBack();
  await expect(pagination).toContainText("Page 2 of 2");
  await programmeSearch.fill("BCS");
  await expect(programmeLink).toBeVisible();
  await expect(page.getByText("AEROV")).toBeHidden();
  await programmeLink.press("Enter");
  await expect(page).toHaveURL(/programmeId=bsc/);
  await expect(page.getByRole("heading", { name: /BCS.*Computer Science/ })).toBeVisible();
  const requirements = page.getByRole("tab", { name: "Module requirements" });
  const offerings = page.getByRole("tab", { name: "Offering policies" });
  const period = page.getByRole("combobox", { name: "Academic period" });
  const addRequirement = page.getByRole("button", { name: "Add requirement" });
  const addPolicy = page.getByRole("button", { name: "Add offering policy" });
  const search = page.getByRole("searchbox", { name: "Search requirements" });
  await expect(requirements).toHaveAttribute("aria-selected", "true", { timeout: 30000 });
  await expect(page.getByRole("table")).toHaveCount(1);
  await expect(page.getByRole("link", { name: "CSC201" })).toHaveAttribute(
    "href",
    /module-requirements\/r1$/,
  );
  await expect(period).toBeHidden();
  await expect(addPolicy).toBeHidden();
  await expect(addRequirement).toBeEnabled();
  await expect(page.getByRole("button", { name: "Activate" })).toHaveCount(1);
  await addRequirement.click();
  await expect(page.getByRole("button", { name: "Create draft requirement" })).toBeEnabled();
  await page.getByRole("button", { name: "Cancel", exact: true }).click();
  await expect(page.getByRole("dialog")).toBeHidden();
  await search.fill("CSC");
  await page.getByRole("button", { name: "Filter Status" }).click();
  const statusFilter = page.getByRole("searchbox", { name: "Filter Status" });
  await statusFilter.fill("DRAFT");
  await expect(page.getByRole("link", { name: "CSC201" })).toBeHidden();
  await requirements.press("ArrowRight");
  await expect(offerings).toHaveAttribute("aria-selected", "true", { timeout: 30000 });
  await expect(page.getByRole("table")).toHaveCount(1);
  await expect(page.getByText("Monday 08:00–10:00")).toBeVisible();
  await expect(period).toContainText("Semester 1");
  await expect(addRequirement).toBeHidden();
  await expect(page.getByRole("searchbox", { name: "Search offering policies" })).toHaveValue("");
  await expect(page.getByRole("columnheader", { name: "Actions" })).toHaveCount(0);
  await expect(page.getByRole("searchbox", { name: "Filter Status" })).toHaveCount(0);
  await addPolicy.click();
  await page.getByRole("button", { name: "Add slot" }).click();
  const removeSlot = page.getByRole("button", { name: "Remove timetable slot" });
  await expect(removeSlot).toHaveCount(2);
  await removeSlot.last().click();
  await expect(removeSlot).toHaveCount(1);
  await page.getByRole("button", { name: "Cancel", exact: true }).click();
  await expect(page.getByRole("dialog")).toBeHidden();
  await requirements.click();
  await expect(search).toHaveValue("CSC");
  await expect(statusFilter).toHaveValue("DRAFT");
  await expect(page.getByRole("combobox", { name: "Curriculum version" })).toContainText("2026");
  await expect(period).toBeHidden();
  await page.getByRole("link", { name: "Back to programmes" }).click();
  await expect(programmeSearch).toHaveValue("BCS");
  await programmeSearch.clear();
  await page.getByText("AEROV", { exact: true }).click();
  await expect(page).toHaveURL(/programmeId=aero/);
  await page.reload();
  await expect(page.getByText("No curriculum versions for this programme.")).toBeVisible();
  await expect(page.getByRole("link", { name: "Open curriculum" })).toHaveAttribute(
    "href",
    /curriculum\?programmeId=aero$/,
  );
  await expect(page.getByRole("table")).toHaveCount(0);
  await expect(addRequirement).toBeHidden();
  await page.goBack();
  await expect(programmeSearch).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(
    true,
  );
});
