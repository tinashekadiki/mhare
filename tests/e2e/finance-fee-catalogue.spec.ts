import { financePageRoute, fulfillFinancePage } from "./finance-page-route";
import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
import {
  expect,
  request as playwrightRequest,
  test,
  type Page,
  type Route,
} from "@playwright/test";
import { spawnSync } from "node:child_process";
import { randomUUID } from "node:crypto";

const keycloakBaseUrl = process.env.KEYCLOAK_URL ?? "http://localhost:8099";
const username = `finance-fees-ui-${randomUUID()}@example.test`;
const password = "Temporary-Finance-UI-Password-42";
let keycloakUserId = "";

async function adminContext() {
  const context = await playwrightRequest.newContext();
  const response = await context.post(
    `${keycloakBaseUrl}/realms/master/protocol/openid-connect/token`,
    {
      form: {
        client_id: "admin-cli",
        username: "admin",
        password: "admin",
        grant_type: "password",
      },
    },
  );
  const payload = await response.json();
  await context.dispose();
  return playwrightRequest.newContext({
    extraHTTPHeaders: {
      Authorization: `Bearer ${payload.access_token}`,
      "Content-Type": "application/json",
    },
  });
}

test.beforeAll(async () => {
  const admin = await adminContext();
  const created = await admin.post(`${keycloakBaseUrl}/admin/realms/emhare/users`, {
    data: {
      username,
      email: username,
      firstName: "Finance",
      lastName: "Operator",
      enabled: true,
      emailVerified: true,
      credentials: [{ type: "password", value: password, temporary: false }],
    },
  });
  expect(created.status()).toBe(201);
  keycloakUserId = created.headers().location!.split("/").at(-1)!;
  const role = await admin.get(`${keycloakBaseUrl}/admin/realms/emhare/roles/system-admin`);
  expect(
    (
      await admin.post(
        `${keycloakBaseUrl}/admin/realms/emhare/users/${keycloakUserId}/role-mappings/realm`,
        { data: [await role.json()] },
      )
    ).status(),
  ).toBe(204);
  await admin.dispose();
});

test.afterAll(async () => {
  if (keycloakUserId) {
    const admin = await adminContext();
    await admin.delete(`${keycloakBaseUrl}/admin/realms/emhare/users/${keycloakUserId}`);
    await admin.dispose();
  }
  const result = spawnSync(
    "docker",
    [
      "exec",
      "-i",
      process.env.POSTGRES_CONTAINER ?? "emhare-postgres",
      "psql",
      "-q",
      "-U",
      "postgres",
      "-d",
      "emhare_core_identity",
    ],
    {
      input: `BEGIN; SET LOCAL session_replication_role=replica; DELETE FROM user_role_assignments_aud WHERE user_id IN (SELECT id FROM users WHERE email='${username}'); DELETE FROM user_role_assignments WHERE user_id IN (SELECT id FROM users WHERE email='${username}'); DELETE FROM login_events_aud WHERE user_id IN (SELECT id FROM users WHERE email='${username}'); DELETE FROM login_events WHERE user_id IN (SELECT id FROM users WHERE email='${username}'); DELETE FROM users_aud WHERE email='${username}'; DELETE FROM users WHERE email='${username}'; COMMIT;`,
      encoding: "utf8",
    },
  );
  if (result.status !== 0) throw new Error(result.stderr);
});

async function login(
  page: Page,
  discountRoute: ((route: Route) => Promise<void> | void) | null = (route) =>
    fulfillFinancePage(route, { json: { discounts: [] } }),
  applicantCategoryRoute: ((route: Route) => Promise<void> | void) | null = (route) =>
    fulfillFinancePage(route, {
      json: [
        { code: "LOCAL", label: "Local applicant" },
        { code: "SADC", label: "SADC applicant" },
        { code: "INTERNATIONAL", label: "International applicant" },
        { code: "CLE", label: "Continuing legal education applicant" },
      ],
    }),
) {
  if (discountRoute) await page.route(financePageRoute("student-discounts"), discountRoute);
  if (applicantCategoryRoute)
    await page.route("**/api/admissions/applications/applicant-categories", applicantCategoryRoute);
  await page.locator("#username").fill(username);
  await page.locator("#password").fill(password);
  await page.locator("#kc-login").click();
  await page.waitForURL(/\/operations\/finance-fees.*/, { timeout: 30_000 });
  await page.waitForLoadState("networkidle");
}

function academicOverviewFixture() {
  const academicPeriodId = randomUUID();
  const facultyId = randomUUID();
  const departmentId = randomUUID();
  const programmeTypeId = randomUUID();
  const programmeLevelId = randomUUID();
  const programmeId = randomUUID();
  return {
    academicPeriodId,
    facultyId,
    departmentId,
    programmeTypeId,
    programmeLevelId,
    programmeId,
    overview: {
      academicUnitTypes: [],
      academicUnits: [
        {
          id: facultyId,
          academicUnitTypeId: randomUUID(),
          academicUnitTypeCode: "FACULTY",
          parentId: null,
          code: "COMM",
          name: "Faculty of Commerce",
          status: "ACTIVE",
          legacyFacultyCode: null,
          legacyDepartmentCode: null,
          version: 0,
        },
        {
          id: departmentId,
          academicUnitTypeId: randomUUID(),
          academicUnitTypeCode: "DEPARTMENT",
          parentId: facultyId,
          code: "ACC",
          name: "Department of Accounting",
          status: "ACTIVE",
          legacyFacultyCode: null,
          legacyDepartmentCode: null,
          version: 0,
        },
      ],
      academicYears: [
        {
          id: randomUUID(),
          name: "2027",
          startDate: "2027-01-01",
          endDate: "2027-12-31",
          status: "OPEN",
          changeReason: "Opened for testing",
          version: 0,
        },
      ],
      academicPeriodTypes: [],
      academicPeriods: [
        {
          id: academicPeriodId,
          academicYearId: randomUUID(),
          academicYearName: "2027",
          academicPeriodTypeId: randomUUID(),
          academicPeriodTypeName: "Semester",
          code: "2027-S1",
          name: "Semester 1",
          startDate: "2027-01-06",
          endDate: "2027-06-20",
          status: "OPEN",
          changeReason: "Opened for testing",
          version: 0,
        },
      ],
      intakes: [],
      programmeLevels: [
        {
          id: programmeLevelId,
          code: "UG",
          name: "Undergraduate",
          sortOrder: 10,
          status: "ACTIVE",
          version: 0,
        },
      ],
      programmeTypes: [
        { id: programmeTypeId, code: "DEGREE", name: "Degree", status: "ACTIVE", version: 0 },
      ],
      programmes: [
        {
          id: programmeId,
          code: "BACC",
          name: "Bachelor of Accountancy",
          awardName: "Bachelor of Accountancy",
          owningAcademicUnitId: departmentId,
          owningAcademicUnitName: "Department of Accounting",
          programmeTypeId,
          programmeTypeName: "Degree",
          programmeLevelId,
          programmeLevelName: "Undergraduate",
          minimumDurationPeriods: 8,
          maximumDurationPeriods: 10,
          status: "ACTIVE",
          legacyProgrammeCode: null,
          changeReason: "Created",
          version: 0,
        },
      ],
      modules: [],
    },
  };
}

