import { reportRun, verifyDownload, reportId as previewId } from "./support/report-run";
// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("verification opens academic review directly while lower preferences remain pending", async ({
  page,
}) => {
  const id = "00000000-0000-4000-8000-000000000096";
  await installStaffSession(page, id, "reviewer@example.test");
  await page.route("**/api/**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id, keycloakUserId: id, displayName: "Reviewer", status: "ACTIVE" },
        realmRoles: [],
        roleAssignments: [],
        operationalAccess: true,
        effectivePermissionCodes: ["ADMISSIONS_APPLICATION_REVIEW"],
      },
    }),
  );
  await page.route("**/api/core/admissions/action-staff?**", (route) => {
    expect(new URL(route.request().url()).searchParams.get("unit")).toBe(id);
    return route.fulfill({
      json: ["Science Reviewer (faculty@example.test)", "Science Reviewer (chair@example.test)"],
    });
  });
  const reason = "Verification completed.";
  let resolved = false;
  await page.route("**/api/admissions/work-items/" + id, (route) =>
    route.fulfill({
      json: {
        workspace: {
          application: {
            id,
            applicationNumber: "APP-96",
            applicantName: "Test Applicant",
            applicationTypeName: "Undergraduate",
            intakeCode: "AUG",
            paymentRequired: false,
            paymentClearanceStatus: "NOT_REQUIRED",
            status: resolved ? "UNDER_ACADEMIC_REVIEW" : "UNDER_REVIEW",
            programmeChoices: ["HFM", "HFISMGT", "HCS"].map((programmeCode, index) => ({
              id: "choice-" + index,
              programmeCode,
              programmeName: "Programme " + programmeCode,
              choiceRank: index + 1,
              choiceStatus: resolved && index === 0 ? "UNDER_ACADEMIC_REVIEW" : "PENDING",
            })),
          },
          profile: {
            firstName: "Test",
            lastName: "Applicant",
            applicantNumber: "AP-96",
            applicantCategoryCode: "LOCAL",
            completenessPercentage: 100,
          },
          sections: [],
          qualifications: [],
          nextOfKin: [],
          referees: [],
          employmentHistory: [],
          missingRequirements: [],
          documents: {
            requirements: [],
            pendingRequirementCodes: [],
            missingRequirementCodes: [],
            rejectedRequirementCodes: [],
          },
          workflowProgress: {
            currentStageCode: resolved ? "ACADEMIC_REVIEW" : "VERIFICATION",
            stages: [
              {
                sequence: 1,
                code: "VERIFICATION",
                label: "Verification",
                state: resolved ? "COMPLETED" : "CURRENT",
                statusLabel: resolved ? "Checks cleared" : "Checks in progress",
              },
              {
                sequence: 2,
                code: "ACADEMIC_REVIEW",
                label: "Academic review",
                state: resolved ? "CURRENT" : "PENDING",
                statusLabel: resolved ? "Open" : "Waiting for verification",
              },
            ],
          },
        },
        academicReview: resolved
          ? {
              status: "OPEN",
              programmeChoiceId: "choice-0",
              recommendationAcademicUnitId: id,
              recommendationAcademicUnitName: "Science",
            }
          : null,
        availableActions: [],
        blockers: [],
        auditHistory: resolved
          ? [{ fromStatus: "UNDER_REVIEW", toStatus: "UNDER_ACADEMIC_REVIEW", reason }]
          : [],
        documentVersions: [],
        publications: [],
      },
    }),
  );
  await page.route(
    "**/api/admissions/applications/" + id + "/verification/recheck",
    async (route) => {
      expect(route.request().method()).toBe("POST");
      resolved = true;
      await route.fulfill({ status: 204 });
    },
  );
  await page.goto("/operations/admissions/" + id);
  await expect(page.getByTestId("next-admissions-action")).toBeVisible({ timeout: 30000 });
  const tracker = page.getByTestId("application-workflow-progress");
  const action = page.getByTestId("next-admissions-action");
  expect((await tracker.boundingBox())!.x).toBeLessThan((await action.boundingBox())!.x);
  const tab = (name: string) => page.getByRole("tab", { name, exact: true });
  await expect(tab("Personal Details")).toHaveAttribute("aria-selected", "true");
  await expect(page.getByTestId("personal-details")).toBeVisible();
  await expect(page.getByRole("tab").last()).toHaveText("Audit");
  await tab("Documents").click();
  await expect(page.getByTestId("application-documents-panel")).toBeVisible();
  await expect(page.getByTestId("personal-details")).toBeHidden();
  await tab("Audit").click();
  await expect(page.getByRole("region", { name: "Audit history" })).toContainText(
    "No status changes",
  );
  await expect(action).toBeVisible();
  const current = page
    .getByTestId("application-workflow-progress")
    .locator('[aria-current="step"]');
  await action.getByRole("button", { name: "Recheck verification" }).click();
  await expect(current).toContainText("Academic review");
  await expect(tracker).not.toContainText("Eligibility");
  await expect(action.getByRole("listitem")).toHaveText([
    "Science Reviewer (faculty@example.test)",
    "Science Reviewer (chair@example.test)",
  ]);
  await expect(page.getByText("Processing blockers")).toHaveCount(0);
});

