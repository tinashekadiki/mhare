// Author: Tinashe K
import { flushPromises, mount } from "@vue/test-utils";
import { onMounted, ref } from "vue";
import { it, expect, vi, beforeEach } from "vitest";
import FurtherStudies from "../../components/self-service/admissions/EmhareFurtherStudies.vue";
const request = vi.fn();
const navigate = vi.fn();
beforeEach(() => {
  vi.clearAllMocks();
  vi.stubGlobal("onMounted", onMounted);
  vi.stubGlobal("ref", ref);
  vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: () => "Registry unavailable" }));
  vi.stubGlobal("navigateTo", navigate);
});
const stubs = {
  UContainer: { template: "<div><slot/></div>" },
  UAlert: { props: ["title"], template: "<p>{{ title }}</p>" },
  UButton: { template: "<button/>" },
  USkeleton: true,
  EmhareApplications: { template: "<main>History</main>" },
  EmhareApplicationStart: { template: "<main>Start</main>" },
  EmhareApplicationWorkspace: { template: "<main>Workspace</main>" },
};
it.each([
  ["home", false, "History"],
  ["application", true, "Workspace"],
  ["start", true, "Start"],
  ["start", false, ""],
] as const)("routes %s eligible %s", async (view, eligible, label) => {
  request.mockResolvedValueOnce({ eligible });
  const page = mount(FurtherStudies, { props: { view }, global: { stubs } });
  await flushPromises();
  expect(page.text()).toBe(label);
  expect(navigate).toHaveBeenCalledTimes(label ? 0 : 1);
  expect(request).toHaveBeenCalledWith("/api/student-records/me/further-study");
});
it("keeps a failed eligibility check closed and supports retry", async () => {
  request.mockRejectedValueOnce(new Error()).mockResolvedValueOnce({ eligible: true });
  const page = mount(FurtherStudies, { props: { view: "start" }, global: { stubs } });
  await flushPromises();
  expect(page.text()).toContain("Registry unavailable");
  await page.get("button").trigger("click");
  await flushPromises();
  expect(page.text()).toBe("Start");
});
