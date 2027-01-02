// Author: Tinashe K
import { expect, type Page } from "@playwright/test";
export const reportId = "10000000-0000-4000-8000-000000000001";
export async function previewPdf(page: Page) {
  const fixture = await page.context().newPage();
  await fixture.setContent(
    '<h1>University of Zimbabwe</h1><p>Programme HCS</p><div style="break-before:page">Second page</div>',
  );
  const bytes = await fixture.pdf();
  await fixture.close();
  return bytes;
}
export async function reportRun(
  page: Page,
  code: string,
  filename: string,
  source = "admissions/reports",
  validate?: (body: Record<string, string>) => void,
) {
  const base = "**/api/" + source + "/runs";
  const ready = {
    id: reportId,
    state: "SUCCEEDED",
    code,
    title: filename,
    filename,
    completed: 4,
    total: 4,
    createdAt: "2027-01-01T12:00:00Z",
  };
  let submissions = 0;
  const pdf = await previewPdf(page);
  await page.route(base + "?**", (route) =>
    route.fulfill({
      json: {
        items: submissions ? [ready] : [],
        totalElements: submissions ? 1 : 0,
        activeCount: 0,
      },
    }),
  );
  await page.route(base + "/" + code, (route) => {
    expect(route.request().method()).toBe("POST");
    validate?.(route.request().postDataJSON());
    submissions++;
    return route.fulfill({ status: 202, json: { ...ready, state: "QUEUED", completed: 0 } });
  });
  await page.route(base + "/" + reportId, (route) => route.fulfill({ json: ready }));
  await page.route(base + "/" + reportId + "/pdf", (route) =>
    route.fulfill({ body: pdf, contentType: "application/pdf" }),
  );
  for (const extension of ["xlsx", "csv"])
    await page.route(base + "/" + reportId + "/" + extension, (route) =>
      route.fulfill({ body: "sample", contentType: "application/octet-stream" }),
    );
  return () => submissions;
}
export async function verifyDownload(page: Page, name: string, format = "PDF") {
  await expect(page.locator("canvas[aria-label='Report page 1']")).toBeVisible();
  await page.getByRole("button", { name: "Download", exact: true }).click();
  const modal = page.getByRole("dialog");
  await modal.getByRole("radio", { name: new RegExp(format, "i") }).check();
  const file = page.waitForEvent("download");
  await modal.getByRole("button", { name: "Download", exact: true }).click();
  expect((await file).suggestedFilename()).toBe(
    name + "." + (format === "Excel" ? "xlsx" : format.toLowerCase()),
  );
}
