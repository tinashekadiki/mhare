import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
// Author: Tinashe K
import { expect, test } from "@playwright/test";
import type { RecordAudit } from "../../packages/portal-shell/types/record-audit";
import { installStaffSession } from "./support/staff-session-fixture";

test("staff can scroll to the oldest record audit entry", async ({ page }) => {
  const staffId = "00000000-0000-4000-8000-000000000097";
  const recordId = "00000000-0000-4000-8000-000000000098";
  const recordPath = `/api/academic/compact-records/academic-units/${recordId}`;
  const oldestEntry = "Academic unit created";
  const history: RecordAudit = {
    createdAt: "2026-12-01T08:00:00Z",
    createdBy: staffId,
    updatedAt: "2026-12-12T08:00:00Z",
    updatedBy: staffId,
    entries: Array.from({ length: 12 }, (_, index) => ({
      occurredAt: `2026-12-${String(12 - index).padStart(2, "0")}T08:00:00Z`,
      actor: staffId,
      action: index === 11 ? oldestEntry : "Academic unit updated",
      reason: null,
      changes: [{ field: "Name", previous: "Previous unit name", current: "Current unit name" }],
    })),
  };

  await page.route("**/api/**", (route) => route.fulfill({ status: 503 }));
  await installStaffSession(page, staffId, "audit-reader@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: {
          id: staffId,
          keycloakUserId: staffId,
          displayName: "Audit Reader",
          status: "ACTIVE",
        },
        realmRoles: [],
        roleAssignments: [],
        effectivePermissionCodes: ["ACADEMIC_SETUP_UNIT_UPDATE"],
        operationalAccess: true,
      },
    }),
  );
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, {
      json: {
        academicUnitTypes: [],
        academicUnits: [],
        programmes: [],
        modules: [],
        academicYears: [],
        academicPeriods: [],
      },
    }),
  );
  await page.route(`**${recordPath}*`, (route) =>
    route.fulfill({
      json: {
        details: {
          title: "Faculty of Science",
          reference: "SCI",
          facts: [{ label: "Type", value: "Faculty" }],
        },
        audit: new URL(route.request().url()).searchParams.has("audit") ? history : null,
      },
    }),
  );

  await page.goto(`./operations/register-records/academic-units/${recordId}`);
  await expect(page.getByRole("heading", { name: "Faculty of Science" })).toBeVisible();
  await page.getByRole("tab", { name: "Audit", exact: true }).click();

  const auditHistory = page.getByRole("region", { name: "Audit history" });
  const oldestEntryHeading = auditHistory.getByRole("heading", { name: oldestEntry });
  await expect(auditHistory).toBeVisible();
  await expect(oldestEntryHeading).not.toBeInViewport();

  const scrollPanel = page.locator('[data-emhare-workspace] [data-slot="body"]').filter({
    has: auditHistory,
  });
  await expect
    .poll(() =>
      scrollPanel.evaluate((panel) => ({
        fitsUnderHeader: panel.getBoundingClientRect().bottom <= window.innerHeight,
        hasOverflow: panel.scrollHeight > panel.clientHeight,
      })),
    )
    .toEqual({ fitsUnderHeader: true, hasOverflow: true });

  await auditHistory.getByRole("heading", { name: "Audit history" }).hover();
  await page.mouse.wheel(0, 3_000);
  await expect(oldestEntryHeading).toBeInViewport({ ratio: 1 });
  await expect.poll(() => scrollPanel.evaluate((panel) => panel.scrollTop)).toBeGreaterThan(0);
});