for (const viewport of [
  { name: "desktop", width: 1440, height: 1000 },
  { name: "compact desktop", width: 1024, height: 800 },
]) {
  test(`keeps fee structure entry full-width and compact on ${viewport.name}`, async ({ page }) => {
    await page.setViewportSize({
      width: viewport.name === "desktop" ? 1800 : viewport.width,
      height: viewport.height,
    });
    await page.route(academicPageRoute, (route) =>
      fulfillAcademicPage(route, { json: academicOverviewFixture().overview }),
    );
    await page.route(financePageRoute("fee-catalogues"), (route) =>
      fulfillFinancePage(route, { json: { catalogues: [] } }),
    );
    await page.route(financePageRoute("fee-structures"), (route) =>
      fulfillFinancePage(route, { json: { structures: [] } }),
    );
    await page.goto("/operations/finance-fees");
    await login(page);
    await page.getByRole("tab", { name: /Student fee structures/ }).click();
    const analytics = page.getByRole("region", { name: "Optional analytics" });
    const consentPending = await analytics.isVisible();
    await page.getByRole("button", { name: "New student fee structure" }).click();
    await expect(analytics).toBeHidden();
    const workspace = page.getByRole("region", { name: "Create fee structure" });
    const workspaceBounds = await workspace.boundingBox();
    for (const section of ["header", "main", "footer"]) {
      const sectionElement = workspace.locator(section);
      expect((await sectionElement.boundingBox())!.width).toBeCloseTo(workspaceBounds!.width, 0);
      // Exclude the masthead border and any scrollbar from the available content width.
      const availableWidth = await sectionElement.evaluate((element) => element.clientWidth);
      const containerBounds = await sectionElement.locator(":scope > div").boundingBox();
      expect(containerBounds!.width).toBeCloseTo(availableWidth, 0);
    }
    await expect(workspace.getByRole("columnheader", { name: "Posting accounts" })).toBeVisible();
    await expect(workspace.getByRole("button", { name: "Remove fee line" })).toBeDisabled();
    await workspace.getByRole("button", { name: "Add line item" }).click();
    await expect(workspace.locator("tbody tr")).toHaveCount(2);
    const amounts = workspace.getByLabel("Amount", { exact: true });
    for (const [index, amount] of ["100", "25"].entries()) {
      const input = amounts.nth(index);
      await input.click();
      await input.fill(amount);
      await input.press("Tab");
      await expect(input).toHaveValue(amount);
    }
    await expect(workspace.getByText("US$125.00", { exact: true })).toBeVisible();
    await workspace.getByRole("button", { name: "Remove fee line" }).last().click();
    await expect(workspace.locator("tbody tr")).toHaveCount(1);
    await expect(workspace.getByText("US$100.00", { exact: true })).toBeVisible();
    expect(
      await workspace
        .locator("main")
        .evaluate((element) => element.scrollWidth <= element.clientWidth),
    ).toBe(true);
    expect(
      await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
    ).toBe(true);
    await workspace.getByRole("button", { name: "Cancel", exact: true }).click();
    await expect(workspace).toBeHidden();
    if (consentPending) await expect(analytics).toBeVisible();
  });

  test(`presents governed fee definitions and effective pricing on ${viewport.name}`, async ({
    page,
  }) => {
    await page.setViewportSize({ width: viewport.width, height: viewport.height });
    const catalogueId = randomUUID();
    const structureId = randomUUID();
    const draftRuleId = randomUUID();
    const unratedRuleId = randomUUID();
    const register = {
      catalogues: [
        {
          id: catalogueId,
          code: "TUITION-UG",
          name: "Undergraduate tuition",
          description: "Approved tuition charge for registered undergraduate students.",
          chargeType: "PROGRAMME",
          receivableAccountCode: "AR-STUDENT",
          revenueAccountCode: "REV-TUITION",
          taxCode: null,
          baseCurrencyCode: "USD",
          status: "ACTIVE",
          preparedByUserId: randomUUID(),
          activatedByUserId: randomUUID(),
          activatedAt: "2027-01-03T08:00:00Z",
          version: 1,
          rules: [
            {
              id: draftRuleId,
              ruleVersion: 2,
              transactionCurrencyCode: "USD",
              transactionAmount: 750,
              baseCurrencyCode: "USD",
              exchangeRateId: null,
              baseAmount: 750,
              ratingStatus: "RATED",
              effectiveFrom: "2027-01-01T00:00:00Z",
              effectiveUntil: "2027-06-30T23:59:59Z",
              scopeSignature: null,
              status: "DRAFT",
              preparedByUserId: randomUUID(),
              version: 0,
              scopes: [
                {
                  id: randomUUID(),
                  scopeDimension: "PROGRAMME",
                  referenceId: randomUUID(),
                  referenceCode: "BACC",
                  referenceName: "Bachelor of Accountancy",
                },
              ],
            },
            {
              id: unratedRuleId,
              ruleVersion: 1,
              transactionCurrencyCode: "ZWG",
              transactionAmount: 2000,
              baseCurrencyCode: "USD",
              exchangeRateId: null,
              baseAmount: null,
              ratingStatus: "UNRATED",
              effectiveFrom: "2026-08-01T00:00:00Z",
              effectiveUntil: null,
              scopeSignature: null,
              status: "PENDING_RATE",
              preparedByUserId: randomUUID(),
              version: 0,
              scopes: [
                {
                  id: randomUUID(),
                  scopeDimension: "ACADEMIC_PERIOD",
                  referenceId: randomUUID(),
                  referenceCode: "2026-S2",
                  referenceName: "2026 Semester 2",
                },
              ],
            },
          ],
        },
      ],
    };
    await page.route(financePageRoute("fee-catalogues"), (route) =>
      fulfillFinancePage(route, { json: register }),
    );
    const academic = academicOverviewFixture();
    await page.route(academicPageRoute, (route) =>
      fulfillAcademicPage(route, { json: academic.overview }),
    );
    await page.route(financePageRoute("fee-structures"), (route) =>
      fulfillFinancePage(route, {
        json: {
          structures: [
            {
              id: structureId,
              code: "2027-S1-BACC",
              name: "BAcc semester 1 fees",
              description: "Complete programme fee schedule.",
              feeContext: "ACADEMIC",
              scopeType: "PROGRAMME",
              scopeReferenceId: academic.programmeId,
              scopeReferenceCode: "BACC",
              scopeReferenceName: "Bachelor of Accountancy",
              programmeLevelId: academic.programmeLevelId,
              programmeLevelCode: "UG",
              programmeLevelName: "Undergraduate",
              academicPeriodId: academic.academicPeriodId,
              academicPeriodCode: "2027-S1",
              academicPeriodName: "Semester 1",
              programmePeriodNumber: 1,
              applicantCategoryCode: null,
              transactionCurrencyCode: "USD",
              effectiveFrom: "2027-01-06T00:00:00Z",
              effectiveUntil: "2027-06-21T00:00:00Z",
              status: "ACTIVE",
              preparedByUserId: randomUUID(),
              activatedByUserId: randomUUID(),
              activationReason: "Committee approval FC-27",
              activatedAt: "2027-01-03T08:00:00Z",
              version: 1,
              lines: [
                {
                  feeRuleId: randomUUID(),
                  lineNumber: 1,
                  feeCatalogueId: catalogueId,
                  feeCode: "TUITION-UG",
                  feeName: "Tuition",
                  description: "Semester tuition",
                  chargeType: "PROGRAMME",
                  receivableAccountCode: "AR-STUDENT",
                  revenueAccountCode: "REV-TUITION",
                  taxCode: null,
                  transactionAmount: 750,
                  transactionCurrencyCode: "USD",
                  baseAmount: 750,
                  ratingStatus: "RATED",
                  status: "APPROVED",
                },
                {
                  feeRuleId: randomUUID(),
                  lineNumber: 2,
                  feeCatalogueId: randomUUID(),
                  feeCode: "STUDENT-LEVY",
                  feeName: "Student levy",
                  description: "Student services levy",
                  chargeType: "PROGRAMME",
                  receivableAccountCode: "AR-STUDENT",
                  revenueAccountCode: "REV-LEVY",
                  taxCode: null,
                  transactionAmount: 40,
                  transactionCurrencyCode: "USD",
                  baseAmount: 40,
                  ratingStatus: "RATED",
                  status: "APPROVED",
                },
              ],
              attachments: [],
              selectedAttachment: null,
            },
          ],
        },
      }),
    );
    const errors: string[] = [];
    page.on("pageerror", (error) => errors.push(error.message));
    page.on("console", (message) => message.type() === "error" && errors.push(message.text()));

    await page.goto("/operations/finance-fees");
    await login(page);

    await page.getByRole("tab", { name: /Student fee structures/ }).click();
    const structureRegister = page.locator("[data-emhare-paginated-table]");
    await expect(page.locator(".emhare-register-counts")).toHaveCount(0);
    await expect(page.getByText("BAcc semester 1 fees")).toBeVisible();
    await expect(
      structureRegister.getByText("Programme · BACC · Bachelor of Accountancy", { exact: true }),
    ).toBeVisible();

    await expect(page.getByText("2 charges")).toBeVisible();
    await page.getByRole("button", { name: "BAcc semester 1 fees" }).click();
    await expect(page.getByRole("columnheader", { name: "Invoice description" })).toBeVisible();
    await expect(page.getByText("Semester tuition")).toBeVisible();
    await expect(page.getByText("Student services levy")).toBeVisible();
    await page.getByRole("tab", { name: "Approval history" }).click();
    await expect(page.getByText("Committee approval FC-27")).toBeVisible();
    await page.getByRole("button", { name: "Close", exact: true }).last().click();
    const lineItemTab = page.getByRole("tab", { name: /Line-item catalogue/ });
    await lineItemTab.click();
    await expect(lineItemTab).toHaveAttribute("aria-selected", "true");
    await expect(page.getByText("Undergraduate tuition", { exact: true }).first()).toBeVisible();
    await expect(page.getByText("Rate required")).toBeVisible();
    await expect(page.getByRole("button", { name: "Apply rate" })).toBeVisible();
    await expect(page.getByRole("button", { name: "Approve" })).toBeVisible();
    await expect(page.getByText("US$750.00", { exact: true }).first()).toBeVisible();

    await page.getByRole("button", { name: "Add price" }).first().click();
    const priceDrawer = page.getByRole("region", { name: "Add effective price · TUITION-UG" });
    await expect(priceDrawer.getByText("Add effective price · TUITION-UG")).toBeVisible();
    await expect(priceDrawer.getByLabel("Transaction amount")).toBeVisible();
    await priceDrawer.getByRole("button", { name: "Back" }).click();
    await expect(priceDrawer).toBeHidden();
    expect(errors).toEqual([]);
  });
}

