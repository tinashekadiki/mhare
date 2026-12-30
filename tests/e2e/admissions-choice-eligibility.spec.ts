// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("resolving the first choice moves the case to academic review while alternatives await rules", async ({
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
        effectivePermissionCodes: [
          "ADMISSIONS_APPLICATION_REVIEW",
          "ADMISSIONS_ELIGIBILITY_REVIEW",
        ],
      },
    }),
  );
  await page.route("**/api/core/admissions/action-staff?**", (route) => {
    expect(new URL(route.request().url()).searchParams.get("unit")).toBe(id);
    return route.fulfill({ json: ["Science Reviewer"] });
  });
  const reason = "Entry requirements met.";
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
              choiceStatus: resolved && index === 0 ? "UNDER_ACADEMIC_REVIEW" : "REQUIRES_REVIEW",
              evaluationSummary:
                resolved && index === 0
                  ? reason
                  : "No approved requirement set applies to this programme choice.",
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
            currentStageCode: resolved ? "ACADEMIC_REVIEW" : "ELIGIBILITY",
            stages: [
              {
                sequence: 1,
                code: "VERIFICATION",
                label: "Verification",
                state: "COMPLETED",
                statusLabel: "Checks cleared",
              },
              {
                sequence: 2,
                code: "ELIGIBILITY",
                label: "Eligibility",
                state: resolved ? "COMPLETED" : "CURRENT",
                statusLabel: resolved ? "Eligible choice found" : "Admissions review required",
                detail: resolved
                  ? "HFM advanced to academic review."
                  : "HFM · No approved requirement set applies to this programme choice.",
              },
              {
                sequence: 3,
                code: "ACADEMIC_REVIEW",
                label: "Academic review",
                state: resolved ? "CURRENT" : "PENDING",
                statusLabel: resolved ? "Open" : "Waiting for eligibility",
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
        availableActions: resolved ? [] : ["RESOLVE_ELIGIBILITY", "RECALCULATE_ELIGIBILITY"],
        blockers: resolved ? [] : ["HFM requires a reasoned eligibility resolution."],
        auditHistory: resolved
          ? [{ fromStatus: "UNDER_REVIEW", toStatus: "ELIGIBLE", reason }]
          : [],
        documentVersions: [],
        publications: [],
      },
    }),
  );
  await page.route(
    "**/api/admissions/applications/" + id + "/choices/*/eligibility-resolution",
    async (route) => {
      expect(route.request().method()).toBe("POST");
      expect(route.request().url()).toContain("/choices/choice-0/");
      expect(route.request().postDataJSON()).toEqual({ outcome: "ELIGIBLE", reason });
      resolved = true;
      await route.fulfill({ status: 204 });
    },
  );
  await page.goto("/operations/admissions/" + id);
  await expect(page.getByText("HFM requires a reasoned eligibility resolution.")).toBeVisible({
    timeout: 30000,
  });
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
  await current.getByRole("button", { name: "View Eligibility" }).click();
  await expect(tab("Programmes")).toHaveAttribute("aria-selected", "true");
  await expect(action.getByRole("region", { name: "Next required action" })).toBeFocused();
  await action.getByRole("button", { name: "Review HFM eligibility" }).click({ timeout: 6000 });
  const decision = page.getByRole("dialog", { name: "Resolve eligibility" });
  await expect(page.getByRole("dialog")).toHaveCount(1);
  await expect(decision.getByLabel("Note (optional)")).toHaveValue("");
  const save = decision.getByRole("button", { name: "Save decision" });
  await save.click();
  await expect(decision).toContainText("Select a decision.");
  await decision.getByRole("radio", { name: /^Eligible / }).check();
  await save.click();
  await expect(decision).toBeHidden();
  await tab("Audit").click();
  await expect(page.getByRole("region", { name: "Audit history" })).toContainText(reason);
  await tab("Programmes").click();
  await expect(page.getByTestId("recorded-eligibility")).toContainText(reason);
  await expect(page.getByTestId("application-workflow-progress")).toContainText(
    "HFM advanced to academic review.",
  );
  await expect(action).toContainText("Science Reviewer");
  await expect(current.getByRole("button")).toHaveCount(1);
  await expect(page.getByText("Processing blockers")).toHaveCount(0);
  await expect(
    page.getByRole("button", { name: /Resolve eligibility|Recalculate eligibility/ }),
  ).toHaveCount(0);
  await expect(
    page
      .getByRole("region", { name: "Programme choices" })
      .getByText("No approved requirement set applies to this programme choice."),
  ).toHaveCount(2);
});
