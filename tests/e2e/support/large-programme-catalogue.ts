// Author: Tinashe K
import { expect, type Locator } from "@playwright/test";

export function largeProgrammeCatalogue(programmeLevelId: string) {
  return Array.from({ length: 620 }, (_, index) => ({
    id: `00000000-0000-4000-9000-${String(index + 1).padStart(12, "0")}`,
    code: `P${String(index + 1).padStart(4, "0")}`,
    name: index === 612 ? "Applied Statistical Computing" : `Catalogue Programme ${index + 1}`,
    programmeLevelId,
    programmeLevelName: "Training level",
    owningAcademicUnitName: "Training department",
    status: "ACTIVE",
  }));
}

// Exercise both shared-picker hosts and leave only the host's real target selected for saving.
export async function selectProgrammeFromLargeCatalogue(picker: Locator, targetCode: string) {
  const search = picker.getByRole("searchbox", { name: "Search programmes by code or name" });
  await expect(picker.locator("[data-programme-option]")).toHaveCount(10);
  await search.click();
  await expect(search).toBeFocused();
  await search.fill("P01");
  await expect(picker.getByText("1–10 of 100", { exact: true })).toBeVisible();
  await picker.getByRole("button", { name: "Select all matching programmes" }).click();
  await expect(picker.getByText("100 selected", { exact: true })).toBeVisible();
  await search.fill("applied stat");
  await picker.getByRole("checkbox", { name: /P0613 · Applied Statistical Computing/ }).check();
  await expect(picker.getByText("101 selected", { exact: true })).toBeVisible();
  await search.fill("P01");
  await picker.getByRole("button", { name: "Remove all matching programmes" }).click();
  await search.fill(targetCode);
  await picker.getByRole("checkbox", { name: new RegExp(targetCode) }).check();
  await search.fill("");
  await picker.getByRole("checkbox", { name: "Show selected programmes only" }).check();
  await expect(picker.locator("[data-programme-option]")).toHaveCount(2);
  // In selected-only view, removing the tick removes the whole row.
  const selectedStatistics = picker.getByRole("checkbox", {
    name: /P0613 · Applied Statistical Computing/,
  });
  await selectedStatistics.click();
  await expect(selectedStatistics).toHaveCount(0);
  await expect(picker.getByText("1 selected", { exact: true })).toBeVisible();
  await expect(picker.getByRole("checkbox", { name: new RegExp(targetCode) })).toBeChecked();
}
