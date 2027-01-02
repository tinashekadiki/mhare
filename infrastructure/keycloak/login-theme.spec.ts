// Author: Tinashe K
// Run independently with npx playwright test --config infrastructure/keycloak
import { expect, test, type Page } from "@playwright/test";

const keycloakUrl = process.env.KEYCLOAK_URL ?? "http://localhost:8099";
const authorizationUrl = new URL("/realms/emhare/protocol/openid-connect/auth", keycloakUrl);
authorizationUrl.search = new URLSearchParams({
  client_id: "emhare-web",
  redirect_uri: process.env.EMHARE_REDIRECT_URI ?? "http://localhost:3001/auth/callback",
  response_type: "code",
  scope: "openid",
  code_challenge_method: "S256",
  code_challenge: "JR7CeRYrTOw3d_C63fQUm0_H4diuHD5laZdXflENxO8",
}).toString();

async function expectUniversityBranding(page: Page) {
  const crest = page.getByRole("img", { name: "University of Zimbabwe" });
  await expect(crest).toBeVisible();
  const homeUrl = process.env.EMHARE_PUBLIC_ROOT_URL;
  if (!homeUrl) throw new Error("Set EMHARE_PUBLIC_ROOT_URL to the public gateway URL");
  await expect(page.getByRole("link", { name: "University of Zimbabwe" })).toHaveAttribute(
    "href",
    homeUrl,
  );
  await expect(page.getByText("Powered by", { exact: true })).toBeVisible();
  await expect(page.getByRole("img", { name: "eMhare" })).toBeVisible();
  await expect
    .poll(() =>
      page
        .locator(".emhare-brand img")
        .evaluateAll(
          (images) => images.filter((image) => (image as HTMLImageElement).naturalWidth > 0).length,
        ),
    )
    .toBe(2);
  await expect(page.locator("body")).not.toContainText("eGate");
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
}

test("eMhare sign-in and account creation share the University branding", async ({ page }) => {
  await page.goto(authorizationUrl.href);
  await expect(page.getByRole("heading", { name: "Sign in to eMhare" })).toBeVisible();
  await expectUniversityBranding(page);
  await expect(page.locator("#username")).toBeEditable();
  await expect(page.locator("#password")).toHaveAttribute("type", "password");
  const passwordToggle = page.locator("button[data-password-toggle]");
  await passwordToggle.click();
  await expect(page.locator("#password")).toHaveAttribute("type", "text");
  await passwordToggle.click();
  await expect(page.locator("#password")).toHaveAttribute("type", "password");
  await expect(page.getByRole("button", { name: "Sign in", exact: true })).toBeEnabled();
  await page.getByRole("link", { name: "Create account" }).click();
  await expect(page.locator("#kc-register-form")).toBeVisible();
  await expectUniversityBranding(page);
  await page.getByRole("link", { name: "University of Zimbabwe" }).click();
  await expect(page).toHaveURL(process.env.EMHARE_PUBLIC_ROOT_URL!);
  await expect(page.locator("#portal-access")).toBeVisible();
});

test("password recovery retains eMhare branding when enabled", async ({ page }) => {
  await page.goto(authorizationUrl.href);
  const reset = page.locator('a[href*="/login-actions/reset-credentials"]');
  test.skip((await reset.count()) === 0, "Password reset is disabled in this realm");
  await reset.click();
  await expect(page.locator("#kc-reset-password-form")).toBeVisible();
  await expectUniversityBranding(page);
});

test("Create account defaults the username to the current email", async ({ page }) => {
  await page.goto(authorizationUrl.href);
  await page.getByRole("link", { name: "Create account" }).click();
  await expect(page.locator("#kc-register-form")).toBeVisible();
  await expect(page.locator("#username")).toBeHidden();
  await expect(page.locator('label[for="username"]')).toBeHidden();
  await page.locator("#email").fill("applicant@example.test");
  await expect(page.locator("#username")).toHaveValue("applicant@example.test");
  await page.locator("#email").fill("corrected@example.test");
  await expect(page.locator("#username")).toHaveValue("corrected@example.test");
  await expect(
    page.locator("#kc-register-form").getByText("Username", { exact: true }),
  ).toBeHidden();
});
