// Author: Tinashe K
import { createHash } from "node:crypto";
import { expect, test } from "@playwright/test";

test("applicants can preview stored PDFs and newly uploaded images in a draft", async ({
  page,
  context,
}) => {
  const portal = process.env.APPLICANT_PORTAL_URL ?? "http://localhost:3001";
  const pdfPage = await context.newPage();
  await pdfPage.setContent(
    '<main style="font:48px sans-serif;color:navy;border:4px double navy;text-align:center;padding:42px;">Document preview test<br/>Sample PDF · Page one</main>',
  );
  await pdfPage.setViewportSize({ width: 1280, height: 400 });
  const pdf = await pdfPage.pdf({ width: "690px", height: "310px", printBackground: true });
  const png = await pdfPage.screenshot({ clip: { x: 0, y: 0, width: 1280, height: 240 } });
  await pdfPage.close();
  await installApplicantSession(page);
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
      json: {
        user: { id: "user", displayName: "Applicant Example" },
        portalAccess: "APPLICANT",
        roleAssignments: [],
      },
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
  await expect(header.getByText(application.applicationNumber, { exact: true })).toBeVisible();
  await expect(page.getByText(/A000023|Request withdrawal|verification pending/i)).toHaveCount(0);
  await expect(page.getByLabel("First name")).not.toBeEditable();
  await expect(page.getByLabel("Last name")).not.toBeEditable();
  await expect(page.getByLabel("Applicant category")).toHaveCount(0);
  await expect(page.getByLabel("Passport number")).toHaveCount(0);
  const identity = page.getByLabel("National ID number");
  await identity.pressSequentially("631234567a01");
  await expect(identity).toHaveValue("63-1234567-A-01");
  await page.setViewportSize({ width: 320, height: 800 });
  const card = page.locator("[data-evidence-document-id='pdf']");
  expect(
    await card.evaluate((element) => element.getBoundingClientRect().right),
  ).toBeLessThanOrEqual(320);
  expect(await card.evaluate((element) => element.scrollWidth <= element.clientWidth)).toBe(true);
});

async function installApplicantSession(page: import("@playwright/test").Page) {
  const issuer =
    process.env.NUXT_PUBLIC_OIDC_ISSUER ??
    process.env.VITE_EMHARE_OIDC_ISSUER ??
    "http://localhost:8099/realms/emhare";
  const clientId =
    process.env.NUXT_PUBLIC_OIDC_CLIENT_ID ??
    process.env.VITE_EMHARE_OIDC_CLIENT_ID ??
    "emhare-web";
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
}