test("a unit decision maker can select only a permitted programme while another is under review", async ({
  page,
}) => {
  const id = "00000000-0000-4000-8000-000000000097";
  await installStaffSession(page, id, "faculty@example.test");
  await page.route("**/api/**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id, keycloakUserId: id, displayName: "Faculty", status: "ACTIVE" },
        realmRoles: [],
        roleAssignments: [],
        operationalAccess: true,
        effectivePermissionCodes: [
          "ADMISSIONS_APPLICATION_REVIEW",
          "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
          "ADMISSIONS_DECISION_MAKE",
        ],
      },
    }),
  );
  const programmeChoices = ["SCI", "LAW"].map((code, index) => ({
    id: code,
    programmeCode: code,
    programmeName: code + " degree",
    owningAcademicUnitName: code + " faculty",
    choiceStatus: "UNDER_ACADEMIC_REVIEW",
    choiceRank: index + 1,
  }));
  const action = "RECORD_ADMISSION_DECISION";
  await page.route("**/api/admissions/work-items/" + id, (route) =>
    route.fulfill({
      json: {
        workspace: {
          application: {
            id,
            applicationNumber: "APP-97",
            paymentClearanceStatus: "NOT_REQUIRED",
            applicantName: "Applicant",
            applicationTypeName: "Undergraduate",
            intakeCode: "AUG",
            status: "UNDER_ACADEMIC_REVIEW",
            programmeChoices,
          },
          profile: {
            firstName: "Test",
            lastName: "Applicant",
            applicantCategoryCode: "LOCAL",
            completenessPercentage: 100,
          },
          sections: [],
          qualifications: [],
          nextOfKin: [],
          referees: [],
          employmentHistory: [],
          missingRequirements: [],
          documents: {
            requirements: [],
            pendingRequirementCodes: [],
            missingRequirementCodes: [],
            rejectedRequirementCodes: [],
          },
          workflowProgress: {
            currentStageCode: "ACADEMIC_REVIEW",
            stages: [
              {
                sequence: 2,
                code: "ACADEMIC_REVIEW",
                label: "Academic review",
                state: "CURRENT",
                statusLabel: "Open",
              },
            ],
          },
        },
        programmeReviews: programmeChoices.map((choice, index) => ({
          ...choice,
          programmeChoiceId: choice.id,
          inScope: !index,
          review: { status: index ? "OPEN" : "RECOMMENDED" },
          actions: index ? [] : [action],
        })),
        availableActions: [action],
        blockers: [],
        auditHistory: [],
        documentVersions: [],
        publications: [],
      },
    }),
  );
  await page.goto("/operations/admissions/" + id);
  await page.getByRole("button", { name: "Decide on admission" }).click();
  await expect(page.getByRole("radio", { name: /SCI degree/ })).toBeChecked();
  await expect(page.getByRole("radio", { name: /LAW degree/ })).toBeDisabled();
  await page.route(
    "**/api/admissions/applications/" + id + "/choices/SCI/decision",
    async (route) => {
      expect(route.request().method()).toBe("POST");
      expect(route.request().postDataJSON().decision).toBe("ADMIT");
      await page.route("**/api/admissions/work-items/" + id, (read) =>
        read.fulfill({ status: 403 }),
      );
      await route.fulfill({ status: 200, json: {} });
    },
  );
  await page.getByRole("radio", { name: /^Admit/ }).check();
  await page.getByRole("button", { name: "Save decision" }).click();
  await expect(page.getByText("Admission decision recorded")).toBeVisible();
  await page.getByRole("button", { name: "OK", exact: true }).click();
  await expect(page).toHaveURL(/\/operations\/admissions\/?$/);
});

