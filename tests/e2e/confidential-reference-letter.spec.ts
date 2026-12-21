// Author: Tinashe K
import { expect, test } from "@playwright/test";
test("a referee submits the required file before the confidential response", async ({ page }) => {
  const path = "/api/admissions/referee-references/test-invitation";
  const invitation = {
    applicantName: "Tariro Dube",
    applicationNumber: "TEST-1",
    applicationTypeName: "Postgraduate",
    refereeName: "Chipo Ncube",
    refereeOrganisation: "University",
    status: "OPENED",
    letterRequired: true,
  };
  const submissions: string[] = [];
  await page.route("**" + path, async (route) => {
    if (route.request().method() === "POST") {
      submissions.push("response");
      expect(route.request().postDataJSON().comments).toContain("Research");
    }
    await route.fulfill({
      json: { ...invitation, status: submissions.includes("response") ? "SUBMITTED" : "OPENED" },
    });
  });
  await page.route("**" + path + "/letter", async (route) => {
    expect(route.request().headers()["content-type"]).toContain("multipart/form-data");
    expect(route.request().postDataBuffer()?.toString()).toContain("reference.pdf");
    submissions.push("letter");
    await route.fulfill({ json: { ...invitation, letterFileName: "reference.pdf" } });
  });
  await page.goto(
    (process.env.APPLICANT_PORTAL_URL ?? "http://localhost:3001") + "/references/test-invitation",
  );
  await page.getByLabel("Relationship to applicant").fill("Academic supervisor");
  await page.getByLabel("Years known").fill("4");
  await page.getByLabel("Recommendation").click();
  await page.getByRole("option", { name: "Strongly recommend" }).click();
  await expect(page.getByRole("listbox")).toBeHidden();
  await page.getByLabel("Reference comments").click();
  await page
    .getByLabel("Reference comments")
    .fill("Research and academic work demonstrated good judgement.");
  await page
    .getByLabel(
      "I confirm that this confidential reference is accurate and represents my own assessment.",
    )
    .click();
  const submit = page.getByRole("button", { name: "Submit confidential reference" });
  await expect(submit).toBeDisabled();
  await page.getByLabel("Reference letter (required)").setInputFiles({
    name: "reference.pdf",
    mimeType: "application/pdf",
    buffer: Buffer.from("%PDF-1.7 fixture"),
  });
  await expect(submit).toBeEnabled();
  await submit.click();
  await expect(page.getByRole("heading", { name: "Reference submitted" })).toBeVisible();
  expect(submissions).toEqual(["letter", "response"]);
  await page.reload();
  await expect(page.getByRole("heading", { name: "Reference submitted" })).toBeVisible();
  await expect(page.getByLabel("Reference comments")).toHaveCount(0);
});