test("opens the fee step from a submitted application with only the configured online methods", async ({
  page,
}) => {
  const portal = process.env.APPLICANT_PORTAL_URL ?? "http://localhost:3001";
  await installApplicantSession(page);
  const application = {
    id: "submitted",
    status: "SUBMITTED",
    applicationTypeName: "Undergraduate",
    applicationNumber: "A2700001",
    applicantNumber: "A000023",
    paymentClearanceStatus: "PENDING",
    paymentRequired: true,
    programmeChoices: [],
    payment: {
      financePaymentReferenceId: "fee",
      reference: "A2700001",
      currencyCode: "USD",
      amountDue: 25,
      status: "PENDING",
    },
  };
  const documents = {
    requirements: [],
    pendingRequirementCodes: ["NATIONAL_ID"],
    missingRequirementCodes: [],
    rejectedRequirementCodes: [],
  };
  await page.route("**/api/**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: "user", displayName: "Applicant Example" },
        portalAccess: "APPLICANT",
        roleAssignments: [],
      },
    }),
  );
  await page.route("**/registers/myApplications?**", (route) =>
    route.fulfill({ json: { items: [application], totalElements: 1 } }),
  );
  await page.route("**/applications/submitted/documents/mine", (route) =>
    route.fulfill({ json: documents }),
  );
  await page.route("**/applications/submitted/workspace", (route) =>
    route.fulfill({
      json: {
        application,
        documents,
        profile: {
          applicantCategoryCode: "INTERNATIONAL",
          firstName: "Applicant",
          lastName: "Example",
        },
        sections: [
          { code: "PERSONAL_DETAILS", name: "Applicant details", status: "COMPLETE", sortOrder: 1 },
          { code: "PAYMENT", name: "Application fee", status: "IN_PROGRESS", sortOrder: 2 },
        ],
        workflowProgress: { stages: [] },
        nextOfKin: [],
        qualifications: [],
        referees: [],
        professionalAchievements: [],
        employmentHistory: [],
        programmeEntryPreferences: [],
      },
    }),
  );
  let card = false;
  await page.route("**/submitted/payment-options", (route) =>
    route.fulfill({
      json: { onlinePayment: { available: card }, ecoCash: { available: true }, zimSwitch: card },
    }),
  );
  await page.goto(portal + "/");
  await expect(page.getByText("Submitted", { exact: true })).toHaveCount(1);
  await expect(page.getByText("A2700001", { exact: true })).toHaveCount(1);
  await expect(
    page.getByText(
      /A000023|Payment reference|Amount due|pending verification|Payment confirmation pending/,
    ),
  ).toHaveCount(0);
  await page.getByRole("button", { name: "Make payment" }).click();
  await expect(page.getByRole("heading", { name: "Pay with EcoCash" })).toBeVisible();
  await expect(page.getByText(/Pay by card/)).toHaveCount(0);
  card = true;
  await page.reload();
  await expect(page.getByRole("button", { name: "Pay USD 25 now" })).toBeVisible();
  await expect(page.getByText(/Pay by card with iVeri/)).toBeVisible();
  await expect(page.getByRole("button", { name: "Pay with ZimSwitch" })).toBeVisible();
  await expect(page.getByText("A2700001", { exact: true })).toHaveCount(1);
  await expect(page.getByRole("heading", { name: "Pay with EcoCash" })).toBeVisible();
  const widget = "document.querySelector('.paymentWidgets').textContent='Secure test form'";
  const integrity = "sha384-" + createHash("sha384").update(widget).digest("base64");
  await page.route("**/submitted/zimswitch", (route) =>
    route.fulfill({ json: { checkoutId: "local-checkout", brands: "LOCAL", integrity } }),
  );
  await page.route("https://eu-test.oppwa.com/**", (route) =>
    route.fulfill({
      body: widget,
      contentType: "application/javascript",
      headers: { "Access-Control-Allow-Origin": "*" },
    }),
  );
  await page.getByRole("button", { name: "Pay with ZimSwitch" }).click();
  const paymentForm = page.locator("form.paymentWidgets");
  await expect(paymentForm).toHaveText("Secure test form");
  await expect(paymentForm).toHaveAttribute("data-brands", "LOCAL");
  await expect(paymentForm).toHaveAttribute("action", /section=PAYMENT&gateway=ZIMSWITCH/);
  await paymentForm.locator("..").getByRole("button", { name: "Close", exact: true }).click();
  await expect(paymentForm).toHaveCount(0);
  for (const icon of ["credit-card", "landmark", "lock-keyhole"]) {
    await expect(page.locator(`[class*="lucide"][class*="${icon}"]`).first()).toBeVisible();
  }

  test.setTimeout(120_000);
  let charges = 0;
  let checks = 0;
  const pending = {
    state: "PENDING",
    phoneEnding: "4567",
    attemptId: "original",
    available: true,
    remainingMillis: 70000,
  };
  await page.route("**/submitted/ecocash", (route) => {
    charges++;
    return route.fulfill({ json: pending });
  });
  await page.route("**/submitted/ecocash/check", (route) => {
    checks++;
    return route.fulfill({ json: pending });
  });
  const wallet = page.getByRole("region", { name: "EcoCash payment" });
  await wallet.locator("input").first().fill("0771234567");
  await wallet.getByRole("button", { name: /Pay USD 25 with EcoCash/ }).click();
  await expect(wallet.getByText(/Checking EcoCash/)).toBeVisible();
  await expect.poll(() => checks, { timeout: 5000 }).toBeGreaterThan(0);
  await expect(wallet.getByRole("timer")).toHaveText("60s", { timeout: 6500 });
  await expect(wallet.getByText(/Final check with EcoCash/)).toBeVisible({ timeout: 65000 });
  await expect(wallet.getByText("TIMEOUT")).toBeVisible({ timeout: 8000 });
  await wallet.getByRole("button", { name: /Retry USD 25 with EcoCash/ }).click();
  await expect(page.getByText(/charged twice/)).toBeVisible();
  await page.getByRole("button", { name: "Cancel", exact: true }).click();
  expect(charges).toBe(1);
});