test("creates a complete academic fee structure with governed line items", async ({ page }) => {
  const academic = academicOverviewFixture();
  let submittedStructure: Record<string, any> | undefined;
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, { json: academic.overview }),
  );
  await page.route(financePageRoute("fee-catalogues"), (route) =>
    fulfillFinancePage(route, { json: { catalogues: [] } }),
  );
  await page.route(financePageRoute("fee-structures"), async (route) => {
    if (route.request().method() === "POST") {
      submittedStructure = route.request().postDataJSON();
      await fulfillFinancePage(route, {
        json: { id: randomUUID(), ...submittedStructure, status: "DRAFT", version: 0, lines: [] },
      });
      return;
    }
    await fulfillFinancePage(route, { json: { structures: [] } });
  });

  await page.goto("/operations/finance-fees");
  await login(page);
  await page.getByRole("tab", { name: /Student fee structures/ }).click();
  await page.getByRole("button", { name: "New student fee structure" }).click();
  const drawer = page.getByRole("region", { name: "Create fee structure" });
  await expect(drawer.getByText("Create fee structure")).toBeVisible();
  await drawer.getByLabel("Structure code").fill("BACC-BASE-FEES");
  await drawer.getByLabel("Structure name").fill("Institution base fees");
  await drawer.getByLabel("Programme level").click();
  await page.getByRole("option", { name: "UG · Undergraduate" }).click();

  await expect(drawer.getByRole("cell", { name: /AR-STUDENT.*REV-TUITION/ })).toBeVisible();
  await expect(page.getByRole("listbox")).toHaveCount(0);
  const tuitionAmount = drawer.getByLabel("Amount", { exact: true });
  await tuitionAmount.click();
  await tuitionAmount.fill("800");
  await tuitionAmount.press("Tab");
  await expect(drawer.getByText("US$800.00")).toBeVisible();
  await drawer.getByRole("button", { name: "New line definition" }).click();
  const newLine = page.getByRole("dialog");
  await newLine.getByLabel("Fee code").fill("STUDENT-LEVY");
  await newLine.getByLabel("Fee name").fill("Student levy");
  await newLine.getByLabel("Revenue account").fill("REV-STUDENT-LEVY");
  await newLine.getByLabel("Amount", { exact: true }).fill("50");
  await newLine.getByRole("button", { name: "Apply to structure" }).click();
  await expect(newLine).toBeHidden();
  await expect(drawer.getByText("US$850.00")).toBeVisible();
  expect(submittedStructure).toBeFalsy();
  await drawer.getByRole("button", { name: "Create draft structure" }).click();

  await expect.poll(() => submittedStructure).toBeTruthy();
  expect(submittedStructure).toMatchObject({
    code: "BACC-BASE-FEES",
    feeContext: "ACADEMIC",
    scopeType: "INSTITUTION",
    programmeLevelId: academic.programmeLevelId,
    programmeLevelCode: "UG",
    programmeLevelName: "Undergraduate",
    academicPeriodId: null,
    programmePeriodNumber: null,
    transactionCurrencyCode: "USD",
  });
  expect(submittedStructure!.lines).toHaveLength(2);
  expect(submittedStructure!.lines[0]).toMatchObject({
    feeCode: "TUITION",
    feeName: "Tuition",
    amount: 800,
  });
  expect(submittedStructure!.lines[1]).toMatchObject({
    feeCode: "STUDENT-LEVY",
    feeName: "Student levy",
    amount: 50,
  });
  expect(submittedStructure!.attachments).toEqual([]);
});

