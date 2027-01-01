// Author: Tinashe K

import { expect, test, type Page } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

const studentPortalUrl = process.env.STUDENT_PORTAL_URL ?? "http://localhost:3002";
const applicantPortalUrl = process.env.APPLICANT_PORTAL_URL ?? "http://localhost:3001";
const adminPortalUrl = process.env.ADMIN_PORTAL_URL ?? "http://localhost:3000";

async function openPublicGateway(page: Page) {
  await page.goto(studentPortalUrl, { waitUntil: "domcontentloaded" });
  await expect(page.getByRole("navigation", { name: "Portals" })).toBeVisible({
    timeout: 15_000,
  });
}

const event = {
  publicationId: "publication-event",
  itemId: "item-event",
  versionId: "version-event",
  kind: "EVENT",
  slug: "open-day-2026",
  title: "University Open Day",
  summary: "Meet academic teams and explore student services.",
  schemaVersion: 1,
  structuredContent: [
    { type: "PARAGRAPH", text: "Prospective students and families are welcome." },
  ],
  publishFrom: "2026-08-17T08:00:00Z",
  pinned: false,
  featured: false,
  event: {
    startsAt: "2026-09-12T07:00:00Z",
    endsAt: "2026-09-12T13:00:00Z",
    timezone: "Africa/Harare",
    attendanceMode: "IN_PERSON",
    venueName: "Great Hall",
  },
};

const news = {
  publicationId: "publication-news",
  itemId: "item-news",
  versionId: "version-news",
  kind: "NEWS",
  slug: "research-week",
  title: "Research week opens",
  summary: "A week of public scholarship and discovery.",
  schemaVersion: 1,
  structuredContent: [{ type: "PARAGRAPH", text: "Join the university research community." }],
  publishFrom: "2026-08-17T08:00:00Z",
  pinned: false,
  featured: false,
};

const secondNews = {
  ...news,
  publicationId: "publication-news-2",
  itemId: "item-news-2",
  versionId: "version-news-2",
  slug: "innovation-hub",
  title: "Innovation hub welcomes student founders",
  summary: "New mentoring and prototyping support opens to university teams.",
};

const thirdNews = {
  ...news,
  publicationId: "publication-news-3",
  itemId: "item-news-3",
  versionId: "version-news-3",
  slug: "library-digital-collections",
  title: "Library expands digital collections",
  summary: "Students and researchers can now access additional academic resources.",
};

const notice = {
  ...news,
  publicationId: "publication-notice",
  itemId: "item-notice",
  versionId: "version-notice",
  kind: "NOTICE",
  slug: "registration-deadline",
  title: "Registration deadline reminder",
  summary: "Complete outstanding registration actions before the published deadline.",
  pinned: true,
};

const alert = {
  ...notice,
  publicationId: "publication-alert",
  itemId: "item-alert",
  versionId: "version-alert",
  kind: "ALERT",
  slug: "scheduled-maintenance",
  title: "Scheduled service maintenance",
  summary: "Selected online services will be briefly unavailable on Sunday morning.",
};

const importantLink = {
  ...news,
  publicationId: "publication-link",
  itemId: "item-link",
  versionId: "version-link",
  kind: "LINK",
  slug: "university-library",
  title: "University library",
  summary: "Search catalogues and digital resources.",
  externalUrl: "https://library.uz.ac.zw",
};

const campaign = {
  ...news,
  publicationId: "publication-campaign",
  itemId: "item-campaign",
  versionId: "version-campaign",
  kind: "CAMPAIGN",
  slug: "new-student-orientation",
  title: "New student orientation 2026",
  summary: "Find the programme, venues, and services that will help you start well.",
  featured: true,
};

