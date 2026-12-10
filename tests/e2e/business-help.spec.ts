// Author: Tinashe K
import { expect, test, type Page } from "@playwright/test";
import { UatIdentityKit, uatPassword, gatewayUrl } from "./support/postgrad-uat-fixtures";
const applicant = process.env.APPLICANT_PORTAL_URL ?? "http://localhost:3001";
const student = process.env.STUDENT_PORTAL_URL ?? "http://localhost:3002";
const staff = process.env.ADMIN_PORTAL_URL ?? "http://localhost:3100";
async function signIn(page: Page, username: string) {
  await page.locator("#username").fill(username);
  await page.locator("#password").fill(uatPassword);
  await page.locator("#kc-login").click();
}
test("all three help portals and every direct guide format require sign-in", async ({
  page,
  request,
}) => {
  for (const base of [applicant, student, staff]) {
    await page.goto(base + "/help");
    await expect(page.locator("#username")).toBeVisible();
  }
  for (const path of [
    "applicant/catalogue.json",
    "student/catalogue.json",
    "staff/intake-setup-guide/guide.html",
    "staff/intake-setup-guide/guide.pdf",
    "staff/intake-setup-guide/guide.css",
    "staff/intake-setup-guide/images/09-large-catalogue.png",
    "applicant/illustrations/register.png",
  ]) {
    expect((await request.get(gatewayUrl + "/api/documents/business-help/" + path)).status()).toBe(
      401,
    );
  }
});
test("signed-in staff can search the handbook and open the protected illustrated guide and PDF", async ({
  page,
}) => {
  const kit = await new UatIdentityKit().open();
  try {
    const user = await kit.createUser("staffhelp", "system-admin");
    await kit.systemAdministrator();
    const api = await kit.apiFor(user);
    await api.dispose();
    await page.goto(staff + "/help");
    await signIn(page, user.username);
    await page.getByRole("searchbox", { name: "Search processes" }).fill("intake programme");
    await page
      .getByRole("link", { name: "Create an intake and select its programmes", exact: true })
      .click();
    await expect(page.locator("#intake")).toContainText("Reopen the draft");
    await page.getByRole("link", { name: "Choose from a large catalogue" }).click();
    const frame = page.frameLocator('iframe[title="Step-by-step guide"]');
    await expect(frame.locator("#large-catalogue h2")).toBeVisible();
    await expect
      .poll(() =>
        frame.locator("#large-catalogue img").evaluate((img: HTMLImageElement) => img.naturalWidth),
      )
      .toBeGreaterThan(10);
    await frame.getByRole("link", { name: /PDF/i }).first().click();
    await expect(page.getByRole("link", { name: "Download guide PDF" })).toBeVisible();
  } finally {
    await kit.close();
  }
});
test("signed-in self-service users get their own topics and cannot download staff guides", async ({
  page,
}) => {
  const kit = await new UatIdentityKit().open();
  await kit.systemAdministrator();
  try {
    for (const [base, role, topic] of [
      [applicant, "applicant", "Confidential references"],
      [student, "student", "My student record and registration"],
    ] as const) {
      const context = await page
        .context()
        .browser()!
        .newContext({ viewport: page.viewportSize()! });
      try {
        const p = await context.newPage();
        const user = await kit.createUser("help" + role, role);
        const api = await kit.apiFor(user);
        expect(
          (
            await api.get("/api/documents/business-help/staff/intake-setup-guide/guide.pdf")
          ).status(),
        ).toBe(403);
        await api.dispose();
        await p.goto(base + "/help");
        await signIn(p, user.username);
        await p.getByRole("link", { name: topic, exact: true }).click();
        await expect(p.getByRole("heading", { name: topic, level: 1 })).toBeVisible();
        await p
          .getByRole("link", {
            name:
              role === "student"
                ? "Complete your student registration"
                : "Request and complete a confidential reference",
            exact: true,
          })
          .click();
        const reader = p.frameLocator('iframe[title="Step-by-step guide"]');
        await expect(reader.locator("#contents")).toBeVisible();
        await reader
          .locator("#step-1")
          .getByRole("link", { name: /Next step/ })
          .click();
        await expect
          .poll(() => reader.locator("#step-2").evaluate((el) => el.matches(":target")))
          .toBe(true);
        await reader
          .locator("#step-2")
          .getByRole("link", { name: /Previous step/ })
          .click();
        await expect
          .poll(() => reader.locator("#step-1").evaluate((el) => el.matches(":target")))
          .toBe(true);
        expect(
          await reader.locator("html").evaluate((el) => el.scrollWidth <= el.clientWidth + 1),
        ).toBe(true);
        await p.goto(base + "/help?topic=finance");
        await expect(
          p.getByRole("heading", { name: "This topic is unavailable in this portal" }),
        ).toBeVisible();
      } finally {
        await context.close();
      }
    }
  } finally {
    await kit.close();
  }
});

test("staff can follow every published HTML guide from its contents to the last section", async ({
  page,
}) => {
  test.setTimeout(90000);
  const kit = await new UatIdentityKit().open();
  try {
    await kit.systemAdministrator();
    const user = await kit.createUser("handbook", "system-admin");
    const api = await kit.apiFor(user);
    const catalogue = await api.get("/api/documents/business-help/staff/catalogue.json");
    expect(catalogue.ok()).toBeTruthy();
    const topics = (await catalogue.json()) as { guides: { path: string }[] }[];
    const guides = [
      ...new Set(
        topics
          .flatMap((topic) => topic.guides.map((guide) => guide.path))
          .filter((path) => path.endsWith("/guide.html")),
      ),
    ];
    expect(guides.length).toBeGreaterThanOrEqual(14);
    await api.dispose();
    await page.goto(staff + "/help");
    await signIn(page, user.username);
    await expect(page.getByRole("searchbox")).toBeVisible();
    for (const path of guides) {
      await test.step(path, async () => {
        await page.goto(staff + "/help?asset=" + path);
        const frame = page.frameLocator('iframe[title="Step-by-step guide"]');
        const contents = frame.locator("#contents");
        await expect(contents).toBeVisible();
        const sections = frame.locator("main section[id]");
        const finalSection = await sections.last().getAttribute("id");
        await contents.locator('a[href="#' + finalSection + '"]').click();
        await expect.poll(() => sections.last().evaluate((el) => el.matches(":target"))).toBe(true);
        await sections.last().getByRole("link", { name: "Back to contents" }).click();
        await expect.poll(() => contents.evaluate((el) => el.matches(":target"))).toBe(true);
        await expect
          .poll(() =>
            frame
              .locator("img")
              .evaluateAll((images) =>
                images.every((image) => (image as HTMLImageElement).naturalWidth > 0),
              ),
          )
          .toBe(true);
        expect(
          await frame.locator("html").evaluate((el) => el.scrollWidth <= el.clientWidth + 1),
        ).toBe(true);
      });
    }
  } finally {
    await kit.close();
  }
});
