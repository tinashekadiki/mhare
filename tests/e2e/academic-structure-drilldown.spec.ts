import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("Academic Structure browses the hierarchy and imports within a draft curriculum", async ({
  page,
}) => {
  test.setTimeout(90_000);
  const staffId = "00000000-0000-4000-8000-000000000097";
  const catalogueRows = <T>(buildRow: (number: string) => T) =>
    Array.from({ length: 27 }, (_, index) => buildRow(String(index + 1).padStart(2, "0")));
  const unit = (id: string, name: string, parentId: string | null = null) => {
    const type = parentId ? "DEPARTMENT" : "FACULTY";
    return {
      id,
      code: id,
      name,
      parentId,
      academicUnitTypeId: type,
      academicUnitTypeCode: type,
      status: "ACTIVE",
    };
  };
  const programme = (id: string, name: string, departmentId: string) => ({
    id,
    code: id,
    name,
    owningAcademicUnitId: departmentId,
    minimumDurationPeriods: 3,
    maximumDurationPeriods: 8,
    programmeLevelName: "Undergraduate",
    status: "ACTIVE",
  });
  const version = (code: string, status: string) => ({
    id: code.toLowerCase().replace(" ", "-"),
    versionCode: code,
    status,
    effectiveFrom: "2000-01-01",
    effectiveTo: null,
    curriculumModuleCount: 1,
    totalCredits: 12,
  });

  await installStaffSession(page, staffId, "academic-structure@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: {
          id: staffId,
          keycloakUserId: staffId,
          displayName: "Academic Setup Staff",
          status: "ACTIVE",
        },
        realmRoles: [],
        roleAssignments: [],
        effectivePermissionCodes: [
          "ACADEMIC_SETUP_UNIT_UPDATE",
          "ACADEMIC_SETUP_PROGRAMME_UPDATE",
          "ACADEMIC_SETUP_MODULE_UPDATE",
          "ACADEMIC_SETUP_UNIT_CREATE",
          "ACADEMIC_SETUP_MODULE_CREATE",
          "ACADEMIC_SETUP_PROGRAMME_CREATE",
          "ACADEMIC_SETUP_PROGRAMME_READ",
          "ACADEMIC_SETUP_PROGRAMME_VERSION_CREATE",
          "ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE",
        ],
        operationalAccess: true,
      },
    }),
  );
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, {
      json: {
        academicUnitTypes: [
          { id: "FACULTY", name: "Faculty", leafAllowed: false, status: "ACTIVE", levelOrder: 1 },
          {
            id: "DEPARTMENT",
            name: "Department",
            leafAllowed: true,
            status: "ACTIVE",
            levelOrder: 2,
          },
        ],
        academicUnits: [
          unit("science", "Faculty of Science"),
          ...catalogueRows((number) =>
            unit(`department-${number}`, `Science Department ${number}`, "science"),
          ),
          unit("arts", "Other Faculty"),
          unit("history", "History Department", "arts"),
        ],
        programmes: [
          programme("other-programme", "Unrelated Programme", "department-01"),
          ...catalogueRows((number) =>
            programme(`programme-${number}`, `Science Programme ${number}`, "department-27"),
          ),
        ],
        modules: [
          {
            id: "science-module",
            code: "SCI101",
            name: "Department Module",
            owningAcademicUnitId: "department-27",
            status: "ACTIVE",
          },
          {
            id: "other-module",
            code: "HIS101",
            name: "Foreign Module",
            owningAcademicUnitId: "history",
            status: "ACTIVE",
          },
        ],
        programmeTypes: [
          { id: "degree", code: "BD", name: "Bachelor’s Degrees", status: "ACTIVE" },
        ],
        programmeLevels: [
          { id: "undergraduate", code: "UG", name: "Undergraduate", status: "ACTIVE" },
        ],
        academicYears: [],
        academicPeriods: [],
      },
    }),
  );
  await page.route("**/api/academic/{registers,lookups}/programmeVersions?*", (route) =>
    fulfillAcademicPage(route, {
      json: [
        ...catalogueRows((number) => version(`Approved ${number}`, "APPROVED")),
        ...catalogueRows((number) => version(`Historic ${number}`, "RETIRED")),
        version("Working", "DRAFT"),
      ],
    }),
  );
  await page.route("**/api/academic/{registers,lookups}/curriculumModules?*", (route) => {
    const versionId = new URL(route.request().url()).searchParams.get("programmeVersionId");
    return fulfillAcademicPage(route, {
      json: [
        {
          id: "placement",
          moduleCode: "SCI101",
          moduleName:
            versionId === "approved-27" ? "Current Science Module" : "Historic Science Module",
          periodNumber: 2,
          moduleType: "COMPULSORY",
          creditValue: 12,
          minimumMarkRequired: 50,
        },
      ],
    });
  });

  await page.route("**/api/academic/compact-records/academic-units/*", (route) => {
    const id = new URL(route.request().url()).pathname.split("/").at(-1);
    const title = id === "science" ? "Faculty of Science" : "Science Department 27";
    return route.fulfill({
      json: {
        details: {
          title,
          reference: id,
          facts: [
            { label: "Name", value: title },
            { label: "Code", value: id },
            { label: "Status", value: "ACTIVE" },
            { label: "Type", value: id === "science" ? "Faculty" : "Department" },
          ],
        },
      },
    });
  });
  await page.route("**/api/academic/programmes/programme-27", (route) =>
    route.fulfill({
      json: {
        ...programme("programme-27", "Science Programme 27", "department-27"),
        awardName: "Science",
        minimumDurationYears: 8,
        maximumDurationYears: 12,
      },
    }),
  );
  await page.route("**/api/academic/compact-records/programme-versions/*", (route) => {
    const draft = route.request().url().endsWith("/working");
    return route.fulfill({
      json: {
        details: {
          title: draft ? "Working" : "Approved 27",
          reference: "programme-27",
          facts: [
            { label: "Status", value: draft ? "DRAFT" : "APPROVED" },
            { label: "Programme ID", value: "programme-27" },
          ],
        },
      },
    });
  });

  const scopedRequests: string[] = [];
  await page.route("**/api/academic/catalogue-imports/templates", (route) =>
    route.fulfill({
      json: [
        {
          path: "programmes",
          label: "Programmes",
          permission: "ACADEMIC_SETUP_PROGRAMME_CREATE",
          columns: [
            "code",
            "name",
            "ownerCode",
            "typeCode",
            "levelCode",
            "awardName",
            "minimumDurationYears",
            "maximumDurationYears",
            "legacyProgrammeCode",
          ],
          exampleCsv: "",
        },
        {
          path: "curriculum-modules",
          label: "Curriculum Modules",
          permission: "ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE",
          columns: ["programmeCode", "versionCode", "moduleCode"],
          exampleCsv: "programmeCode,versionCode,moduleCode\nEX,2027,SCI101",
        },
      ],
    }),
  );
  await page.route("**/api/academic/catalogue-imports/curriculum-modules", (route) => {
    const payload = route.request().postData() ?? "";
    scopedRequests.push(payload);
    const mode = payload.includes("APPLY") ? "APPLY" : "PREVIEW";
    return route.fulfill({
      json: {
        mode,
        digest: "working-digest",
        rowCount: 1,
        sample: [{ programmeCode: "programme-27", versionCode: "Working", moduleCode: "SCI101" }],
      },
    });
  });

  const programmeRequests: string[] = [];
  await page.route("**/api/academic/catalogue-imports/programmes", (route) => {
    const payload = route.request().postData() ?? "";
    programmeRequests.push(payload);
    return route.fulfill({
      json: {
        mode: payload.includes("APPLY") ? "APPLY" : "PREVIEW",
        digest: "multi-owner",
        rowCount: 2,
        sample: [
          { rowNumber: "2", code: "HISTORY12345", ownerCode: "history" },
          { rowNumber: "3", code: "SCI", ownerCode: "department-27" },
        ],
        errors: [],
        skipped: [],
      },
    });
  });

  await page.goto("/operations/programmes");
  await page.getByRole("button", { name: "Import programmes", exact: true }).click();
  const programmeImport = page.getByRole("dialog", { name: "Import programmes" });
  await programmeImport.getByRole("link", { name: "Import by owner code" }).click();
  for (const [label, option] of [
    ["Programme type codes", "Bachelor’s Degrees"],
    ["Programme level codes", "Undergraduate"],
    ["Department codes", "history · History Department"],
  ] as const) {
    if (label === "Department codes") await page.getByText(/Eligible departments/).click();
    await page.getByLabel(label, { exact: true }).click();
    if (label === "Department codes")
      await page.getByRole("combobox", { expanded: true }).fill("History");
    await expect(page.getByRole("option", { name: new RegExp(option) })).toBeVisible();
    await page.keyboard.press("Escape");
  }
  await page.getByLabel("Catalogue file").setInputFiles({
    name: "all.csv",
    mimeType: "text/csv",
    buffer: Buffer.from(
      "code,name,ownerCode,typeCode,levelCode,awardName,minimumDurationYears,maximumDurationYears,legacyProgrammeCode\nHISTORY12345,History,history,BD,UG,History,1.5,4,\nSCI,Science,department-27,BD,UG,Science,1.5,4,",
    ),
  });
  await page.getByRole("button", { name: "Preview file" }).click();
  await expect(page.getByText("2 Programmes validated.", { exact: false })).toBeVisible();
  await expect(
    page.getByText(/Imported programme codes can have up to 12 characters/),
  ).toBeVisible();
  await expect(page.getByRole("cell", { name: "HISTORY12345" })).toBeVisible();
  await page.getByRole("button", { name: "Import records" }).click();
  await page.getByRole("dialog").getByRole("button", { name: "Import records" }).click();
  await expect(page.getByRole("heading", { name: "Import complete" })).toBeVisible();
  expect(programmeRequests).toHaveLength(2);
  for (const request of programmeRequests) expect(request).not.toContain('name="scopeId"');
  await page.getByRole("link", { name: "Back to Programmes" }).click();
  await page.getByRole("button", { name: "Import programmes", exact: true }).click();
  await programmeImport.getByRole("button", { name: "Owning academic unit" }).click();
  await expect(page.getByRole("option", { name: "science · Faculty of Science" })).toHaveCount(0);
  await page.getByRole("combobox", { expanded: true }).fill("Science Department 27");
  await page.getByRole("option", { name: "department-27 · Science Department 27" }).click();
  await expect(programmeImport.getByRole("link", { name: "Continue to import" })).toHaveAttribute(
    "href",
    /dataset=programmes&unitId=department-27/,
  );

  await page.goto("/operations/modules");
  await page.getByRole("button", { name: "Import Modules", exact: true }).click();
  const moduleImport = page.getByRole("dialog", { name: "Import Modules" });
  await expect(moduleImport.getByRole("link", { name: "Import by owner code" })).toHaveAttribute(
    "href",
    /dataset=modules&byOwnerCode=1/,
  );
  await moduleImport.getByRole("button", { name: "Owning academic unit" }).click();
  await page.getByRole("combobox", { expanded: true }).fill("History");
  await page.getByRole("option", { name: "history · History Department" }).click();
  await expect(moduleImport.getByRole("link", { name: "Continue to import" })).toHaveAttribute(
    "href",
    /dataset=modules&unitId=history/,
  );

  await page.goto("/operations/register-records/academic-units/science");
  const recordHeading = page.getByRole("heading", { name: "Faculty of Science" });
  await expect(recordHeading).toBeVisible();
  await expect(page.getByRole("region", { name: "Record information" })).toContainText("Type");
  await expect(page.getByRole("region", { name: "Record information" })).not.toContainText(
    "Status",
  );
  await expect(page.getByRole("navigation", { name: "Breadcrumb" })).toContainText(
    "Faculty of Science",
  );
  const related = page.getByRole("region", { name: "Related academic records" });
  await expect(related.getByRole("tab", { name: /Child units/ })).toBeVisible();
  await expect(related.getByRole("tab", { name: /Modules/ })).toHaveCount(0);
  await expect(related.getByText(/1–25 of 27/)).toBeVisible();
  await related.getByRole("button", { name: "Filter Name" }).click();
  await related.getByRole("searchbox", { name: "Filter Name" }).fill("department 27");
  await expect(related.getByText(/1–1 of 1/)).toBeVisible();
  await related.getByRole("button", { name: "Clear filter for Name" }).click();
  const sort = related.getByRole("button", { name: "Sort by Name" });
  await sort.click();
  await sort.click();
  await expect(related.locator("tbody tr").first()).toContainText("Science Department 27");
  const resize = related.getByRole("separator", { name: "Resize Name" });
  if ((page.viewportSize()?.width ?? 0) > 900) {
    await resize.scrollIntoViewIfNeeded();
    const box = (await resize.boundingBox())!;
    const header = related
      .locator("th")
      .filter({ has: page.getByRole("separator", { name: "Resize Name" }) });
    const before = (await header.boundingBox())!.width;
    await page.mouse.move(box.x + box.width / 2, box.y + box.height / 2);
    await page.mouse.down();
    await page.mouse.move(box.x + 100, box.y + box.height / 2, { steps: 6 });
    await page.mouse.up();
    await expect.poll(async () => (await header.boundingBox())!.width).toBeGreaterThan(before + 50);
    await resize.dblclick();
    await expect(resize).toHaveAttribute("aria-valuenow", "152");
  }
  await resize.press("ArrowRight");
  await expect(resize).not.toHaveAttribute("aria-valuenow", "152");
  await page.getByRole("tab", { name: "Audit", exact: true }).click();
  await expect(page).toHaveURL(/tab=audit/);
  await expect(recordHeading).toBeVisible();
  await page.getByRole("tab", { name: "Details", exact: true }).click();
  await expect(page.getByRole("region", { name: "Record information" })).toBeVisible();
  await expect(page.getByRole("link", { name: "View departments" })).toHaveAttribute(
    "href",
    /academic-structure\?unitId=science/,
  );
  await expect(page.getByRole("link", { name: "Import departments" })).toHaveAttribute(
    "href",
    /dataset=units&unitId=science/,
  );

  await page.goto("/operations/register-records/academic-units/department-27");
  await expect(page.getByRole("link", { name: "Import Modules" })).toHaveAttribute(
    "href",
    /dataset=modules&unitId=department-27/,
  );
  await expect(page.getByRole("link", { name: "Import programmes" })).toHaveAttribute(
    "href",
    /dataset=programmes&unitId=department-27/,
  );
  await expect(page.getByRole("link", { name: "New Module" })).toHaveAttribute(
    "href",
    /unitId=department-27&action=create/,
  );

  await expect(related.getByRole("tab", { name: /Programmes/ })).toBeVisible();
  await expect(related.getByText("Unrelated Programme")).toHaveCount(0);
  await related.getByRole("tab", { name: /Modules/ }).click();
  await expect(related.getByRole("link", { name: "Department Module" })).toBeVisible();
  await expect(related.getByText("Foreign Module")).toHaveCount(0);
  await page.goto("/operations/records/programmes/programme-27");
  await expect(page.getByRole("link", { name: "Import versions" })).toHaveAttribute(
    "href",
    /dataset=programme-versions&programmeId=programme-27/,
  );
  await page.getByRole("tab", { name: "Draft", exact: true }).click();
  await page.getByRole("button", { name: "Open version Working" }).click();
  await expect(page.getByRole("link", { name: "Import curriculum Modules" })).toHaveAttribute(
    "href",
    /dataset=curriculum-modules&programmeId=programme-27&versionId=working/,
  );

  await page.goto("/operations/register-records/programme-versions/approved-27");
  await expect(page.getByRole("heading", { name: "Approved 27" })).toBeVisible();
  await expect(page.getByRole("link", { name: "Import curriculum Modules" })).toHaveCount(0);
  await page.goto("/operations/register-records/programme-versions/working");
  await expect(page.getByRole("link", { name: "Import curriculum Modules" })).toHaveAttribute(
    "href",
    /dataset=curriculum-modules&programmeId=programme-27&versionId=working/,
  );

  await page.goto("/operations/catalogue-imports");
  await expect(
    page.getByText("Open the register or academic unit", { exact: false }),
  ).toBeVisible();
  await expect(page.getByLabel("Catalogue file")).toHaveCount(0);

  await page.goto("/operations/academic-structure");
  const treeRows = page.getByRole("table").first().locator("tbody tr");
  await expect(treeRows.nth(0)).toContainText("Faculty of Science");
  await expect(treeRows.nth(1)).toContainText("Science Department 01");
  await expect(treeRows.nth(24)).toContainText("Science Department 24");
  await expect(page.getByRole("link", { name: "Catalogue imports", exact: true })).toHaveCount(0);
  await expect(page.getByRole("link", { name: "Import top-level academic units" })).toHaveAttribute(
    "href",
    /dataset=units&root=1/,
  );
  await expect(page.getByRole("columnheader", { name: "Parent", exact: true })).toHaveCount(0);
  await page.getByRole("button", { name: "Page 2", exact: true }).click();
  await expect(page.getByText("Under Faculty of Science", { exact: true }).first()).toBeVisible();
  await expect(treeRows.nth(0)).toContainText("Science Department 25");
  await expect(treeRows.nth(3)).toContainText("Other Faculty");
  await expect(treeRows.nth(4)).toContainText("History Department");
  await page.getByRole("button", { name: "Page 1", exact: true }).click();
  await page.getByRole("button", { name: "Open Faculty of Science", exact: true }).click();
  const departments = page.getByRole("region", { name: "Child academic units" });
  await expect(departments.getByText("Page 1 of 2")).toBeVisible();
  await expect(departments.getByText("History Department")).toHaveCount(0);
  await expect(departments.getByRole("link", { name: "Import child units" })).toHaveAttribute(
    "href",
    /dataset=units&unitId=science/,
  );
  await departments.getByRole("button", { name: "New Department" }).click();
  const childDrawer = page.getByRole("region", { name: "Create academic unit" });
  const parent = childDrawer.getByLabel(/Parent unit/).first();
  await expect(parent).toContainText("science · Faculty of Science");
  await expect(parent).toBeDisabled();
  await childDrawer.getByRole("button", { name: "Cancel", exact: true }).click();
  await departments.getByRole("button", { name: "Page 2", exact: true }).click();
  await departments
    .getByRole("button", { name: "Open Science Department 27", exact: true })
    .click();

  await page.getByRole("button", { name: "Change parent", exact: true }).click();
  const editUnit = page.getByRole("region", { name: "Edit academic unit" });
  const newParent = editUnit.getByLabel(/Parent unit/).first();
  const unitType = editUnit.getByLabel(/Unit type/).first();
  const menuSearch = page.getByRole("listbox").getByRole("combobox", { expanded: true });
  await unitType.click();
  await menuSearch.fill("Facul");
  await expect(page.getByRole("option", { name: /Department/ })).toHaveCount(0);
  await page.getByRole("option", { name: /Faculty/ }).click();
  await expect(newParent).toHaveCount(0);
  await unitType.click();
  await page.getByRole("option", { name: /Department/ }).click();
  await newParent.click();
  await menuSearch.fill("Other");
  await page.getByRole("option", { name: /Other Faculty/ }).click();
  await expect(newParent).toContainText("Other Faculty");
  await editUnit.getByRole("button", { name: "Cancel", exact: true }).click();
  const modules = page.getByRole("region", { name: "Modules", exact: true });
  await modules.getByRole("link", { name: "Edit Department Module" }).click();
  const editModule = page.getByRole("region", { name: "Edit Module", exact: true });
  const nextOwner = editModule.getByLabel(/Owning academic unit/).first();
  await nextOwner.click();
  await menuSearch.fill("History");
  await expect(page.getByRole("option", { name: /Science Department/ })).toHaveCount(0);
  await page.getByRole("option", { name: /History Department/ }).click();
  await expect(nextOwner).toContainText("History Department");
  await editModule.getByRole("button", { name: "Cancel", exact: true }).click();
  await page.getByRole("link", { name: "Back to Academic Structure" }).click();
  await expect(modules.getByText("Department Module")).toBeVisible();
  await expect(modules.getByText("Foreign Module")).toHaveCount(0);
  await expect(modules.getByRole("link", { name: "Import Modules" })).toHaveAttribute(
    "href",
    /dataset=modules&unitId=department-27/,
  );
  await expect(modules.getByRole("link", { name: "New Module" })).toHaveAttribute(
    "href",
    /unitId=department-27&action=create/,
  );
  await modules.getByRole("link", { name: "New Module" }).click();
  const moduleCreation = page.getByRole("region", { name: "Create Module" });
  const moduleOwner = moduleCreation.getByLabel(/Owning academic unit/).first();
  await expect(moduleOwner).toContainText("department-27 · Science Department 27");
  await expect(moduleOwner).toBeDisabled();
  await moduleCreation.getByRole("button", { name: "Cancel", exact: true }).click();
  await page.getByRole("link", { name: "Back to Academic Structure" }).click();
  await expect(modules.getByText("Department Module")).toBeVisible();
  const programmes = page.getByRole("region", { name: "Programmes" });
  await expect(programmes.getByText("Page 1 of 2")).toBeVisible();
  await expect(programmes.getByText("Unrelated Programme")).toHaveCount(0);
  await expect(programmes.getByRole("link", { name: "Import programmes" })).toHaveAttribute(
    "href",
    /dataset=programmes&unitId=department-27/,
  );
  await programmes.getByRole("link", { name: "Edit Science Programme 01", exact: true }).click();
  const editProgramme = page.getByRole("region", { name: "Edit programme", exact: true });
  const programmeOwner = editProgramme.getByLabel(/Owning academic unit/).first();
  await programmeOwner.click();
  await menuSearch.fill("History");
  await expect(page.getByRole("option", { name: /Science Department/ })).toHaveCount(0);
  await page.getByRole("option", { name: /History Department/ }).click();
  await expect(programmeOwner).toContainText("History Department");
  await editProgramme.getByRole("button", { name: "Cancel", exact: true }).click();
  await page.getByRole("link", { name: "Back to Academic Structure" }).click();
  await programmes.getByRole("button", { name: "Page 2", exact: true }).click();
  await programmes.getByRole("button", { name: "Open Science Programme 27", exact: true }).click();

  const versions = page.getByRole("region", { name: "Curriculum versions" });
  await expect(versions.getByText("Page 1 of 2")).toBeVisible();
  await expect(versions.getByText("Historic 01", { exact: true })).toHaveCount(0);
  await versions.getByRole("button", { name: "Page 2", exact: true }).click();
  await versions.getByRole("button", { name: "Open version Approved 27", exact: true }).click();
  const activeVersion = page.getByRole("dialog", { name: "Curriculum version Approved 27" });
  await expect(activeVersion.getByText("Current Science Module")).toBeVisible();
  await expect(activeVersion.getByRole("link", { name: "Import curriculum Modules" })).toHaveCount(
    0,
  );
  await activeVersion.getByRole("button", { name: "Back to versions" }).click();

  await versions.getByRole("tab", { name: "Inactive", exact: true }).click();
  await expect(versions.getByText("Page 1 of 2")).toBeVisible();
  await expect(versions.getByText("Approved 01", { exact: true })).toHaveCount(0);
  await versions.getByRole("button", { name: "Page 2", exact: true }).click();
  await versions.getByRole("button", { name: "Open version Historic 27", exact: true }).click();
  const inactiveVersion = page.getByRole("dialog", { name: "Curriculum version Historic 27" });
  await expect(inactiveVersion.getByText("Historic Science Module")).toBeVisible();
  await inactiveVersion.getByRole("button", { name: "Back to versions" }).click();
  await expect(versions.getByRole("link", { name: "Import versions" })).toHaveAttribute(
    "href",
    /dataset=programme-versions&programmeId=programme-27/,
  );
  await versions.getByRole("tab", { name: "Draft", exact: true }).click();
  await versions.getByRole("button", { name: "Open version Working" }).click();
  await page
    .getByRole("dialog", { name: "Curriculum version Working" })
    .getByRole("link", { name: "Import curriculum Modules" })
    .click();
  await expect(page.getByText("programmeCode=programme-27")).toBeVisible();
  await expect(page.getByText("versionCode=Working")).toBeVisible();
  await page.getByLabel("Catalogue file").setInputFiles({
    name: "working.csv",
    mimeType: "text/csv",
    buffer: Buffer.from("programmeCode,versionCode,moduleCode\nprogramme-27,Working,SCI101"),
  });
  await page.getByRole("button", { name: "Preview file" }).click();
  await expect(page.getByRole("heading", { name: "Preview complete" })).toBeVisible();
  await page.getByRole("button", { name: "Import records" }).click();
  await page.getByRole("dialog").getByRole("button", { name: "Import records" }).click();
  await expect(page.getByRole("heading", { name: "Import complete" })).toBeVisible();
  expect(scopedRequests).toHaveLength(2);
  for (const payload of scopedRequests) expect(payload).toMatch(/name="scopeId"\r?\n\r?\nworking/);
  expect(scopedRequests[1]).toMatch(/name="expectedDigest"\r?\n\r?\nworking-digest/);
  await page.getByRole("link", { name: "Back to Academic Structure" }).click();
  const restoredVersion = page.getByRole("dialog", { name: "Curriculum version Working" });
  await expect(restoredVersion).toBeVisible();
  await restoredVersion.getByRole("button", { name: "Back to versions" }).click();
  await page.getByRole("button", { name: "Science Department 27", exact: true }).click();
  await expect(programmes.getByText("Page 1 of 2")).toBeVisible();
});