test.describe("single public eMhare gateway", () => {
  test.beforeEach(async ({ page }) => {
    await page.route("**/api/communications/public/media/cover", (route) =>
      route.fulfill({
        path: "packages/portal-shell/public/images/gateway/student-laptop.webp",
        contentType: "image/webp",
      }),
    );
    await page.route("**/api/communications/public/home", (route) =>
      route.fulfill({
        contentType: "application/json",
        body: JSON.stringify({
          urgentNotices: [notice, alert],
          serviceCards: ["Registration", "Examinations", "Applications", "Graduation"].map(
            (title, index) => ({
              publicationId: "card-" + index,
              title,
              summary: "Learn about " + title,
              kind: "SERVICE_CARD",
              externalUrl:
                "https://www.uz.ac.zw/index.php/current-students/student-records/" +
                ["registration", "examinations", "applications", "graduations"][index],
              mediaUrl: index === 0 ? "/api/communications/public/media/cover" : null,
              structuredContent: [
                {
                  type: "SERVICE_CARD",
                  image: "library-learning",
                  style: ["navy", "ribbon", "gold", "ribbon"][index],
                  label: ["REGISTER", "Examinations", "APPLY", "Graduation"][index],
                  caption: ["at UZ", "", "to UZ", ""][index],
                },
              ],
            }),
          ),
          importantLinks: [
            importantLink,
            {
              ...importantLink,
              publicationId: "publication-link-fees",
              slug: "fees-information",
              title: "Fees information",
            },
            {
              ...importantLink,
              publicationId: "publication-link-calendar",
              slug: "academic-calendar",
              title: "Academic calendar",
            },
          ],
          featuredCampaign: campaign,
          upcomingEvents: [event],
          latestNews: [news, secondNews, thirdNews],
        }),
      }),
    );
    await page.route("**/api/communications/public/items/*", (route) => {
      const slug = new URL(route.request().url()).pathname.split("/").at(-1);
      const item = [event, news, secondNews, thirdNews, notice, campaign].find(
        (publication) => publication.slug === slug,
      );
      return item
        ? route.fulfill({ json: item })
        : route.fulfill({ status: 404, json: { detail: "Public item not found" } });
    });
  });

  test("aligns the identity and login controls above the navy portal bar", async ({ page }) => {
    await openPublicGateway(page);
    const header = page.getByRole("banner");
    await expect(header.getByRole("img")).toHaveCount(2);
    await expect(header.getByRole("img").first()).toHaveAttribute("alt", "eMhare");
    await expect(page.locator("#portal-access a")).toHaveCount(3);
    await expect(page.locator("footer")).toHaveCount(1);
    await expect(page.locator("#portal-access")).toHaveCSS("position", "sticky");
    const centres = await header.locator("img, .email, button").evaluateAll((elements) =>
      elements.map((element) => {
        const box = element.getBoundingClientRect();
        return box.top + box.height / 2;
      }),
    );
    expect(Math.max(...centres) - Math.min(...centres)).toBeLessThan(1);
    await header.getByRole("button", { name: "Login" }).click();
    await expect(page.locator("#gateway-login")).toBeVisible();
    await expect(page.locator("#gateway-login a")).toHaveCount(3);
    await page.keyboard.press("Escape");
    await expect(page.locator("#gateway-login")).not.toBeVisible();
    await header.getByRole("link", { name: "Student Email" }).click();
    await expect(page.getByRole("heading", { name: "Student email" })).toBeVisible();
    await page.getByRole("link", { name: "Return to eMhare" }).click();
    await expect(page.locator("#news")).toBeVisible();
  });

  test("keeps portal text and update messages legible with and without a feed", async ({
    page,
  }) => {
    await openPublicGateway(page);
    const bar = page.locator("#portal-access");
    const first = bar.getByRole("link").first();
    await expect(bar).toHaveCSS("background-color", "rgb(0, 31, 110)", { timeout: 2500 });
    await expect(bar).toHaveCSS("border-bottom-color", "rgb(203, 146, 14)");
    await expect(first.locator("strong")).toHaveCSS("color", "rgb(255, 255, 255)");
    await expect(first.locator("span")).toHaveCSS("color", "rgb(232, 240, 255)");
    await first.hover();
    await expect(first).toHaveCSS("background-color", "rgb(18, 61, 142)");
    await page.locator("header .login").focus();
    await page.keyboard.press("Tab");
    await expect(first).toBeFocused();
    await expect(first).toHaveCSS("outline-width", "3px");
    const update = page.locator(".announcement");
    await expect(update).toHaveCSS("background-color", "rgb(255, 249, 232)");
    await expect(update.locator("h2")).toHaveCSS("color", "rgb(0, 31, 110)");
    await page.route("**/api/communications/public/home", (route) =>
      route.fulfill({ status: 503, json: { detail: "Offline" } }),
    );
    await page.reload({ waitUntil: "domcontentloaded" });
    await expect(update).toHaveCSS("background-color", "rgb(255, 255, 255)");
    await expect(update.locator("p")).toHaveCSS("color", "rgb(31, 46, 69)");
    await expect(update.getByRole("button", { name: "Try again" })).toBeVisible();
    await expect(bar.getByRole("link")).toHaveCount(3);
  });

  test("keeps both brands and all portal destinations within a narrow desktop window", async ({
    page,
  }) => {
    await openPublicGateway(page);
    for (const width of [510, 375, 320]) {
      await page.setViewportSize({ width, height: 812 });
      await expect(page.locator("[data-emhare-institution-logo]")).toBeInViewport({ ratio: 1 });
      await expect(page.locator("[data-emhare-product-logo]")).toBeInViewport({ ratio: 1 });
      expect(
        await page.evaluate(() => document.documentElement.scrollWidth - innerWidth),
      ).toBeLessThanOrEqual(1);
    }
  });

  for (const portal of ["student", "staff"]) {
    test(`opens ${portal} sign-in directly after sign-out and returns home on Back`, async ({
      page,
    }) => {
      await page.addInitScript(() => localStorage.setItem("emhare:explicitSignOut", "signed-out"));
      await page.route("**/.well-known/openid-configuration", (route) => {
        const issuer = route.request().url().split("/.well-known/")[0];
        return route.fulfill({
          json: { issuer, authorization_endpoint: issuer + "/protocol/openid-connect/auth" },
        });
      });
      await page.route("**/protocol/openid-connect/auth?**", (route) =>
        route.fulfill({ contentType: "text/html", body: "<h1>Keycloak sign-in</h1>" }),
      );
      await openPublicGateway(page);
      await page.getByRole("link", { name: new RegExp("Open " + portal + " portal", "i") }).click();
      await expect(page.getByRole("heading", { name: "Keycloak sign-in" })).toBeVisible();
      const request = new URL(page.url());
      expect(request.searchParams.get("prompt")).toBe("login");
      const portalUrl = portal === "staff" ? adminPortalUrl : studentPortalUrl;
      expect(request.searchParams.get("redirect_uri")).toBe(
        new URL("auth/callback", portalUrl + "/").href,
      );
      await page.goBack();
      await expect(page).toHaveURL(new URL(studentPortalUrl + "/").href);
      await expect(page.getByRole("navigation", { name: "Portals" })).toBeVisible();
    });
  }

  test("loads anonymously and routes every code-owned portal card", async ({ page }, testInfo) => {
    const consoleErrors: string[] = [];
    const failedRequests: string[] = [];
    page.on("console", (message) => {
      if (message.type() === "error") consoleErrors.push(message.text());
    });
    page.on("requestfailed", (request) =>
      failedRequests.push(`${request.method()} ${request.url()}`),
    );

    await openPublicGateway(page);
    await expect(
      page.getByRole("banner").getByRole("img", { name: "University of Zimbabwe" }),
    ).toHaveAttribute("src", "/images/brand/university-of-zimbabwe-logo.png");
    await expect
      .poll(() =>
        page
          .getByRole("link", { name: /Apply or track an application/i })
          .evaluate((link: HTMLAnchorElement) => link.href),
      )
      .toBe(new URL(`${applicantPortalUrl}/`).href);
    await expect
      .poll(() =>
        page
          .getByRole("link", { name: /Open student portal/i })
          .evaluate((link: HTMLAnchorElement) => link.href),
      )
      .toBe(new URL(`${studentPortalUrl}/student#sign-in`).href);
    await expect
      .poll(() =>
        page
          .getByRole("link", { name: /Open staff portal/i })
          .evaluate((link: HTMLAnchorElement) => link.href),
      )
      .toBe(new URL(`${adminPortalUrl}/#sign-in`).href);
    const latestNewsRegion = page.getByRole("region", { name: "Latest news" });
    await expect(latestNewsRegion.getByRole("heading", { name: "Latest news" })).toBeVisible();
    await expect(
      latestNewsRegion.getByRole("heading", { name: "Research week opens" }),
    ).toBeVisible();
    await expect(page.locator("#notices li > a")).toHaveCount(2);
    await expect(page.locator("#notices .emhare-panel")).toHaveCount(0);
    await expect(page.getByText("Registration deadline reminder")).toBeVisible();
    await expect(page.getByRole("heading", { name: "Important links" })).toBeVisible();
    const services = page.getByRole("region", { name: "Featured services" });
    await expect(services.locator("article")).toHaveCount(3);
    await expect(services.getByRole("link", { name: /Registration/ })).toHaveAttribute(
      "href",
      /student-records\/registration$/,
    );
    // The first card is the only visible one on narrow screens.
    await services.getByRole("button", { name: "Previous service" }).click();
    await expect(
      services
        .locator("article")
        .first()
        .getByRole("link", { name: /Graduation/ }),
    ).toHaveAttribute("href", /student-records\/graduations$/);
    await services.getByRole("button", { name: "Next service" }).click();
    await expect(services.locator("article").first()).toContainText("REGISTER");
    await expect(page.locator(".announcement a")).toHaveAttribute(
      "href",
      `/campaigns/${campaign.slug}`,
    );
    await page.screenshot({ path: testInfo.outputPath("public-gateway.png"), fullPage: true });
    await expect
      .poll(() =>
        page
          .locator("main img")
          .evaluateAll((images) =>
            images.every((image) => (image as HTMLImageElement).naturalWidth > 0),
          ),
      )
      .toBe(true);
    await latestNewsRegion.getByRole("link", { name: /Research week opens/ }).click();
    await expect(page.getByRole("heading", { name: "Research week opens" })).toBeVisible();

    expect(consoleErrors).toEqual([]);
    expect(failedRequests).toEqual([]);
  });

  test("shows an event detail and exposes its calendar download without horizontal overflow", async ({
    page,
  }) => {
    await openPublicGateway(page);
    await page.getByRole("link", { name: "University Open Day" }).click();
    await expect(page).toHaveURL(/\/events\/open-day-2026$/);
    await expect(page.getByRole("heading", { name: "University Open Day" })).toBeVisible();
    await expect(page.getByText("Prospective students and families are welcome.")).toBeVisible();
    await expect(page.getByRole("link", { name: /Download calendar event/i })).toHaveAttribute(
      "href",
      /calendar\.ics$/,
    );

    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
    );
    expect(overflow).toBeLessThanOrEqual(1);
  });

  test("public news, notices, and campaigns use the shared content layout", async ({ page }) => {
    for (const [kind, item] of [
      ["news", news],
      ["notices", notice],
      ["campaigns", campaign],
    ] as const) {
      await page.goto(`${studentPortalUrl}/${kind}/${item.slug}`);
      await expect(page.getByRole("heading", { name: item.title, exact: true })).toBeVisible();
      await expect(page.getByRole("link", { name: "Public gateway" })).toBeVisible();
      await expect
        .poll(() => page.evaluate(() => document.documentElement.scrollWidth - innerWidth))
        .toBeLessThanOrEqual(1);
    }
  });

  test("an unavailable public item keeps the return link readable", async ({ page }) => {
    await page.goto(`${studentPortalUrl}/news/unavailable-story`);
    await expect(page.getByText("This public item is unavailable", { exact: true })).toBeVisible();
    await expect(page.getByRole("link", { name: "Return to eMhare" })).toHaveCSS(
      "color",
      "rgb(16, 33, 61)",
    );
  });
});