test("a returning applicant can start in a different intake without exposing the internal reference", async ({
  page,
}) => {
  const portal = process.env.APPLICANT_PORTAL_URL ?? "http://localhost:3001";
  await installApplicantSession(page);
  const existing = {
    id: "previous",
    intakeCode: "FEB2027",
    status: "SUBMITTED",
    applicationNumber: "EMH-FEB2027-00000092",
    applicantNumber: "A000023",
    applicationTypeName: "Undergraduate",
    programmeChoices: [],
    paymentRequired: false,
    paymentClearanceStatus: "NOT_REQUIRED",
  };
  await page.route("**/api/**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: "user", displayName: "Applicant Example" },
        portalAccess: "APPLICANT",
        roleAssignments: [],
      },
    }),
  );
  await page.route("**/registers/myApplications?**", (route) =>
    route.fulfill({ json: { items: [existing], totalElements: 1 } }),
  );
  await page.route("**/applications/previous/documents/mine", (route) =>
    route.fulfill({
      json: {
        requirements: [],
        pendingRequirementCodes: [],
        missingRequirementCodes: [],
        rejectedRequirementCodes: [],
      },
    }),
  );
  await page.route("**/applications/applicant-categories", (route) =>
    route.fulfill({ json: [{ code: "LOCAL", label: "Local" }] }),
  );
  await page.route("**/lookups/startAvailability?**", (route) =>
    route.fulfill({ json: { open: true } }),
  );
  await page.route("**/lookups/startTypes?**", (route) =>
    route.fulfill({
      json: {
        items: [
          {
            id: "ug",
            name: "Undergraduate",
            code: "UG",
            entryTypeRequired: true,
            fee: { required: false },
            sections: [],
          },
        ],
        totalElements: 1,
      },
    }),
  );
  await page.route("**/lookups/startIntakes?**", (route) =>
    route.fulfill({
      json: {
        items: [
          { id: "aug", name: "August 2027", endsOn: "2027-07-31", maximumProgrammeChoices: 3 },
        ],
        totalElements: 1,
      },
    }),
  );
  await page.route("**/api/admissions/applications", (route) =>
    route.fulfill({ status: 201, json: { id: "new-august" } }),
  );
  await page.goto(portal + "/");
  await expect(page.getByText(existing.applicationNumber, { exact: true })).toBeVisible();
  await expect(page.getByText(/A000023/)).toHaveCount(0);
  await page.getByRole("link", { name: "Start application", exact: true }).click();
  for (const [label, name] of [
    ["Application type", "Undergraduate"],
    ["Intake", "August 2027"],
  ] as const) {
    await page.getByRole("button", { name: label, exact: true }).click();
    await page.getByRole("option").filter({ hasText: name }).click();
  }
  await expect(page.getByRole("radio", { name: /Normal/ })).toBeChecked();
  await expect(page.getByRole("button", { name: /A Level/ })).toBeVisible();
  await page.getByRole("radio", { name: /Mature/ }).check();
  await expect(page.getByRole("button", { name: /Second qualification/ })).toBeVisible();
  await page.getByRole("radio", { name: /Special/ }).check();
  await expect(page.getByRole("button", { name: /Other qualification/ })).toBeVisible();
  const submitted = page.waitForRequest(
    (request) =>
      request.url().endsWith("/api/admissions/applications") && request.method() === "POST",
  );
  await page.getByRole("button", { name: "Next", exact: true }).click();
  expect((await submitted).postDataJSON()).toMatchObject({
    intakeId: "aug",
    applicationTypeId: "ug",
    entryType: "SPECIAL",
  });
  await expect(page).toHaveURL(/applications\/new-august$/);
});