test("scopes an application fee by programme level and a portal applicant category", async ({
  page,
}) => {
  const academic = academicOverviewFixture();
  let submittedStructure: Record<string, any> | undefined;
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, { json: academic.overview }),
  );
  await page.route(financePageRoute("fee-catalogues"), (route) =>
    fulfillFinancePage(route, { json: { catalogues: [] } }),
  );
  await page.route(financePageRoute("fee-structures"), async (route) => {
    if (route.request().method() === "POST") {
      submittedStructure = route.request().postDataJSON();
      await fulfillFinancePage(route, {
        json: { id: randomUUID(), ...submittedStructure, status: "DRAFT", version: 0, lines: [] },
      });
      return;
    }
    await fulfillFinancePage(route, { json: { structures: [] } });
  });

  await page.goto("/operations/finance-fees");
  await login(page);
  await expect(page.getByRole("tab", { name: /Application fees/ })).toHaveAttribute(
    "aria-selected",
    "true",
  );
  await page.getByRole("button", { name: "Configure application fee" }).click();
  const formPage = page.getByRole("region", { name: "Configure application fee" });
  await expect(formPage).toHaveAttribute("data-emhare-form-presentation", "page");
  await expect(page.locator("#emhare-route-content")).toHaveAttribute("aria-hidden", "true");
  await expect(page.locator("header").getByRole("button", { name: "Sign out" })).toBeVisible();
  if ((page.viewportSize()?.width ?? 0) >= 1024) {
    await expect(page.getByRole("link", { name: "Billing and invoices" })).toBeVisible();
  } else {
    await expect(page.getByRole("button", { name: "Open sidebar" })).toBeVisible();
  }
  await expect(formPage.getByText("Configure application fee", { exact: true })).toBeVisible();
  await expect(formPage.getByLabel("Fee class")).toHaveCount(0);
  await expect(formPage.getByLabel("Programme level")).toBeVisible();
  await expect(formPage.getByLabel("Applicant category")).toBeVisible();
  await formPage.getByLabel("Programme level").click();
  await page.getByRole("option", { name: "UG · Undergraduate" }).click();
  await formPage.getByLabel("Applicant category").click();
  await page.getByRole("option", { name: "Local applicant" }).click();
  await expect(page.getByRole("listbox")).toHaveCount(0);
  await formPage.getByLabel("Structure code").fill("APP-UG-LOCAL");
  await formPage.getByLabel("Structure name").fill("Local undergraduate application fee");
  await formPage.getByLabel("Application fee amount").fill("25");
  await formPage.getByLabel("Application fee amount").press("Tab");
  await expect(formPage.getByLabel("Structure code")).toHaveValue("APP-UG-LOCAL");
  await expect(formPage.getByLabel("Structure name")).toHaveValue(
    "Local undergraduate application fee",
  );
  await formPage.getByRole("button", { name: "Save draft application fee" }).click();

  await expect.poll(() => submittedStructure).toBeTruthy();
  expect(submittedStructure).toMatchObject({
    code: "APP-UG-LOCAL",
    feeContext: "APPLICATION",
    scopeType: "PROGRAMME_LEVEL",
    scopeReferenceId: academic.programmeLevelId,
    scopeReferenceCode: "UG",
    scopeReferenceName: "Undergraduate",
    programmeLevelId: academic.programmeLevelId,
    programmeLevelCode: "UG",
    programmeLevelName: "Undergraduate",
    applicantCategoryCode: "LOCAL",
  });
});