test("faculty selection cascades, expands ranked programmes per applicant and downloads the filtered list", async ({
  page,
}) => {
  const id = "00000000-0000-4000-8000-000000000096";
  await installStaffSession(page, id, "faculty@example.test");
  await page.route("**/api/**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id, keycloakUserId: id, displayName: "Reviewer", status: "ACTIVE" },
        realmRoles: [],
        roleAssignments: [],
        operationalAccess: true,
        effectivePermissionCodes: ["ADMISSIONS_ACADEMIC_UNIT_RECOMMEND"],
      },
    }),
  );
  await page.route("**/api/academic/lookups/intakes?**", (route) =>
    route.fulfill({
      json: {
        items: [
          { id: "feb", code: "FEB2027", name: "February 2027" },
          { id: "aug", code: "AUG2027", name: "August 2027" },
        ],
        totalElements: 2,
      },
    }),
  );
  const downloadIntakes: (string | null)[] = [];
  await page.route("**/api/admissions/work-items?**", (route) => {
    const intake = new URL(route.request().url()).searchParams.get("intakeId");
    return route.fulfill({
      json: {
        content: [
          {
            applicationId: id,
            applicationNumber: "APP-96",
            intakeCode: intake === "feb" ? "FEB2027" : intake === "aug" ? "AUG2027" : "ALL",
            applicantName: "Test Applicant",
            programmeName: "Computer Science",
            programmeCode: "HCS",
            choiceRank: 2,
            selectionChoices: [
              { choiceRank: 2, programmeCode: "HCS", programmeName: "Computer Science" },
              { choiceRank: 3, programmeCode: "MAT", programmeName: "Mathematics" },
            ],
            stage: "ACADEMIC_REVIEW",
            outcome: "UNDER_ACADEMIC_REVIEW",
            paymentState: "PAID",
            blockers: [],
            lastActivityAt: "2026-12-31T12:00:00Z",
          },
        ],
        totalElements: 1,
      },
    });
  });
  await page.route("**/api/admissions/work-items/selection/*", (route) => {
    const url = new URL(route.request().url());
    const parent = url.searchParams.get("parentId");
    const option = url.pathname.endsWith("/programmes")
      ? { id: "hcs", name: "HCS" }
      : parent
        ? { id: "dept", name: "Computing" }
        : { id: "faculty", name: "Science", hasChildren: true };
    return route.fulfill({ json: { items: [option], totalElements: 1 } });
  });
  await page.goto("/operations/admissions");
  await expect(page.getByRole("checkbox", { name: "Faculty selection" })).toHaveCount(0);
  await page.getByRole("link", { name: "Faculty selection", exact: true }).click();
  await expect(page).toHaveURL(/admissions\/faculty-selection\/?$/);
  await expect(page.getByText("Choice 2", { exact: true })).toBeVisible({ timeout: 30000 });
  const row = page.getByRole("row").filter({ hasText: "APP-96" });
  await expect(row).toHaveCount(1);
  await expect(row).not.toContainText("Choice 3");
  const showChoices = row.getByRole("button", { name: "Show all choices for APP-96" });
  await expect(showChoices).toHaveAttribute("aria-expanded", "false");
  await showChoices.click();
  await expect(row).toContainText("Choice 3");
  await expect(row).toContainText("Mathematics");
  const hideChoices = row.getByRole("button", { name: "Collapse choices for APP-96" });
  await expect(hideChoices).toHaveAttribute("aria-expanded", "true");
  await hideChoices.press("Enter");
  await expect(row).not.toContainText("Choice 3");
  await expect(row).toContainText("Choice 2");
  await expect(page.getByLabel("Previous choice outcome")).toHaveCount(0);
  const generator = page.getByRole("button", { name: "Report generator Faculty selection" });
  await expect(page.locator("[data-table-report]")).toHaveCount(1);
  await expect(generator).toHaveAttribute("aria-expanded", "false");
  await expect(page.getByLabel("Generate report", { exact: true })).toBeHidden();
  await generator.press("Enter");
  await expect(generator).toHaveAttribute("aria-expanded", "true");
  for (const [label, name] of [
    ["Academic unit 1", "Science"],
    ["Academic unit 2", "Computing"],
    ["Programme", "HCS"],
  ] as const) {
    await page.getByLabel(label, { exact: true }).first().click();
    await page.getByRole("option", { name, exact: true }).click();
  }
  await expect(page.getByLabel("Filter by intake", { exact: true })).toHaveCount(0);
  await reportRun(page, "selection", "faculty-selection", "admissions/reports", (body) => {
    downloadIntakes.push(body.intakeId ?? null);
    expect(body.academicUnitId).toBe("dept");
    expect(body.programmeId).toBe("hcs");
  });
  const controls = page.getByLabel("Generate report", { exact: true });
  const intakeSelector = controls.getByLabel("Selection list intake", { exact: true });
  const downloadButton = controls.getByRole("button", { name: "Generate", exact: true });
  await expect(intakeSelector).toBeVisible();
  await expect(downloadButton).toBeVisible();
  if ((page.viewportSize()?.width ?? 0) >= 768) {
    const selector = await intakeSelector.boundingBox();
    const button = await downloadButton.boundingBox();
    expect(Math.abs(selector!.y - button!.y)).toBeLessThan(6);
  }
  for (const [name, code] of [
    ["February 2027", "FEB2027"],
    ["August 2027", "AUG2027"],
    ["All intakes", "ALL"],
  ] as const) {
    await intakeSelector.click();
    await page.getByRole("option", { name, exact: true }).click();
    await expect(page.getByText(code, { exact: true })).toBeVisible();
  }
  await generator.click();
  await expect(row).toBeVisible();
  await expect(downloadButton).toBeHidden();
  await generator.click();
  await downloadButton.click();
  await verifyDownload(page, "faculty-selection");
  expect(downloadIntakes).toEqual([null]);
});