test("a fourth A Level pass changes the best three and the declaration warning waits for submit", async ({
  page,
}) => {
  const portal = process.env.APPLICANT_PORTAL_URL ?? "http://localhost:3001";
  await installApplicantSession(page);
  const subjects = ["English", "Geography", "Mathematics", "History"].map((name, index) => ({
    id: "subject-" + index,
    name,
    code: "S" + index,
  }));
  const board = { id: "board", code: "ZIMSEC", name: "ZIMSEC" };
  const grades = ["A", "B", "C", "D", "E", "U"].map((id, index) => ({
    id,
    name: id,
    points: 5 - index,
    pass: index < 5,
  }));
  const workspace = {
    application: {
      id: "draft",
      applicationNumber: "A12345",
      applicationTypeId: "ug",
      applicationTypeName: "Undergraduate",
      entryType: "NORMAL",
      intakeCode: "AUG2027",
      intakeId: "aug",
      status: "DRAFT",
      programmeChoices: [],
      paymentRequired: false,
      calculatedTotalPoints: 12,
      paymentClearanceStatus: "NOT_REQUIRED",
    },
    profile: {
      firstName: "Applicant",
      lastName: "Example",
      applicantCategoryCode: "LOCAL",
      version: 0,
    },
    sections: [
      { id: "qual", code: "QUALIFICATIONS", name: "Qualifications", required: true, sortOrder: 1 },
      {
        id: "review",
        code: "REVIEW_DECLARATION",
        name: "Review and declaration",
        required: true,
        sortOrder: 2,
        status: "IN_PROGRESS",
      },
    ],
    documents: { requirements: [], uploads: [] },
    nextOfKin: [],
    employmentHistory: [],
    professionalAchievements: [],
    programmeEntryPreferences: [],
    referees: [],
    workflowProgress: { stages: [] },
    qualificationTypes: [
      { value: "O_LEVEL", level: "O_LEVEL" },
      { value: "A_LEVEL", level: "A_LEVEL" },
    ],
    qualifications: [
      {
        id: "sitting",
        schoolAttendanceId: "school",
        verificationStatus: "CAPTURED",
        level: "A_LEVEL",
        documentId: "certificate",
        examBody: board,
        yearWritten: 2025,
        institutionName: "Riverside",
        countryId: "zw",
        version: 1,
        results: subjects.slice(0, 3).map((subject, index) => ({
          id: subject.id,
          subject,
          subjectNameSnapshot: subject.name,
          grade: grades[index]!.id,
          points: 5 - index,
        })),
      },
    ],
    schoolsAttended: [
      {
        id: "school",
        schoolName: "Riverside",
        countryCode: "ZW",
        startedOn: "2024-01-01",
        endedOn: "2025-12-31",
        version: 2,
      },
    ],
    missingRequirements: [
      "Qualifications: Complete O Level.",
      "Review and declaration: Review and accept the applicant declaration.",
    ],
    readyForSubmission: false,
  };
  await page.route("**/api/**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: "user", displayName: "Applicant Example" },
        portalAccess: "APPLICANT",
        roleAssignments: [],
      },
    }),
  );
  await page.route("**/applications/draft/workspace", (route) =>
    route.fulfill({ json: workspace }),
  );
  for (const [key, items] of Object.entries({
    subjects,
    grades,
    examBodies: [board],
    countries: [{ id: "zw", name: "Zimbabwe", iso2Code: "ZW" }],
  })) {
    await page.route("**/lookups/" + key + "?**", (route) => {
      const params = new URL(route.request().url()).searchParams;
      const excluded = params.get("excludeIds")?.split(",");
      const selected = params.get("ids")?.split(",");
      const available = items.filter(
        ({ id }) => !excluded?.includes(id) && (!selected || selected.includes(id)),
      );
      return route.fulfill({ json: { items: available, totalElements: available.length } });
    });
  }
  await page.route("**/applications/draft/qualification-stage", (route) =>
    route.fulfill({ json: workspace }),
  );
  await page.route("**/api/documents/uploads", (route) =>
    route.fulfill({
      status: 201,
      json: {
        id: "ordinary",
        documentTypeCode: "O_LEVEL",
        extractionStatus: "QUEUED",
        originalFileName: "results.pdf",
      },
    }),
  );
  await page.route("**/uploads/ordinary/ocr-extraction", (route) =>
    route.fulfill({ json: { status: "QUEUED" } }),
  );
  await page.goto(portal + "/applications/draft");
  await expect(page.getByRole("heading", { name: "O Level", exact: true })).toBeVisible();
  await expect(page.getByRole("heading", { name: /O level Certificate/ })).toHaveCount(0);
  await page.getByLabel("School attended").fill("Riverside");
  await page.getByRole("button", { name: "Country", exact: true }).click();
  await page.getByRole("option").filter({ hasText: "Zimbabwe" }).click();
  for (const [label, year] of [
    ["From", "2020"],
    ["To", "2023"],
  ] as const) {
    await page.getByRole("combobox", { name: label, exact: true }).click();
    await page.getByRole("option", { name: year, exact: true }).click();
    await expect(page.getByRole("option", { name: year, exact: true })).toHaveCount(0);
  }
  await expect(page.getByRole("heading", { name: "O level Certificate(s)" })).toBeVisible();
  await page.locator('#application-section-editor input[type="file"]').setInputFiles({
    name: "results.pdf",
    mimeType: "application/pdf",
    buffer: Buffer.from("%PDF-1.4"),
  });
  const boards = page.getByRole("button", { name: "Exam body", exact: true });
  await expect(boards).toHaveCount(5);
  await boards.first().click();
  await page.getByRole("option").filter({ hasText: "ZIMSEC" }).click();
  const years = page.getByRole("combobox", { name: "Year", exact: true });
  await years.first().click();
  await page.getByRole("option", { name: "2023", exact: true }).click();
  await expect(boards.last()).toContainText("ZIMSEC");
  await expect(years.last()).toContainText("2023");
  const options = page.getByRole("option");
  await expect(options).toHaveCount(0);
  const subjectFields = page.getByRole("button", { name: "Subject", exact: true });
  const english = options.filter({ hasText: "English" });
  await subjectFields.first().click();
  await english.click();
  await expect(options).toHaveCount(0);
  await subjectFields.nth(1).click();
  await expect(options.filter({ hasText: "Mathematics" })).toBeVisible();
  await expect(english).toHaveCount(0);
  await page.keyboard.press("Escape");
  await expect(options).toHaveCount(0);
  await years.nth(1).click();
  await page.getByRole("option", { name: "2022", exact: true }).click();
  await expect(options).toHaveCount(0);
  await subjectFields.nth(1).click();
  await expect(english).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(options).toHaveCount(0);
  await page.getByRole("button", { name: "Cancel", exact: true }).click();
  await page.getByRole("button", { name: /A Level/ }).click();
  await expect(page.getByRole("heading", { name: "A level Certificate(s)" })).toBeVisible();
  await expect(page.getByText("12 points", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: "Add subject" }).click();
  const field = (name: string) =>
    page
      .getByRole(["Year", "Grade"].includes(name) ? "combobox" : "button", { name, exact: true })
      .last();
  await expect(field("Year")).toContainText("2025");
  await expect(field("Exam body")).toContainText("ZIMSEC");
  await field("Subject").click();
  await expect(page.getByRole("option")).toHaveCount(1);
  await page.getByRole("option").filter({ hasText: "History" }).click();
  await field("Grade").click();
  await expect(page.getByRole("option", { name: "U", exact: true })).toHaveCount(0);
  await page.getByRole("option", { name: "A", exact: true }).click();
  await expect(page.getByText("14 points", { exact: true })).toBeVisible();
  const saved = page.waitForRequest((request) => request.url().endsWith("/qualification-stage"));
  await page.getByRole("button", { name: "Save and next" }).click();
  expect((await saved).postDataJSON()).toMatchObject({
    level: "A_LEVEL",
    schoolId: "school",
    versions: { sitting: 1 },
    results: expect.arrayContaining([
      { examBodyId: "board", yearWritten: 2025, subjectId: "subject-3", grade: "A" },
    ]),
  });
  await expect(page.getByText("Qualifications: Complete O Level.")).toBeVisible();
  await expect(page.getByText(/Review and accept the applicant declaration/)).toHaveCount(0);
  await page.getByRole("button", { name: "Submit application" }).click();
  await expect(page.getByText("Accept the declaration before submitting.")).toBeVisible();
});

