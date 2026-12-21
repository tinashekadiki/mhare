// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";
import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";

test("staff can leave a running preview, reload and recover it from import activity", async ({
  page,
}) => {
  const userId = "academic-import-activity";
  const permission = "ACADEMIC_SETUP_UNIT_CREATE";
  const jobId = "09793977-293d-45cd-aa2a-853127b07dbd";
  const jobs = "/api/academic/catalogue-imports/jobs";
  const filename = "departments.csv";
  const started = new Date().toISOString();
  let running = true;
  let uploads = 0;
  const job = () => ({
    id: jobId,
    dataset: "units",
    rootOnly: true,
    label: "Academic units",
    mode: "PREVIEW",
    filename,
    createdAt: started,
    updatedAt: started,
    state: running ? "RUNNING" : "SUCCEEDED",
    completed: running ? 1 : 2,
    total: 2,
    rowCount: 2,
    sampleCount: 2,
    errorCount: 0,
    skippedCount: 0,
    canSkip: false,
    skipExistingCodes: false,
    digest: "validated-file",
  });
  await page.route("**/api/**", (route) => route.fulfill({ json: [] }));
  await installStaffSession(page, userId, "academic-import-activity@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: userId, displayName: "Academic officer" },
        roleAssignments: [],
        realmRoles: ["system-admin"],
        effectivePermissionCodes: [permission],
        operationalAccess: true,
      },
    }),
  );
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, { json: { academicUnits: [], academicUnitTypes: [] } }),
  );
  await page.route("**/api/academic/catalogue-imports/templates", (route) =>
    route.fulfill({
      json: [
        {
          path: "units",
          label: "Academic units",
          columns: ["code", "name"],
          exampleCsv: "code,name\n",
          permission,
        },
      ],
    }),
  );
  await page.route("**" + jobs + "/units", (route) => {
    expect(route.request().method()).toBe("POST");
    uploads++;
    return route.fulfill({ status: 202, json: job() });
  });
  await page.route("**" + jobs + "?**", (route) => {
    const params = new URL(route.request().url()).searchParams;
    expect(params.get("size")).toBe("10");
    const items = uploads && filename.includes(params.get("search") ?? "") ? [job()] : [];
    return route.fulfill({
      json: { items, totalElements: items.length, activeCount: uploads && running ? 1 : 0 },
    });
  });
  await page.route("**" + jobs + "/" + jobId, (route) => route.fulfill({ json: job() }));
  await page.route("**" + jobs + "/" + jobId + "/rows?**", (route) =>
    route.fulfill({
      json: {
        items: [
          { code: "SCI", name: "Science" },
          { code: "ENG", name: "Engineering" },
        ],
        totalElements: 2,
      },
    }),
  );
  await page.goto("/operations/catalogue-imports?dataset=units&root=1");
  await page.getByLabel("Catalogue file").setInputFiles({
    name: filename,
    mimeType: "text/csv",
    buffer: Buffer.from("code,name\nSCI,Science\nENG,Engineering\n"),
  });
  await page.getByRole("button", { name: "Preview file", exact: true }).click();
  const trigger = page.getByRole("button", { name: "Import activity, 1 active", exact: true });
  await expect(trigger).toBeVisible();
  await page.getByRole("link", { name: "Back to Academic Structure", exact: true }).click();
  await expect(page).toHaveURL(/\/operations\/academic-structure/);
  await expect(trigger).toBeVisible();
  await page.reload();
  await trigger.click();
  const panel = page.getByRole("dialog", { name: "Import activity" });
  await expect(panel.getByRole("progressbar", { name: "Progress for " + filename })).toBeVisible();
  await expect(panel).toContainText("24 hours");
  await panel.getByLabel("Search imports").fill("absent");
  await expect(panel).toContainText("No matching imports");
  running = false;
  await panel.getByLabel("Search imports").fill("depart");
  await expect(panel).toContainText("Preview ready");
  await panel.getByRole("link", { name: /departments\.csv/ }).click();
  await expect(panel).toBeHidden();
  await expect(page).toHaveURL(
    (url) =>
      url.searchParams.get("job") === jobId &&
      url.searchParams.get("root") === "1" &&
      url.searchParams.get("dataset") === "units",
  );
  await expect(page.getByRole("heading", { name: "Preview complete" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Import records" })).toBeEnabled();
  expect(uploads).toBe(1);
});
