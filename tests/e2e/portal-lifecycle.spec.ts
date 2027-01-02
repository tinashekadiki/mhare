// Author: Tinashe K
import { test, expect, type Page } from "@playwright/test";
const student = process.env.STUDENT_PORTAL_URL ?? "http://localhost:3002";
const applicant = process.env.APPLICANT_PORTAL_URL ?? "http://localhost:3001";
const staff = process.env.ADMIN_PORTAL_URL ?? "http://localhost:3100";
const issuer =
  process.env.NUXT_PUBLIC_OIDC_ISSUER ??
  process.env.VITE_EMHARE_OIDC_ISSUER ??
  "http://localhost:8099/realms/emhare";
const client =
  process.env.NUXT_PUBLIC_OIDC_CLIENT_ID ?? process.env.VITE_EMHARE_OIDC_CLIENT_ID ?? "emhare-web";

async function session(page: Page, access: string, eligible = false) {
  await page.addInitScript(
    (key) =>
      localStorage.setItem(
        key,
        JSON.stringify({
          access_token: "fixture",
          token_type: "Bearer",
          profile: { sub: "owner" },
          expires_at: Math.floor(Date.now() / 1000) + 1800,
        }),
      ),
    `oidc.user:${issuer}:${client}`,
  );
  await page.route("**/api/**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: "owner", displayName: "Learner", status: "ACTIVE" },
        roleAssignments: [],
        realmRoles: ["applicant"],
        operationalAccess: access === "ADMIN",
        portalAccess: access,
      },
    }),
  );
  await page.route("**/api/student-records/me/further-study", (route) =>
    route.fulfill({ json: { eligible, studentNumber: "R270123A", completed: [] } }),
  );
  await page.route("**/api/admissions/applications/applicant-categories", (route) =>
    route.fulfill({ json: [{ code: "LOCAL", label: "Local" }] }),
  );
  await page.route("**/api/admissions/lookups/startAvailability?**", (route) =>
    route.fulfill({
      json: { open: true, applicantCategories: [{ code: "LOCAL", label: "Local" }] },
    }),
  );
}
test("a graduate can start further studies within the Student Portal", async ({ page }) => {
  await session(page, "STUDENT", true);
  await page.goto(student + "/student/admissions");
  await page.getByRole("link", { name: "Apply for further studies" }).click();
  await expect(page).toHaveURL(student + "/student/admissions/applications/new");
  await expect(page.locator("#application-start-journey")).toBeVisible();
  await page.getByRole("link", { name: "Return to applications" }).click();
  await expect(page.getByText("My admissions")).toBeVisible();
});
test("a running programme blocks a direct application link and keeps history available", async ({
  page,
}) => {
  await session(page, "STUDENT");
  await page.goto(student + "/student/admissions/applications/new");
  await expect(page.getByText(/Further studies are unavailable/)).toBeVisible();
  await expect(page.locator("#application-start-journey")).toHaveCount(0);
});
for (const [access, origin, destination] of [
  ["APPLICANT", student + "/student", applicant],
  ["APPLICANT", staff + "/operations", applicant],
  ["STUDENT", applicant + "/applications/new", student + "/student"],
  ["STUDENT", staff + "/operations", student + "/student"],
  ["ADMIN", applicant, staff],
  ["ADMIN", student + "/student/admissions", staff],
])
  test(access + " redirected from " + origin, async ({ page }) => {
    await session(page, access);
    const requests: string[] = [];
    page.on("request", (request) => {
      if (/\/api\/(admissions|student-records)\//.test(request.url())) requests.push(request.url());
    });
    await page.route(destination + "/**", (route) => route.fulfill({ body: "Assigned portal" }));
    await page.route(destination, (route) => route.fulfill({ body: "Assigned portal" }));
    await page.goto(origin);
    await expect(page.locator("body")).toContainText("Assigned portal");
    expect(requests).toEqual([]);
  });