test("shows online methods without a refresh when programme choices return a new fee reference", async ({
  page,
}) => {
  const portal = process.env.APPLICANT_PORTAL_URL ?? "http://localhost:3001";
  await installApplicantSession(page);
  const programme = { id: "science", code: "HCS", name: "Computer Science", entryOptions: [] };
  const workspace = {
    application: {
      id: "draft",
      applicationNumber: "A2700002",
      applicationTypeName: "Undergraduate",
      status: "DRAFT",
      paymentRequired: true,
      paymentClearanceStatus: "PENDING",
      programmeChoices: [{ programmeId: programme.id, choiceRank: 1 }],
      payment: null,
    },
    sections: [
      {
        code: "PROGRAMME_CHOICES",
        name: "Programme choices",
        status: "IN_PROGRESS",
        sortOrder: 1,
        minimumRecords: 1,
      },
      { code: "PAYMENT", name: "Application fee", status: "IN_PROGRESS", sortOrder: 2 },
    ],
    profile: { firstName: "Applicant", lastName: "Example", applicantCategoryCode: "LOCAL" },
    documents: { requirements: [] },
    workflowProgress: { stages: [] },
    qualifications: [],
    nextOfKin: [],
    referees: [],
    employmentHistory: [],
    professionalAchievements: [],
    programmeEntryPreferences: [],
  };
  await page.route("**/api/**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: "user", displayName: "Applicant Example" },
        portalAccess: "APPLICANT",
        roleAssignments: [],
      },
    }),
  );
  await page.route("**/lookups/myProgrammes?**", (route) =>
    route.fulfill({ json: { items: [programme], totalElements: 1 } }),
  );
  await page.route("**/applications/draft/workspace", (route) =>
    route.fulfill({ json: workspace }),
  );
  await page.route("**/applications/draft/programme-choices", (route) =>
    route.fulfill({
      json: {
        ...workspace,
        application: {
          ...workspace.application,
          payment: {
            financePaymentReferenceId: "fee",
            currencyCode: "USD",
            amountDue: 100,
            status: "PENDING",
          },
        },
      },
    }),
  );
  await page.route("**/draft/payment-options", (route) =>
    route.fulfill({
      json: { onlinePayment: { available: true }, ecoCash: { available: true }, zimSwitch: true },
    }),
  );
  await page.goto(portal + "/applications/draft");
  await page.getByRole("button", { name: "Next", exact: true }).click();
  await expect(page.getByRole("heading", { name: "Application fee", exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: "Pay USD 100 now" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Pay with ZimSwitch" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Pay with EcoCash" })).toBeVisible();
  await expect(page.getByText("Already paid by bank?")).toBeVisible();
});

