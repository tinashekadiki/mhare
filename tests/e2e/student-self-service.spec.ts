import { expect, test, type Page } from "@playwright/test";
import { spawnSync } from "node:child_process";

const studentPortalUrl = process.env.STUDENT_PORTAL_URL ?? "http://localhost:3002";
const studentWorkspaceUrl = `${studentPortalUrl}/student`;
const testPassword = "Temporary-Student-Self-Service-42";

type StudentSelfServiceFixture = {
  runId: string;
  primaryStudentId: string;
  registrationId: string;
};

function createLiveFixture(fixtureManifestPath: string) {
  const result = spawnSync("bash", ["infrastructure/test/verify_student_self_service.sh"], {
    cwd: process.cwd(),
    encoding: "utf8",
    env: {
      ...process.env,
      SELF_SERVICE_FIXTURE_MANIFEST_PATH: fixtureManifestPath,
    },
  });
  if (result.status !== 0) throw new Error(result.stderr || result.stdout);
  return JSON.parse(result.stdout) as StudentSelfServiceFixture;
}

function cleanupLiveFixture(fixtureManifestPath: string) {
  const result = spawnSync(
    "bash",
    [
      "infrastructure/test/verify_student_self_service.sh",
      "--cleanup-manifest",
      fixtureManifestPath,
    ],
    {
      cwd: process.cwd(),
      encoding: "utf8",
    },
  );
  if (result.status !== 0) throw new Error(result.stderr || result.stdout);
}

async function login(page: Page, fixture: StudentSelfServiceFixture) {
  const email = `student-primary-${fixture.runId.slice(0, 8)}@example.test`;
  await page.goto(studentWorkspaceUrl);
  await page.locator("#username").fill(email);
  await page.locator("#password").fill(testPassword);
  await page.locator("#kc-login").click();
  await page.waitForURL(studentWorkspaceUrl, { timeout: 30_000 });
  await page.waitForLoadState("networkidle");
}

test.describe("Student self-service workspace", () => {
  test("uses Year and Semester while preserving governed registration ownership", async ({
    page,
  }, testInfo) => {
    test.setTimeout(90_000);
    const fixtureManifestPath = testInfo.outputPath("student-self-service-fixture.json");
    const fixture = createLiveFixture(fixtureManifestPath);
    const consoleErrors: string[] = [];
    page.on(
      "console",
      (message) => message.type() === "error" && consoleErrors.push(message.text()),
    );

    try {
      await login(page, fixture);

      await expect(page.getByRole("heading", { name: "Student workspace" })).toBeVisible();
      const studentNumberCard = page
        .getByText("Institutional identifier", { exact: true })
        .locator("..");
      await expect(
        studentNumberCard.getByText(`STU-SELF-${fixture.runId.slice(0, 8)}-1`, { exact: true }),
      ).toBeVisible();
      await expect(page.getByText("Self-service Biology", { exact: true }).first()).toBeVisible();

      await page.getByRole("tab", { name: "Registrations" }).click();
      await expect(page.getByText("Year 2 · Semester 2", { exact: true })).toBeVisible();
      await expect(page.getByText("CONFIRMED", { exact: true })).toBeVisible();

      await page.getByRole("button", { name: "View Semester 2 registration" }).click();
      const detailsDrawer = page.getByRole("dialog");
      await expect(detailsDrawer.getByText("Advanced Cell Biology", { exact: true })).toBeVisible();
      await expect(detailsDrawer.getByText("Plant Ecology", { exact: true })).toBeVisible();
      await expect(detailsDrawer.getByText(/1–2 of 2 records/)).toBeVisible();
      const detailsBox = await detailsDrawer.boundingBox();
      const viewport = page.viewportSize();
      expect(detailsBox).not.toBeNull();
      expect(viewport).not.toBeNull();
      if (detailsBox && viewport && viewport.width >= 640) {
        expect(detailsBox.x).toBeGreaterThan(viewport.width / 3);
      }
      await detailsDrawer.getByRole("button", { name: "Close" }).last().click();

      await page.getByRole("button", { name: "Start registration" }).first().click();
      const registrationDrawer = page.getByRole("dialog");
      await expect(registrationDrawer.getByLabel("Period number")).toHaveCount(0);
      await registrationDrawer.getByLabel("Year of study").click();
      await page.getByRole("option", { name: "Year 3", exact: true }).click();
      await registrationDrawer.getByLabel("Semester").click();
      await page.getByRole("option", { name: "Semester 1", exact: true }).click();
      await expect(registrationDrawer.getByText(/Molecular Biology/)).toBeVisible();
      await expect(registrationDrawer.getByText(/Biodiversity/)).toBeVisible();
      const registrationBox = await registrationDrawer.boundingBox();
      if (registrationBox && viewport && viewport.width >= 640) {
        expect(registrationBox.x).toBeGreaterThan(viewport.width / 3);
      }
      await registrationDrawer.getByRole("button", { name: "Cancel" }).click();

      await page.screenshot({
        path: testInfo.outputPath("student-self-service.png"),
        fullPage: true,
      });
      expect(consoleErrors).toEqual([]);
    } finally {
      cleanupLiveFixture(fixtureManifestPath);
    }
  });
});