test("configures a standalone institution attachment discount", async ({ page }) => {
  const academic = academicOverviewFixture();
  let submittedDiscount: Record<string, any> | undefined;
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, { json: academic.overview }),
  );
  await page.route(financePageRoute("fee-catalogues"), (route) =>
    fulfillFinancePage(route, { json: { catalogues: [] } }),
  );
  await page.route(financePageRoute("fee-structures"), (route) =>
    fulfillFinancePage(route, { json: { structures: [] } }),
  );

  await page.goto("/operations/finance-fees");
  await login(page, async (route) => {
    if (route.request().method() === "POST") {
      submittedDiscount = route.request().postDataJSON();
      await fulfillFinancePage(route, {
        json: {
          id: randomUUID(),
          ...submittedDiscount,
          status: "DRAFT",
          version: 0,
          applicableProgrammes: submittedDiscount?.applicableProgrammes ?? [],
        },
      });
      return;
    }
    await fulfillFinancePage(route, { json: { discounts: [] } });
  });

  await page.getByRole("tab", { name: /Student discounts/ }).click();
  await expect(page.getByRole("tab", { name: /Student discounts/ })).toHaveAttribute(
    "aria-selected",
    "true",
  );
  await page.getByRole("button", { name: "New student discount" }).click();
  const drawer = page.getByRole("region", { name: "Create student discount" });
  await drawer.getByLabel("Discount code").fill("ATTACHMENT-2027");
  await drawer.getByLabel("Discount name").fill("Student attachment discount");
  await drawer.getByLabel("Authority reference").fill("Finance Committee minute FC-2027-04");
  await drawer.getByLabel("Programme level").click();
  await page.getByRole("option", { name: "UG · Undergraduate" }).click();
  await drawer.getByLabel("Programme study level").click();
  await page.getByRole("option", { name: "3.1 · Year 3 · Semester 1" }).click();
  await expect(page.getByRole("listbox")).toBeHidden();
  const discountRate = drawer.getByLabel("Discount rate");
  await discountRate.click();
  await discountRate.fill("15");
  await expect(discountRate).toHaveValue("15");
  await drawer.getByLabel("Effective from").fill("2027-01-01T00:00");
  await drawer.getByRole("button", { name: "Create draft discount" }).click();

  await expect.poll(() => submittedDiscount).toBeTruthy();
  expect(submittedDiscount).toMatchObject({
    code: "ATTACHMENT-2027",
    academicUnitDepth: 0,
    targetType: "ALL_FEES",
    feeCatalogueId: null,
    discountPercentage: 15,
    authorityReference: "Finance Committee minute FC-2027-04",
    programmeLevelId: academic.programmeLevelId,
    programmeLevelCode: "UG",
    programmeLevelName: "Undergraduate",
    programmeStudyLevel: "3.1",
  });
});

test("loads the live fee structure workspace through the gateway", async ({ page }) => {
  const errors: string[] = [];
  page.on("pageerror", (error) => errors.push(error.message));
  page.on("console", (message) => message.type() === "error" && errors.push(message.text()));

  await page.goto("/operations/finance-fees");
  await login(page, null, null);
  await expect(page.getByRole("searchbox", { name: "Search register" })).toBeVisible();
  await page.getByRole("button", { name: "Configure application fee" }).click();
  const applicationFeeFormPage = page.getByRole("region", { name: "Configure application fee" });
  await expect(applicationFeeFormPage).toHaveAttribute("data-emhare-form-presentation", "page");
  await expect(page.locator("header").getByRole("button", { name: "Sign out" })).toBeVisible();
  await expect(
    applicationFeeFormPage.getByText("Configure application fee", { exact: true }),
  ).toBeVisible();
  await expect(applicationFeeFormPage.getByLabel("Programme level")).toBeVisible();
  await expect(applicationFeeFormPage.getByLabel("Applicant category")).toContainText(
    "All applicant categories",
  );
  await applicationFeeFormPage.getByLabel("Applicant category").click();
  await expect(page.getByRole("option", { name: "Local applicant" })).toBeVisible();
  await expect(page.getByRole("option", { name: "SADC applicant" })).toBeVisible();
  await expect(page.getByRole("option", { name: "International applicant" })).toBeVisible();
  await expect(
    page.getByRole("option", { name: "Continuing legal education applicant" }),
  ).toBeVisible();
  await page.keyboard.press("Escape");
  await applicationFeeFormPage.getByRole("button", { name: "Back" }).click();
  await expect(applicationFeeFormPage).toBeHidden();
  await expect(page.locator("#emhare-route-content")).not.toHaveAttribute("aria-hidden", "true");

  await page.getByRole("tab", { name: /Student fee structures/ }).click();
  await expect(page.getByLabel("Exchange rate", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: "New student fee structure" }).click();
  const formPage = page.locator('[data-emhare-form-presentation="page"]');
  await expect(formPage).toBeVisible();
  await expect(formPage.getByRole("heading", { name: "Line items" })).toBeVisible();
  await expect(formPage.getByLabel("Scope level")).toBeVisible();
  await formPage.getByRole("button", { name: "Back" }).click();
  await expect(formPage).toBeHidden();
  await page.getByRole("tab", { name: /Student discounts/ }).click();
  await page.getByRole("button", { name: "New student discount" }).click();
  const discountFormPage = page.getByRole("region", { name: "Create student discount" });
  await expect(discountFormPage).toHaveAttribute("data-emhare-form-presentation", "page");
  await expect(
    discountFormPage.getByRole("heading", { name: "Student applicability" }),
  ).toBeVisible();
  await expect(discountFormPage.getByLabel("Programme level")).toBeVisible();
  await expect(discountFormPage.getByLabel("Programme study level")).toBeVisible();
  await discountFormPage.getByRole("button", { name: "Back" }).click();
  await expect(discountFormPage).toBeHidden();
  expect(errors).toEqual([]);
});