test("staff declarations and Other wait for the required details before autosaving", async ({
  page,
}) => {
  const portal = process.env.APPLICANT_PORTAL_URL ?? "http://localhost:3001";
  await installApplicantSession(page);
  const workspace = {
    application: {
      id: "details",
      applicationNumber: "A12345",
      intakeCode: "AUG2027",
      applicationTypeName: "Undergraduate",
      status: "DRAFT",
      programmeChoices: [],
      paymentRequired: false,
    },
    profile: {
      applicantCategoryCode: "LOCAL",
      titleCode: "MR",
      firstName: "Applicant",
      lastName: "Example",
      genderCode: "MALE",
      nationalIdNumber: "63-1234567-A-01",
      dateOfBirth: "2000-01-01",
      countryId: "zw",
      nationalityCountryId: "zw",
      primaryPhone: "+263771234567",
      primaryEmail: "applicant@example.test",
      residentialAddress: "Harare",
      version: 0,
    },
    sections: [
      {
        id: "profile",
        status: "IN_PROGRESS",
        code: "PERSONAL_DETAILS",
        name: "Applicant details",
        required: true,
        sortOrder: 1,
      },
      {
        id: "kin",
        status: "NOT_STARTED",
        code: "NEXT_OF_KIN",
        name: "Next of kin",
        required: true,
        sortOrder: 2,
      },
    ],
    documents: { requirements: [] },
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
      json: {
        user: { id: "user", displayName: "Applicant Example" },
        portalAccess: "APPLICANT",
        roleAssignments: [],
      },
    }),
  );
  await page.route("**/applications/details/workspace", (route) =>
    route.fulfill({ json: workspace }),
  );
  await page.route("**/applicantProfile/DISABILITY_STATUSES?**", (route) =>
    route.fulfill({
      json: {
        items: [
          { id: "NONE", name: "None" },
          { id: "OTHER", name: "Other" },
        ],
        totalElements: 2,
      },
    }),
  );
  const saves: unknown[] = [];
  await page.route("**/applications/details/profile", (route) => {
    const profile = route.request().postDataJSON();
    saves.push(profile);
    Object.assign(workspace.profile, profile, { version: saves.length });
    return route.fulfill({ json: workspace });
  });
  await page.clock.install();
  await page.goto(portal + "/applications/details");
  const selectYes = async (label: string) => {
    await page.getByRole("combobox", { name: label, exact: true }).click();
    await page.getByRole("option", { name: "Yes", exact: true }).click();
    await expect(page.getByRole("listbox")).toHaveCount(0);
  };
  await selectYes("University staff member");
  const employee = page.getByLabel("Staff employment code number");
  await expect(employee).toBeVisible();
  await page.clock.fastForward(1100);
  expect(saves).toHaveLength(0);
  await employee.fill("EC2777");
  await selectYes("Dependant of a University staff member");
  await page.clock.fastForward(1100);
  expect(saves).toHaveLength(0);
  await page.getByLabel("Relationship to the staff member").fill("Child");
  await expect(page.getByText("Support requirements")).toHaveCount(0);
  await page.getByRole("button", { name: "Disability status", exact: true }).click();
  await page.getByRole("option", { name: "Other", exact: true }).click();
  await expect(page.getByRole("listbox")).toHaveCount(0);
  await page.clock.fastForward(1100);
  expect(saves).toHaveLength(0);
  await page.getByLabel("Specify other disability").fill("Low vision");
  await page.clock.fastForward(1100);
  await expect
    .poll(() => saves)
    .toEqual([
      expect.objectContaining({
        staffSponsorship: {
          staffMember: true,
          staffDependant: true,
          employeeNumber: "EC2777",
          relationship: "Child",
        },
        disabilityStatusCode: "OTHER",
        specialNeeds: "Low vision",
      }),
    ]);
  await page.getByRole("button", { name: /Next of kin/ }).click();
  await expect(page.getByLabel("Full name")).toBeVisible();
  await expect(page.getByText("Primary contact")).toHaveCount(0);
});