test("waits for the selected study stage before creating a registration draft", async ({
  page,
}) => {
  const studentId = "registration-flow-student";
  const academicPeriodId = "registration-flow-academic-period";
  const programmeEnrolmentId = "registration-flow-enrolment";
  const programmeVersionId = "registration-flow-curriculum";
  const programme = { id: "registration-flow-programme", code: "CS", name: "Computer Science" };
  const academicPeriod = {
    id: academicPeriodId,
    code: "REG-E2E",
    name: "Registration test period",
    status: "OPEN",
    startDate: "2026-01-01",
    endDate: "2030-12-31",
  };
  const issuer =
    process.env.NUXT_PUBLIC_OIDC_ISSUER ??
    process.env.VITE_EMHARE_OIDC_ISSUER ??
    "http://localhost:8099/realms/emhare";
  const clientId =
    process.env.NUXT_PUBLIC_OIDC_CLIENT_ID ??
    process.env.VITE_EMHARE_OIDC_CLIENT_ID ??
    "emhare-web";
  await page.addInitScript(
    ({ storageKey, studentId }) =>
      localStorage.setItem(
        storageKey,
        JSON.stringify({
          access_token: "local-registration-browser-fixture",
          token_type: "Bearer",
          expires_at: Math.floor(Date.now() / 1000) + 3600,
          profile: { sub: studentId },
        }),
      ),
    { storageKey: `oidc.user:${issuer}:${clientId}`, studentId },
  );

  await page.route("**/api/**", (route) => route.fulfill({ status: 404, json: {} }));
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: studentId, displayName: "Registration Test Student", status: "ACTIVE" },
        portalAccess: "STUDENT",
        realmRoles: ["student"],
        roleAssignments: [],
        effectivePermissionCodes: [],
        operationalAccess: false,
      },
    }),
  );
  const enrolment = {
    id: programmeEnrolmentId,
    programmeId: programme.id,
    programmeCode: programme.code,
    programmeName: programme.name,
    programmeVersionId: null,
    status: "ACTIVE",
    commencementDate: "2026-01-01",
  };
  await page.route("**/api/student-records/me", (route) =>
    route.fulfill({
      json: {
        id: studentId,
        studentNumber: "R260001A",
        firstName: "Registration Test",
        lastName: "Student",
        status: "ACTIVE",
        studentType: "REGULAR",
        activeProgrammeEnrolmentCount: 1,
        defaultProgrammeEnrolment: enrolment,
        programmeEnrolments: [enrolment],
      },
    }),
  );
  await page.route("**/api/student-records/identity-cards/mine", (route) =>
    route.fulfill({ json: [] }),
  );
  await page.route("**/api/student-records/registrations/mine?**", (route) =>
    route.fulfill({
      json: {
        items: [],
        totalElements: 0,
        counts: {},
        context: { periods: [], latestConfirmed: null, confirmedCredits: 0 },
      },
    }),
  );
  for (const [url, items] of [
    ["**/api/documents/uploads?**", []],
    ["**/api/student-records/me/*/programmeEnrolments?**", [enrolment]],
    ["**/api/academic/*/programmes?**", [{ ...programme, maximumDurationPeriods: 6 }]],
    ["**/api/academic/*/academicPeriods?**", [academicPeriod]],
  ] as const) {
    await page.route(url, (route) =>
      route.fulfill({ json: { items, totalElements: items.length } }),
    );
  }
  const secondSemester = Promise.withResolvers<void>();
  await page.route("**/api/academic/registration-catalogue?**", async (route) => {
    const query = new URL(route.request().url()).searchParams;
    expect(query.get("programmeId")).toBe(programme.id);
    expect(query.has("programmeVersionId")).toBe(false);
    const periodNumber = Number(query.get("periodNumber"));
    if (periodNumber === 2) await secondSemester.promise;
    await route.fulfill({
      json: {
        programmeCode: programme.code,
        programmeVersionId,
        programmeVersionCode: "2026.1",
        academicPeriodId,
        academicPeriodCode: academicPeriod.code,
        academicPeriodName: academicPeriod.name,
        periodNumber,
        modules: [
          {
            curriculumModuleId: `curriculum-module-${periodNumber}`,
            moduleCode: `CS10${periodNumber}`,
            moduleName: periodNumber === 1 ? "Programming Foundations" : "Data Structures",
            moduleType: "COMPULSORY",
            creditValue: 15,
          },
        ],
      },
    });
  });
  await page.route("**/api/student-records/registrations/mine/access?**", (route) =>
    route.fulfill({
      json: { allowed: true, registrationType: "NORMAL", explanation: "Registration is open." },
    }),
  );

  let draftAttemptCount = 0;
  page.on("request", (request) => {
    if (
      request.method() === "POST" &&
      new URL(request.url()).pathname.endsWith("/api/student-records/registrations/mine")
    ) {
      draftAttemptCount++;
    }
  });
  await page.goto(studentWorkspaceUrl);
  await page.getByRole("button", { name: "Start registration" }).first().click({ timeout: 20_000 });
  const drawer = page.getByRole("dialog", { name: "Start academic registration" });
  const oldModule = drawer.getByText(/Programming Foundations/);
  await expect(oldModule).toBeVisible();

  try {
    await drawer.getByLabel("Semester").click();
    await page.getByRole("option", { name: "Semester 2", exact: true }).click();
    await expect(drawer.getByText("Validating approved curriculum")).toBeVisible();
    await expect(oldModule).toHaveCount(0);
    await drawer.getByRole("button", { name: "Create draft registration" }).click();
    const guidance = page.getByRole("dialog", { name: "Registration details are incomplete" });
    await expect(guidance).toContainText("Wait for the curriculum Module catalogue");
    await guidance.getByRole("button", { name: "Understood", exact: true }).click();
    expect(draftAttemptCount).toBe(0);
  } finally {
    secondSemester.resolve();
  }
  await expect(drawer.getByText(/Data Structures/)).toBeVisible();
  await expect(oldModule).toHaveCount(0);
});
