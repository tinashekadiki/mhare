// Author: Tinashe K
import { flushPromises } from "@vue/test-utils";
import { afterEach, expect, it, vi } from "vitest";
import {
  clickButton,
  operationalContext,
  renderOperationalPage,
  setField,
} from "../../../../tests/unit/support/operational-page";
import Defaults from "../../pages/operations/admissions-defaults.vue";

const endpoint = "/api/admissions/defaults/application-number";
const defaults = { prefix: "A", sequenceDigits: 5, version: 3 };
afterEach(() => vi.unstubAllGlobals());

it("previews and saves a versioned numbering rule for future applications", async () => {
  const context = operationalContext();
  context.request
    .mockResolvedValueOnce(defaults)
    .mockResolvedValueOnce({ prefix: "UZ", sequenceDigits: 4, version: 4 });
  const page = await renderOperationalPage(Defaults);
  expect(context.request).toHaveBeenCalledWith(endpoint);
  expect(page.text()).toContain("A2700001");
  await setField(page, "Prefix", "uz");
  await setField(page, "Minimum sequence digits", "4");
  expect(page.text()).toContain("UZ270001");
  await page.get("form").trigger("submit");
  await flushPromises();
  expect(context.request).toHaveBeenLastCalledWith(endpoint, {
    method: "PUT",
    body: { prefix: "UZ", sequenceDigits: 4, version: 3 },
  });
  expect(context.notify).toHaveBeenCalledOnce();
  expect(page.get("form button").attributes("disabled")).toBeDefined();
});

it("rejects invalid formats and preserves changes on a version conflict", async () => {
  const context = operationalContext();
  context.request
    .mockRejectedValueOnce(new Error("Unavailable"))
    .mockResolvedValueOnce(defaults)
    .mockRejectedValueOnce(new Error("Refresh before retrying."));
  const page = await renderOperationalPage(Defaults);
  expect(page.text()).toContain("Unavailable");
  await clickButton(page, "Refresh");
  await setField(page, "Prefix", "A1");
  expect(page.get("form button").attributes("disabled")).toBeDefined();
  await setField(page, "Prefix", "B");
  for (const digits of ["0", "13", "2.5"]) {
    await setField(page, "Minimum sequence digits", digits);
    await page.get("form").trigger("submit");
    expect(context.request).toHaveBeenCalledTimes(2);
  }
  await setField(page, "Minimum sequence digits", "1");
  await page.get("form").trigger("submit");
  await flushPromises();
  expect(context.showError).toHaveBeenCalledWith(
    "Defaults could not be saved",
    "Refresh before retrying.",
  );
  expect(page.text()).toContain("B271");
});
