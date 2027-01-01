// Author: Tinashe K
import { readFile } from "node:fs/promises";
import { expect, test } from "@playwright/test";

const applicantPortalUrl = (process.env.APPLICANT_PORTAL_URL ?? "http://localhost:3001").replace(
  /\/$/,
  "",
);
const studentPortalUrl = process.env.STUDENT_PORTAL_URL ?? "http://localhost:3002";

test.describe("applicant public entry", () => {
  test("downloads the application guide without signing in", async ({ page }) => {
    await page.goto(applicantPortalUrl, { waitUntil: "networkidle" });
    const applicationGuide = page
      .getByRole("region", { name: "How to apply" })
      .getByRole("link", { name: "Download application guide (PDF)" });
    const downloadStarted = page.waitForEvent("download");
    await applicationGuide.click();
    const guide = await downloadStarted;
    expect(guide.suggestedFilename()).toBe("How to Apply to UZ.pdf");
    const contents = await readFile(await guide.path());
    expect(contents.subarray(0, 5).toString()).toBe("%PDF-");
    await expect(page.getByRole("heading", { name: "How to apply" })).toBeVisible();
  });

  test("shares the gateway header and places application actions directly above the guide", async ({
    page,
  }, testInfo) => {
    await page.route("https://api.iconify.design/**", (route) => route.abort());
    const pageErrors: string[] = [];
    page.on("pageerror", (error) => pageErrors.push(error.message));
    await page.goto(applicantPortalUrl, { waitUntil: "networkidle" });
    await expect(page.getByRole("heading", { level: 1 })).toHaveText(
      "Apply to the University of Zimbabwe",
    );
    const crest = page.locator("[data-emhare-institution-logo]");
    await expect(crest).toBeVisible();
    await expect
      .poll(() => crest.evaluate((image: HTMLImageElement) => image.naturalWidth))
      .toBeGreaterThan(0);
    const applicantCrestPath = await crest.getAttribute("src");
    const bar = page.getByRole("navigation", { name: "Portals" });
    await expect(bar.getByRole("link")).toHaveCount(3);
    await expect(bar.locator('[aria-current="page"]')).toContainText("Applicants");
    await expect(page.locator("footer")).toHaveCount(1);
    await expect(page.locator("header button")).toHaveText("Sign in");
    await expect(page.locator("#admissions button")).toHaveCount(2);
    await expect(page.getByTestId("applicant-sign-in")).toHaveAccessibleName("Sign in");
    await expect(page.getByTestId("create-applicant-account")).toHaveAccessibleName(
      "Create account",
    );
    await expect(page.locator("#admissions h1")).toBeInViewport();
    await expect(page.getByTestId("applicant-sign-in")).toBeInViewport();
    await expect(page.getByTestId("create-applicant-account")).toBeInViewport();
    await expect(page.locator("#how-to-apply")).toBeVisible();
    await expect(page.locator("#before-you-apply details").first()).toHaveAttribute("open", "");
    await expect(page.locator("#admissions")).toHaveCSS("--hero-image", /student-laptop\.webp/);
    await expect(page.getByRole("heading", { name: "Before you apply" })).toBeVisible();
    const question = page.locator("summary").filter({ hasText: "Can I finish later?" });
    await question.focus();
    await page.keyboard.press("Enter");
    await expect(
      page.getByText("Yes. Sign in with the same account", { exact: false }),
    ).toBeVisible();
    await expect
      .poll(() =>
        page.evaluate(
          () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
        ),
      )
      .toBeLessThanOrEqual(1);
    await page.screenshot({ path: testInfo.outputPath("applicant-public.png"), fullPage: true });
    expect(pageErrors).toEqual([]);

    await crest.click();
    await expect(page).toHaveURL(new URL(studentPortalUrl.replace(/\/$/, "") + "/").href);
    await expect(page.getByRole("navigation", { name: "Portals" })).toBeVisible();
    await expect(page.locator("[data-emhare-institution-logo]")).toHaveAttribute(
      "src",
      applicantCrestPath!,
    );
    await expect
      .poll(() =>
        page
          .locator("[data-emhare-institution-logo]")
          .evaluate((image: HTMLImageElement) => image.naturalWidth),
      )
      .toBeGreaterThan(0);
  });

  test("sends returning applicants to sign-in", async ({ page }) => {
    await page.goto(applicantPortalUrl, { waitUntil: "networkidle" });
    const applicantHome = page.url();
    await page.getByTestId("applicant-sign-in").click();
    await expect(page).toHaveURL(/\/protocol\/openid-connect\/auth\?/);
    await expect(page.locator('input[name="username"]')).toBeVisible();
    expect(new URL(page.url()).searchParams.get("redirect_uri")).toBe(
      `${applicantPortalUrl}/auth/callback`,
    );
    await page.goBack();
    await expect(page).toHaveURL(applicantHome);
    await expect(page.getByTestId("applicant-sign-in")).toBeVisible();
    await expect(page.getByTestId("create-applicant-account")).toBeVisible();
  });

  test("sends new applicants to account registration", async ({ page }) => {
    await page.goto(applicantPortalUrl, { waitUntil: "networkidle" });
    const applicantHome = page.url();
    await page.getByTestId("create-applicant-account").click();
    await expect(page).toHaveURL(/\/protocol\/openid-connect\/auth\?.*prompt=create/);
    await expect(
      page.getByRole("heading", { name: /^(Register|Create your eMhare account)$/ }),
    ).toBeVisible();
    await expect(page.locator('input[name="email"]')).toBeVisible();
    expect(new URL(page.url()).searchParams.get("redirect_uri")).toBe(
      `${applicantPortalUrl}/auth/callback`,
    );
    await page.goBack();
    await expect(page).toHaveURL(applicantHome);
    await expect(page.getByTestId("applicant-sign-in")).toBeVisible();
    await expect(page.getByTestId("create-applicant-account")).toBeVisible();
  });
});