test("staff can preview and save a homepage service card", async ({ page }, testInfo) => {
  const id = "00000000-0000-4000-8000-000000000172";
  const email = "publisher@example.test";
  await page.route("**/api/**", (route) =>
    route.fulfill({ status: 503, json: { detail: "Outside the editor fixture" } }),
  );
  await installStaffSession(page, id, email);
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id, email, displayName: "Publisher", status: "ACTIVE" },
        realmRoles: ["system-admin"],
        roleAssignments: [],
        effectivePermissionCodes: ["COMMUNICATIONS_AUTHOR"],
        operationalAccess: true,
      },
    }),
  );
  const item = {
    itemId: "card-id",
    versionId: "version-id",
    kind: "SERVICE_CARD",
    title: "Student registration",
    workflowStatus: "DRAFT",
    versionNumber: 1,
  };
  let draft: Record<string, unknown> | undefined;
  await page.route("**/api/communications/editorial/**", (route) => {
    if (route.request().method() === "POST") {
      draft = route.request().postDataJSON();
      return route.fulfill({ json: item });
    }
    if (route.request().url().endsWith("/items/card-id"))
      return route.fulfill({ json: { ...draft, item } });
    return route.fulfill({ json: { items: [], page: 0, size: 25, totalItems: 0, totalPages: 0 } });
  });
  await page.goto(adminPortalUrl + "/operations/communications", { waitUntil: "domcontentloaded" });
  await page.getByRole("button", { name: "New public item" }).click();
  async function choose(field: string, option: string) {
    await page.getByLabel(field).first().click();
    await page.getByRole("option", { name: option, exact: true }).click();
  }
  await choose("Content kind", "Homepage service card");
  await page.getByLabel("Title", { exact: true }).fill(item.title);
  await page
    .getByLabel("Summary", { exact: true })
    .fill("Check registration requirements and dates.");
  await choose("Read more destination", "Registration");
  await choose("Badge style", "Navy circle");
  await page.getByLabel("Badge text").fill("REGISTER");
  await page.getByLabel("Badge caption").fill("at UZ");
  await expect(page.locator("aside .badge")).toContainText("REGISTER");
  await expect(page.locator("aside .photo > img")).toHaveJSProperty("complete", true);
  await expect
    .poll(() =>
      page.locator("aside .photo > img").evaluate((image: HTMLImageElement) => image.naturalWidth),
    )
    .toBeGreaterThan(0);
  await expect(page.locator("aside").getByRole("link", { name: "Read more" })).toHaveAttribute(
    "href",
    /student-records\/registration$/,
  );
  await page.screenshot({ path: testInfo.outputPath("service-card-editor.png"), fullPage: true });
  await page.getByRole("button", { name: "Save draft" }).click();
  await expect(page.getByRole("button", { name: "Submit for review" })).toBeVisible();
  expect(draft).toMatchObject({
    kind: "SERVICE_CARD",
    title: item.title,
    structuredContent: [
      { type: "SERVICE_CARD", label: "REGISTER", style: "navy", caption: "at UZ" },
    ],
  });
});
