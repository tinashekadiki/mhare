// Author: Tinashe K
import { expect, test } from "@playwright/test";

test("applicants can preview stored PDFs and newly uploaded images in a draft", async ({
  page,
  context,
}) => {
  const portal = process.env.APPLICANT_PORTAL_URL ?? "http://localhost:3001";
  const issuer =
    process.env.NUXT_PUBLIC_OIDC_ISSUER ??
    process.env.VITE_EMHARE_OIDC_ISSUER ??
    "http://localhost:8099/realms/emhare";
  const clientId =
    process.env.NUXT_PUBLIC_OIDC_CLIENT_ID ??
    process.env.VITE_EMHARE_OIDC_CLIENT_ID ??
    "emhare-web";
  const pdfPage = await context.newPage();
  await pdfPage.setContent(
    '<main style="font:48px sans-serif;color:navy;border:4px double navy;text-align:center;padding:42px;">Document preview test<br/>Sample PDF · Page one</main>',
  );
  await pdfPage.setViewportSize({ width: 1280, height: 400 });
  const pdf = await pdfPage.pdf({ width: "690px", height: "310px", printBackground: true });
  const png = await pdfPage.screenshot({ clip: { x: 0, y: 0, width: 1280, height: 240 } });
  await pdfPage.close();
  await page.addInitScript(
    (key) =>
      window.top === window &&
      localStorage.setItem(
        key,
        JSON.stringify({
          id_token: "fixture",
          access_token: "fixture",
          token_type: "Bearer",
          profile: { sub: "preview", name: "Applicant Example" },
          expires_at: Math.floor(Date.now() / 1000) + 3600,
        }),
      ),
    "oidc.user:" + issuer + ":" + clientId,
  );
  const sections = [
    ["PERSONAL_DETAILS", "Applicant details"],
    ["NEXT_OF_KIN", "Next of kin"],
    ["QUALIFICATIONS", "Qualifications"],
    ["PROGRAMME_CHOICES", "Programme choices"],
    ["PAYMENT", "Application fee"],
    ["DECLARATION", "Review and declaration"],
  ].map(([code, name], i) => ({
    id: code,
    code,
    name,
    required: true,
    status: "IN_PROGRESS",
    sortOrder: i,
    minimumRecords: 1,
  }));
  const application = {
    id: "demo",
    applicationNumber: "EMH-AUG2027-00000121",
    applicantNumber: "A000023",
    applicantName: "Applicant Example",
    intakeCode: "AUG2027",
    applicationTypeName: "Undergraduate",
    status: "DRAFT",
    programmeChoices: [],
    paymentRequired: true,
    payment: null,
  };
  const documents = {
    requirements: [
      {
        requirementCode: "NATIONAL_ID",
        requirementName: "National ID",
        captureSectionCode: "PERSONAL_DETAILS",
        required: true,
        state: "PENDING",
        documentId: "pdf",
      },
      {
        requirementCode: "BIRTH_CERTIFICATE",
        requirementName: "Birth certificate",
        captureSectionCode: "PERSONAL_DETAILS",
        required: true,
        state: "MISSING",
        documentId: "",
      },
    ],
  };
  const workspace = {
    application,
    profile: {
      applicantCategoryCode: "LOCAL",
      firstName: "Applicant",
      lastName: "Example",
      primaryEmail: "applicant@example.test",
      version: 0,
    },
    sections,
    documents,
    nextOfKin: [],
    employmentHistory: [],
    qualifications: [],
    qualificationTypes: [],
    referees: [],
    professionalAchievements: [],
    programmeEntryPreferences: [],
    workflowProgress: { stages: [] },
  };

  await page.route("**/api/**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: { user: { id: "user", displayName: "Applicant Example" }, roleAssignments: [] },
    }),
  );
  await page.route("**/applications/demo/workspace", (route) => route.fulfill({ json: workspace }));
  await page.route("**/documents/*/prefill", (route) =>
    route.fulfill({ json: { personalFields: {}, warnings: [] } }),
  );
  let uploads = 0;
  let interrupted = true;
  const image = {
    id: "png",
    extractionStatus: "QUEUED",
    mimeType: "image/png",
    originalFileName: "birth.png",
    verificationStatus: "PENDING",
    documentTypeCode: "BIRTH_CERTIFICATE",
  };
  await page.route("**/documents/uploads", (route) => {
    uploads++;
    return route.fulfill({ json: image });
  });
  await page.route("**/documents/uploads?**", (route) => {
    const params = new URL(route.request().url()).searchParams;
    const stored =
      uploads &&
      !params.has("replacesDocumentId") &&
      params.get("documentTypeCode") === image.documentTypeCode;
    return route.fulfill({ json: { items: stored ? [image] : [] } });
  });
  await page.route("**/applications/demo/documents", (route) => {
    const body = route.request().postDataJSON();
    expect(body).toEqual({ documentId: image.id, requirementCode: image.documentTypeCode });
    if (interrupted) return route.abort();
    Object.assign(documents.requirements[1]!, { documentId: image.id, state: "PENDING" });
    return route.fulfill({ json: documents });
  });
  await page.route("**/uploads/*/ocr-extraction", (route) =>
    route.fulfill({ json: { status: "QUEUED" } }),
  );
  await page.route("**/uploads/*/download?disposition=inline", (route) => {
    const isPdf = route.request().url().includes("/pdf/");
    return route.fulfill({
      json: {
        downloadUrl: new URL(portal).origin + "/sample." + (isPdf ? "pdf" : "png"),
        originalFileName: isPdf ? "sample.pdf" : "birth.png",
        mimeType: isPdf ? "application/pdf" : "image/png",
      },
    });
  });
  await page.route("**/sample.pdf", (route) =>
    route.fulfill({
      body: pdf,
      contentType: "application/pdf",
      headers: { "Content-Disposition": "inline" },
    }),
  );
  await page.route("**/sample.png", (route) =>
    route.fulfill({ body: png, contentType: "image/png" }),
  );
  await page.goto(portal + "/applications/demo");
  await page.getByTitle("National ID preview").waitFor({ timeout: 14000 });
  await expect(page.getByText(/upload starts immediately/i)).toHaveCount(0);
  await page
    .locator('input[type="file"]')
    .nth(1)
    .setInputFiles({ name: "birth.png", mimeType: "image/png", buffer: png });
  await expect(
    page.getByText("Document could not be attached to this application", { exact: true }),
  ).toBeVisible();

  interrupted = false;
  await page.reload();
  await expect(page.getByAltText("Birth certificate preview")).toHaveJSProperty(
    "naturalWidth",
    1280,
  );
  await page.getByRole("button", { name: "Retry attachment" }).click();
  await expect(page.getByText("Retry attachment")).toHaveCount(0);
  await page.reload();
  await expect(page.getByText("Retry attachment")).toHaveCount(0);
  expect(uploads).toBe(1);
  const header = page.locator("header").first();
  await expect(header.getByText("Draft saved", { exact: true })).toHaveCount(1);
  await expect(header.getByText("Draft", { exact: true })).toHaveCount(0);
  await expect(header.getByText("Applicant Example")).toBeVisible();
  await expect(header.getByRole("button", { name: "Sign out" })).toBeVisible();
  await expect(header.getByText("Return to applications")).toHaveCount(0);
  await expect(header.locator("[data-emhare-product-logo]")).toBeVisible();
  await expect(page.getByAltText("Birth certificate preview")).toHaveJSProperty(
    "naturalWidth",
    1280,
  );
  await expect(page.getByTitle("National ID preview")).toHaveAttribute(
    "src",
    /sample.pdf#view=FitH/,
  );
  await page.setViewportSize({ width: 320, height: 800 });
  const card = page.locator("[data-evidence-document-id='pdf']");
  expect(
    await card.evaluate((element) => element.getBoundingClientRect().right),
  ).toBeLessThanOrEqual(320);
  expect(await card.evaluate((element) => element.scrollWidth <= element.clientWidth)).toBe(true);
});