test("presents the governed billing, collections, corrections, and student account workspaces", async ({
  page,
}) => {
  test.setTimeout(60_000);
  const accountId = randomUUID();
  const invoiceId = randomUUID();
  const invoiceLineId = randomUUID();
  const paymentId = randomUUID();
  const billingRegister = {
    billingPolicies: [
      {
        id: randomUUID(),
        code: "REG-TUITION",
        policyVersion: 1,
        name: "Registration tuition",
        sourceEventType: "REGISTRATION_CONFIRMED",
        feeCatalogueId: randomUUID(),
        feeCode: "TUITION-UG",
        feeName: "Undergraduate tuition",
        lineBasis: "REGISTRATION",
        quantityBasis: "FIXED",
        fixedQuantity: 1,
        effectiveFrom: "2026-08-01T00:00:00Z",
        effectiveUntil: null,
        status: "ACTIVE",
        preparedByUserId: randomUUID(),
        activatedByUserId: randomUUID(),
        activatedAt: "2026-08-01T08:00:00Z",
        version: 1,
      },
    ],
    billingEvents: [
      {
        id: randomUUID(),
        eventNumber: "EMH-BEV-0000000042",
        sourceService: "student-records-service",
        sourceEventType: "REGISTRATION_CONFIRMED",
        sourceEventId: randomUUID(),
        sourceAggregateType: "REGISTRATION",
        sourceAggregateId: randomUUID(),
        sourceLineReference: "2026-S2-REGISTRATION",
        studentFinanceAccountId: accountId,
        accountNumber: "EMH-SFA-0000000042",
        studentId: randomUUID(),
        studentNumber: "R260042A",
        feeCatalogueId: randomUUID(),
        feeCode: "TUITION-UG",
        feeName: "Undergraduate tuition",
        feeRuleId: randomUUID(),
        feeRuleVersion: 1,
        description: "2026 semester 2 registration tuition",
        quantity: 1,
        transactionCurrencyCode: "USD",
        grossTransactionAmount: 110,
        transactionDiscountAmount: 10,
        transactionUnitAmount: 110,
        transactionAmount: 100,
        baseCurrencyCode: "USD",
        exchangeRateId: null,
        baseUnitAmount: 100,
        baseAmount: 100,
        effectiveAt: "2026-08-02T08:00:00Z",
        status: "APPROVED",
        preparedByUserId: randomUUID(),
        submittedAt: "2026-08-02T08:01:00Z",
        approvedByUserId: null,
        approvedAt: null,
        invoicedAt: null,
        version: 0,
        scopes: [],
      },
    ],
    invoices: [
      {
        id: invoiceId,
        invoiceNumber: "EMH-INV-0000000042",
        studentFinanceAccountId: accountId,
        accountNumber: "EMH-SFA-0000000042",
        studentId: randomUUID(),
        studentNumber: "R260042A",
        transactionCurrencyCode: "USD",
        baseCurrencyCode: "USD",
        grossTransactionAmount: 110,
        grossBaseAmount: 110,
        transactionDiscountAmount: 10,
        netTransactionAmount: 100,
        netBaseAmount: 100,
        outstandingAmount: 60,
        invoiceDate: "2026-08-02",
        dueDate: "2026-08-31",
        status: "POSTED",
        postedByUserId: randomUUID(),
        postedAt: "2026-08-02T09:00:00Z",
        version: 0,
        lines: [
          {
            id: invoiceLineId,
            lineNumber: 1,
            billingEventId: randomUUID(),
            billingEventNumber: "EMH-BEV-0000000041",
            feeCode: "TUITION-UG",
            description: "Registration tuition",
            quantity: 1,
            transactionAmount: 100,
            baseAmount: 100,
            receivableAccountCode: "AR-STUDENT",
            revenueAccountCode: "REV-TUITION",
          },
        ],
      },
    ],
  };
  const collectionsRegister = {
    exchangeRates: [
      {
        id: randomUUID(),
        sourceCurrencyCode: "ZWG",
        baseCurrencyCode: "USD",
        rateToBase: 0.04,
        effectiveFrom: "2026-08-01T00:00:00Z",
        effectiveTo: null,
        sourceName: "Reserve Bank of Zimbabwe",
        sourceReference: "RBZ-2026-08",
        status: "ACTIVE",
        preparedByUserId: randomUUID(),
        approvedByUserId: randomUUID(),
        approvedAt: "2026-08-01T09:00:00Z",
        retiredByUserId: null,
        retiredAt: null,
        version: 1,
      },
    ],
    payments: [
      {
        id: paymentId,
        paymentNumber: "EMH-SPY-0000000042",
        studentFinanceAccountId: accountId,
        accountNumber: "EMH-SFA-0000000042",
        payerName: "Tariro Moyo",
        providerCode: "BANK",
        providerTransactionReference: "BANK-000042",
        availableAmount: 25,
        paymentChannel: "BANK_TRANSFER",
        transactionCurrencyCode: "USD",
        transactionAmount: 40,
        baseCurrencyCode: "USD",
        exchangeRateId: null,
        baseAmount: 40,
        ratingStatus: "RATED",
        paidAt: "2026-08-04T10:00:00Z",
        reconciliationStatus: "RECONCILED",
        capturedByUserId: randomUUID(),
        capturedAt: "2026-08-04T10:05:00Z",
        reconciledByUserId: randomUUID(),
        reconciledAt: "2026-08-04T11:00:00Z",
        inSuspense: false,
        reversed: false,
        receiptNumber: "EMH-SRC-0000000042",
        version: 1,
      },
    ],
    receipts: [
      {
        id: randomUUID(),
        paymentId,
        paymentNumber: "EMH-SPY-0000000042",
        receiptNumber: "EMH-SRC-0000000042",
        studentFinanceAccountId: accountId,
        accountNumber: "EMH-SFA-0000000042",
        issuedAt: "2026-08-04T11:00:00Z",
      },
    ],
    allocations: [
      {
        id: randomUUID(),
        allocationNumber: "EMH-SAL-0000000042",
        paymentId,
        paymentNumber: "EMH-SPY-0000000042",
        invoiceId,
        invoiceNumber: "EMH-INV-0000000042",
        transactionCurrencyCode: "USD",
        transactionAmount: 40,
        paymentBaseAmount: 40,
        invoiceBaseAmount: 40,
        realisedExchangeDifference: 0,
        allocatedByUserId: randomUUID(),
        allocatedAt: "2026-08-04T11:05:00Z",
        reversed: false,
        reversalNumber: null,
        version: 0,
      },
    ],
    creditNotes: [
      {
        id: randomUUID(),
        creditNoteNumber: "EMH-SCN-0000000042",
        invoiceId,
        invoiceNumber: "EMH-INV-0000000042",
        transactionCurrencyCode: "USD",
        transactionAmount: 10,
        baseCurrencyCode: "USD",
        baseAmount: 10,
        creditNoteDate: "2026-08-05",
        status: "DRAFT",
        preparedByUserId: randomUUID(),
        preparedAt: "2026-08-05T08:00:00Z",
        postedByUserId: null,
        postedAt: null,
        version: 0,
        lines: [
          {
            id: randomUUID(),
            lineNumber: 1,
            invoiceLineId,
            transactionAmount: 10,
            baseAmount: 10,
            reason: "Approved fee correction",
          },
        ],
      },
    ],
  };
  const account = {
    id: accountId,
    accountNumber: "EMH-SFA-0000000042",
    studentId: randomUUID(),
    studentNumber: "R260042A",
    primaryEmail: "tariro.moyo@example.test",
    status: "ACTIVE",
    baseBalance: 50,
  };
  const statement = {
    latestClearance: {
      cleared: false,
      outstandingBaseAmount: 50,
      maximumOutstandingBaseAmount: 20,
      evaluatedAt: "2026-08-05T12:00:00Z",
      reason: "Balance exceeds the approved limit.",
    },
    account,
    lines: [
      {
        lineType: "INVOICE",
        reference: "EMH-INV-0000000042",
        occurredAt: "2026-08-02T09:00:00Z",
        description: "Posted student invoice",
        transactionCurrencyCode: "USD",
        transactionDebit: 100,
        transactionCredit: 0,
        baseCurrencyCode: "USD",
        baseDebit: 100,
        baseCredit: 0,
        runningBaseBalance: 100,
      },
      {
        lineType: "PAYMENT",
        reference: "EMH-SPY-0000000042",
        occurredAt: "2026-08-04T11:00:00Z",
        description: "Reconciled student payment",
        transactionCurrencyCode: "USD",
        transactionDebit: 0,
        transactionCredit: 40,
        baseCurrencyCode: "USD",
        baseDebit: 0,
        baseCredit: 40,
        runningBaseBalance: 60,
      },
      {
        lineType: "CREDIT_NOTE",
        reference: "EMH-SCN-0000000041",
        occurredAt: "2026-08-05T09:00:00Z",
        description: "Posted fee correction",
        transactionCurrencyCode: "USD",
        transactionDebit: 0,
        transactionCredit: 10,
        baseCurrencyCode: "USD",
        baseDebit: 0,
        baseCredit: 10,
        runningBaseBalance: 50,
      },
    ],
  };
  const errors: string[] = [];
  page.on("pageerror", (error) => errors.push(error.message));
  page.on("console", (message) => message.type() === "error" && errors.push(message.text()));
  await page.route(financePageRoute("fee-catalogues"), (route) =>
    fulfillFinancePage(route, { json: { catalogues: [] } }),
  );
  await page.route(financePageRoute("fee-structures"), (route) =>
    fulfillFinancePage(route, { json: { structures: [] } }),
  );
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, { json: academicOverviewFixture().overview }),
  );

  await page.goto("/operations/finance-fees");
  await login(page);
  await page.route(financePageRoute("billing"), (route) =>
    fulfillFinancePage(route, { json: billingRegister }),
  );
  await page.route(financePageRoute("collections"), (route) =>
    fulfillFinancePage(route, { json: collectionsRegister }),
  );
  await page.route("**/api/finance/collections/registers/studentFinanceAccounts?**", (route) =>
    fulfillFinancePage(route, { json: { items: [account], totalElements: 1 } }),
  );
  await page.route("**/api/finance/collections/accounts/totals", (route) =>
    fulfillFinancePage(route, {
      json: { active: 1, debtors: 1, credits: 0, credit: 0, debit: account.baseBalance },
    }),
  );
  await page.route(`**/api/finance/collections/accounts/${accountId}/statement`, (route) =>
    fulfillFinancePage(route, { json: statement }),
  );

  let posted: unknown;
  let allocated: unknown;
  await page.route("**/api/finance/billing/invoices", async (route) => {
    posted = route.request().postDataJSON();
    await route.fulfill({ json: billingRegister.invoices[0] });
  });
  await page.route(
    `**/api/finance/collections/payments/${paymentId}/allocations`,
    async (route) => {
      allocated = route.request().postDataJSON();
      await route.fulfill({ json: collectionsRegister.allocations[0] });
    },
  );
  await page.goto("/operations/finance-billing");
  await expect(page.getByText("EMH-BEV-0000000042")).toBeVisible();
  await page.getByRole("checkbox", { name: "Select EMH-BEV-0000000042" }).click();
  await page.getByRole("button", { name: "Post selected invoice" }).click();
  const preview = page.getByRole("region", { name: "Post invoice" });
  await expect(preview.getByText("Student R260042A")).toBeVisible();
  await expect(preview.getByText("US$10.00", { exact: true })).toBeVisible();
  await preview.getByRole("textbox", { name: "Posting evidence" }).fill("Verified tuition");
  await preview.getByRole("button", { name: "Post invoice", exact: true }).click();
  await expect(preview).toBeHidden();
  expect(posted).toMatchObject({
    billingEventIds: [billingRegister.billingEvents[0]!.id],
    postingReason: "Verified tuition",
  });
  await expect(page.getByRole("button", { name: "Sort by Outstanding" })).toBeVisible();
  await expect(page.getByText("US$60.00", { exact: true })).toBeVisible();
  await expect(page.getByRole("link", { name: "EMH-INV-0000000042" })).toBeVisible();

  await page.goto("/operations/finance-collections");
  await expect(page.getByText("EMH-SPY-0000000042", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: "Payment actions" }).click();
  await expect(page.getByRole("menuitem", { name: "Reverse payment" })).toHaveCount(0);
  await page.getByRole("menuitem", { name: "Allocate to invoice" }).click();
  await page.getByRole("combobox", { name: "Matching posted invoice" }).click();
  await page.getByRole("option", { name: /USD 60.00 outstanding/ }).click();
  const amount = page.getByRole("spinbutton", { name: "Transaction amount" });
  await expect(amount).toHaveValue("25");
  await expect(page.getByRole("option", { name: /USD 60.00 outstanding/ })).toBeHidden();
  await amount.click();
  await amount.fill("26");
  await expect(page.getByText(/Maximum allocation/)).toBeVisible();
  await amount.fill("25");
  await page.getByRole("textbox", { name: "Allocation evidence" }).fill("Confirmed deposit");
  await page.getByRole("button", { name: "Allocate payment", exact: true }).click();
  await expect
    .poll(() => allocated)
    .toMatchObject({ invoiceId, transactionAmount: 25, expectedPaymentVersion: 1 });
  await page.getByRole("tab", { name: /Allocations/ }).click();
  await expect(page.getByText("EMH-SAL-0000000042")).toBeVisible();

  await page.goto("/operations/finance-corrections");
  await expect(page.getByText("EMH-SCN-0000000042")).toBeVisible();
  await expect(page.getByRole("button", { name: "Verify and post" })).toBeVisible();

  await page.goto("/operations/finance-accounts");
  await expect(page.getByRole("heading", { name: "Student accounts", exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: "Filter Email" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Sort by Status" })).toBeVisible();
  await expect(page.getByRole("separator", { name: "Resize USD balance" })).toBeVisible();
  const studentStatement = page.getByRole("region", { name: "Student statement" });
  await page.getByRole("button", { name: "View statement" }).click();
  await expect(studentStatement).toBeVisible();
  await expect(studentStatement.getByText("Balance exceeds the approved limit.")).toBeVisible();
  await expect(studentStatement.getByText("Limit US$20.00")).toBeVisible();

  await expect(
    page.getByRole("heading", {
      name: account.studentNumber + " · " + account.accountNumber,
      exact: true,
    }),
  ).toBeVisible();
  await expect(page.getByText("EMH-SCN-0000000041")).toBeVisible();
  await expect(studentStatement.getByText("US$50.00", { exact: true }).first()).toBeVisible();
  await expect(
    studentStatement.getByRole("button", { name: "Sort by Date", exact: true }),
  ).toBeVisible();
  await studentStatement.getByRole("button", { name: "Refresh statement" }).click();
  await expect(studentStatement.getByText("EMH-SCN-0000000041")).toBeVisible();
  await studentStatement.getByRole("button", { name: "Close", exact: true }).click();
  await expect(studentStatement).toBeHidden();
  await page.getByRole("button", { name: /R260042A/ }).click();
  await expect(studentStatement).toBeVisible();
  await studentStatement.getByRole("button", { name: "Back" }).click();
  await expect(studentStatement).toBeHidden();
  await page.route("**/api/finance/registers/clearancePolicies?**", (route) =>
    route.fulfill({
      json: {
        items: [
          {
            id: randomUUID(),
            code: "REG-TEST",
            name: "Zero balance",
            academicPeriodId: null,
            maximumOutstandingBaseAmount: 0,
            status: "ACTIVE",
            validFrom: "2026-01-01T00:00:00Z",
          },
        ],
        totalElements: 1,
      },
    }),
  );
  await page.goto("/operations/finance-clearance-policies");
  await expect(page.getByRole("columnheader", { name: /USD threshold/ })).toBeVisible();
  await expect(page.getByRole("cell", { name: /Zero balance/ })).toBeVisible();
  await page.getByRole("button", { name: "Refresh", exact: true }).click();
  await expect(page.getByText("Institution default", { exact: true })).toBeVisible();
  expect(errors).toEqual([]);
});