test("Outcomes report downloads the selected programme decision in each format", async ({
  page,
}) => {
  const id = "00000000-0000-4000-8000-000000000097";
  await page.route("**/api/**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await installStaffSession(page, id, "admissions@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id, keycloakUserId: id, displayName: "Admissions", status: "ACTIVE" },
        realmRoles: [],
        roleAssignments: [],
        operationalAccess: true,
        effectivePermissionCodes: ["ADMISSIONS_APPLICATION_REVIEW"],
      },
    }),
  );
  await page.route("**/api/admissions/work-items?**", (route) =>
    route.fulfill({ json: { content: [], totalElements: 0 } }),
  );
  const register = "**/api/admissions/work-items/outcomes";
  await page.route(register + "?**", (route) => {
    const query = new URL(route.request().url()).searchParams;
    expect(query.has("selection")).toBe(false);
    expect(query.has("choiceRanks")).toBe(false);
    const filtered = query.get("search") === "APP-97";
    const rejected = query.get("outcome") === "REJECTED";
    return route.fulfill({
      json: {
        content: [
          {
            applicationId: id,
            applicantName: "Test Student",
            applicationNumber: "APP-97",
            registrationNumber: rejected ? null : "R270001A",
            intakeCode: "AUG2027",
            applicationTypeName: "Undergraduate",
            programmeCode: "HCS",
            programmeName: "Computer Science",
            programmes: "HCS · Computer Science",
            outcomeDate: "2027-01-01",
            outcome: rejected ? "REJECTED" : "CONVERTED",
          },
        ],
        totalElements: filtered ? 1 : 36,
      },
    });
  });
  await page.route(register + "/units?**", (route) =>
    route.fulfill({
      json: { items: [{ id: "sci", name: "Science", hasChildren: false }], totalElements: 1 },
    }),
  );
  await page.route(register + "/programmes?**", (route) =>
    route.fulfill({ json: { items: [{ id: "hcs", name: "HCS" }], totalElements: 1 } }),
  );
  const runs = await reportRun(page, "outcomes", "outcomes-report", "admissions/reports", (body) =>
    expect(body).toEqual({
      academicUnitId: "sci",
      programmeId: "hcs",
      outcome: "REJECTED",
      search: "APP-97",
    }),
  );
  await page.goto("/operations/admissions");
  await page.getByRole("link", { name: "Outcomes report", exact: true }).click();
  await expect(page).toHaveURL(/admissions\/outcomes-report\/?$/);
  await expect(page.getByText("R270001A", { exact: true })).toBeVisible();
  const generator = page.getByRole("button", { name: "Report generator Outcomes report" });
  await expect(generator).toHaveAttribute("aria-expanded", "false");
  await expect(page.getByLabel("Outcome", { exact: true })).toBeHidden();
  await generator.click();
  await expect(generator).toHaveAttribute("aria-expanded", "true");
  await expect(page.getByRole("link", { name: "APP-97" })).toHaveAttribute(
    "href",
    new RegExp("/operations/admissions/" + id + "$"),
  );
  await expect(page.getByRole("button", { name: "Download selection list" })).toHaveCount(0);
  await page.getByLabel("Academic unit 1", { exact: true }).first().click();
  await page.getByRole("option", { name: "Science", exact: true }).click();
  await expect(page.getByRole("option", { name: "Science", exact: true })).toBeHidden();
  const search = page.getByLabel("Search applicant cases");
  await search.click();
  await search.fill("APP-97");
  await expect(page.getByText("1 application", { exact: true })).toBeVisible();
  await expect(page.getByLabel("Choices", { exact: true })).toHaveCount(0);
  await page.getByLabel("Programme", { exact: true }).first().click();
  await page.getByRole("option", { name: "HCS", exact: true }).click();
  await page.getByLabel("Outcome", { exact: true }).click();
  await page.getByRole("option", { name: "Rejected", exact: true }).click();
  await expect(page.getByRole("row").filter({ hasText: "APP-97" })).toContainText("Rejected");
  await page.getByRole("button", { name: "Generate", exact: true }).click();
  for (const format of ["CSV", "Excel", "PDF"])
    await verifyDownload(page, "outcomes-report", format);
  expect(runs()).toBe(1);
  await page.goto("/operations/admissions/accepted-students");
  await expect(page).toHaveURL(/admissions\/outcomes-report\/?$/);
});
