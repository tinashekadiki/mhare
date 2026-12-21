// Author: Tinashe K
import { type VueWrapper } from "@vue/test-utils";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import GradingPage from "../../pages/operations/grading-schemes.vue";
import {
  clickButton,
  operationalContext,
  renderOperationalPage,
} from "../../../../tests/unit/support/operational-page";

let wrapper: VueWrapper;
let context: ReturnType<typeof operationalContext>;
beforeEach(async () => {
  context = operationalContext();
  vi.stubGlobal("useCompactRegisterAction", () => ({ bindWorkflow: vi.fn() }));
  vi.stubGlobal("useRoute", () => ({ query: {} }));
  context.request.mockResolvedValueOnce({
    items: [{ id: "scheme-2", code: "S", schemeVersion: 2, name: "Science", status: "APPROVED" }],
    totalElements: 1,
  });
  wrapper = await renderOperationalPage(GradingPage);
});
afterEach(() => {
  wrapper?.unmount();
  vi.unstubAllGlobals();
});
it("loads grade bands only when opened and retries a failed query for the same scheme", async () => {
  expect(context.request).toHaveBeenCalledTimes(1);
  context.request.mockRejectedValueOnce(new Error("Bands unavailable")).mockResolvedValueOnce({
    items: [
      { id: "hd", grade: "HD", minimumMark: 80, maximumMark: 100, remark: "High distinction" },
    ],
    totalElements: 1,
  });
  await clickButton(wrapper, "View grade bands");
  expect(wrapper.get('[role="alert"]').text()).toContain("Bands unavailable");
  await clickButton(wrapper, "Retry");
  const [, initial, retry] = context.request.mock.calls;
  expect(initial).toEqual(retry);
  expect(initial![0]).toContain(
    "/api/results/registers/gradingBands?page=0&size=25&sort=sortOrder&direction=asc&parentId=scheme-2",
  );
  expect(wrapper.text()).toContain("80–100");
  expect(wrapper.text()).toContain("High distinction");
  expect(wrapper.find('[role="alert"]').exists()).toBe(false);
  await clickButton(wrapper, "Hide grade bands");
  expect(wrapper.text()).not.toContain("High distinction");
});
it("displays an empty result after searching bands with the original scope", async () => {
  context.request.mockResolvedValue({ items: [], totalElements: 0 });
  await clickButton(wrapper, "View grade bands");
  await wrapper.get('input[aria-label="Search grade bands"]').setValue("Distinction");
  await vi.waitFor(() =>
    expect(context.request).toHaveBeenLastCalledWith(
      expect.stringContaining("search=Distinction&parentId=scheme-2"),
    ),
  );
  expect(wrapper.text()).toContain("No matching grade bands.");
});
