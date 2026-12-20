import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";
for (const owner of ["registry", "finance"])
  test(owner + " can verify only its stage of a converted case", async ({ page }) => {
    const readerId = "00000000-0000-4000-8000-000000000097";
    await installStaffSession(page, readerId, "reader@example.test");
    await page.route("**/api/core/me", (route) =>
      route.fulfill({
        json: {
          user: {
            id: readerId,
            keycloakUserId: readerId,
            username: "reader@example.test",
            email: "reader@example.test",
            displayName: "Admissions officer",
            status: "ACTIVE",
          },
          realmRoles: [],
          roleAssignments: [],
          effectivePermissionCodes: [
            owner === "registry"
              ? "STUDENT_RECORDS_ADMISSION_CORRECTION_CONFIRM"
              : "FINANCE_ADMISSION_CORRECTION_CONFIRM",
          ],
          operationalAccess: true,
        },
      }),
    );
    await page.route(academicPageRoute, (route) =>
      fulfillAcademicPage(route, { json: { academicYears: [], academicPeriods: [], intakes: [] } }),
    );

    const id = "00000000-0000-4000-8000-000000000001";
    let submitted = false;
    await page.route(
      "**/api/admissions/correction-handoffs/" + owner + "?page=0&size=25",
      (route) =>
        route.fulfill({
          json: {
            totalElements: submitted ? 0 : 1,
            items: submitted
              ? []
              : [
                  {
                    id,
                    applicationId: id,
                    applicationNumber: "CASE-50",
                    originalStatus: "CONVERTED",
                    evidence: "Incorrect decision recorded",
                    decisionReason: "Original case compared",
                    registryAction: owner === "finance" ? "NO_CHANGE" : null,
                  },
                ],
          },
        }),
    );
    await page.route("**/api/admissions/correction-handoffs/" + owner + "/" + id, (route) => {
      expect(route.request().postDataJSON()).toEqual({
        action: "NO_CHANGE",
        recordId: null,
        reason: "Confirmed the case evidence",
      });
      submitted = true;
      return route.fulfill({
        json: { state: owner === "registry" ? "AWAITING_FINANCE" : "RECONCILED" },
      });
    });
    await page.goto("/operations/admission-correction-reviews");
    await expect(
      page.getByRole("heading", {
        name: owner === "registry" ? "Finance review" : "Registry review",
        exact: true,
      }),
    ).toHaveCount(0);
    await page.getByRole("button", { name: "Review outcome" }).click({ timeout: 30000 });
    await page.getByRole("combobox", { name: "Recorded outcome" }).click();
    await page.getByRole("option", { name: "No change required" }).click();
    await page.getByLabel("Evidence checked and reason").fill("Confirmed the case evidence");
    await page.getByRole("button", { name: "Confirm outcome", exact: true }).click();
    await page.locator(".swal2-confirm").click();
    await expect(page.getByText("No cases awaiting review on this page.")).toBeVisible();
    expect(submitted).toBe(true);
  });
