// Author: Tinashe K
import { flushPromises } from "@vue/test-utils";
import { ref } from "vue";
import { beforeEach, afterEach, vi, it, expect } from "vitest";
import {
  useCampusRegister,
  firstCampusOption,
} from "@emhare/portal-shell/composables/useCampusRegister";
import {
  useAssessmentRegister,
  useAssessmentEvidence,
} from "@emhare/portal-shell/composables/useAssessmentRegister";

const request = vi.fn();
const errorMessage = vi.fn(() => "Unavailable");
const api = { request, errorMessage };
const route = { query: {} as Record<string, string> };
const page = { items: [{ id: "visible" }], totalElements: 83, metrics: { active: 73 } };
beforeEach(() => {
  request.mockReset().mockResolvedValue(page);
  vi.stubGlobal("useRoute", () => route);
  route.query = {};
});
afterEach(() => vi.unstubAllGlobals());
function workspace() {
  const tab = ref("rooms");
  const rows = ref({ rooms: [], halls: [] });
  const register = useCampusRegister(
    api,
    "/api/accommodation/setup",
    rows,
    tab,
    { rooms: "rooms", halls: "halls" },
    () => ({ academicPeriodId: "period", ignored: null, empty: "" }),
    { room: "rooms" },
  );
  return { rows, tab, register };
}
it("loads an exact compact record and sends filters to subsequent database pages", async () => {
  route.query = { recordKind: "room", recordId: "123" };
  const { register, rows } = workspace();
  request
    .mockResolvedValueOnce(page)
    .mockResolvedValueOnce({ rooms: { active: 71 } })
    .mockResolvedValueOnce({ items: [{ id: "123" }] });
  await register.load();
  expect(rows.value.rooms).toEqual(page.items);
  expect(register.current("rooms")).toEqual([{ id: "123" }]);
  expect(register.current("halls")).toEqual([]);
  expect(register.count("rooms", "active")).toBe(71);
  expect(register.count("rooms")).toBe(83);
  expect(register.count("halls")).toBe(0);
  await register.loadPage(2, 25, {
    search: "z",
    "filter.code": "area",
    direction: "desc",
    sort: "code",
  });
  expect(request).toHaveBeenCalledWith(
    "/api/accommodation/setup/registers/rooms?page=2&size=25&academicPeriodId=period&search=z&filter.code=area&direction=desc&sort=code",
  );
  await firstCampusOption(api, "/api/accommodation/setup/lookups/rooms");
  expect(request).toHaveBeenLastCalledWith("/api/accommodation/setup/lookups/rooms?page=0&size=1");
});
it("ignores both delayed successes and delayed errors on a tab change", async () => {
  const { register, tab } = workspace();
  for (const failed of [true, false]) {
    const slow = Promise.withResolvers<typeof page>();
    request.mockReturnValueOnce(slow.promise);
    const first = register.load(false);
    tab.value = failed ? "halls" : "rooms";
    await flushPromises();
    if (failed) slow.reject(new Error("stale"));
    else slow.resolve({ ...page, totalElements: 1 });
    await first;
    expect(register.error.value).toBe("");
    expect(register.loading.value).toBe(false);
    expect(register.count(tab.value)).toBe(83);
  }
  request.mockRejectedValueOnce(new Error("tab"));
  await register.load(false);
  expect(register.error.value).toBe("Unavailable");
  request.mockRejectedValueOnce(new Error("full refresh"));
  await expect(register.load()).rejects.toThrow("full refresh");
});
it("resets empty pages after a deletion and looks up a linked grading scheme by id", async () => {
  const rows = ref<{ id: string }[]>([]);
  route.query = { recordKind: "grading-schemes", recordId: "linked" };
  const queue = useAssessmentRegister(
    api,
    "/api/results/registers/grading",
    rows,
    "code",
    undefined,
    "grading-schemes",
  );
  request
    .mockResolvedValueOnce({ items: [], totalElements: 0 })
    .mockResolvedValueOnce({ items: [] })
    .mockResolvedValueOnce(page)
    .mockResolvedValueOnce({ items: [{ id: "linked" }] });
  await queue.load({ ...queue.query.value, page: 3 });
  expect(queue.query.value.page).toBe(0);
  expect(queue.total.value).toBe(83);
  expect(queue.count("active")).toBe(73);
  expect(queue.count("missing")).toBe(0);
  expect(queue.records()).toEqual([{ id: "linked" }]);
  route.query = {};
  await queue.load();
  expect(queue.records()).toEqual(page.items);
  request.mockRejectedValueOnce(new Error("denied"));
  await expect(queue.load()).rejects.toThrow("denied");
  expect(rows.value).toEqual([]);
});
it("drops stale register and evidence requests", async () => {
  const rows = ref([]);
  const queue = useAssessmentRegister(api, "/api/results/registers/batches", rows, "createdAt");
  const failed = vi.fn();
  const evidence = useAssessmentEvidence(api, "/api/results/registers/batchResults", failed);
  for (const failure of [true, false]) {
    const slow = Promise.withResolvers<typeof page>();
    request.mockReturnValueOnce(slow.promise).mockReturnValueOnce(slow.promise);
    const pending = Promise.all([queue.load(), evidence.toggle("old")]);
    await Promise.all([queue.load(), evidence.toggle("new")]);
    if (failure) slow.reject(new Error("stale"));
    else slow.resolve({ ...page, totalElements: 2 });
    await pending;
    expect(queue.total.value).toBe(83);
    expect(evidence.visibleId.value).toBe("new");
    expect(failed).not.toHaveBeenCalled();
    await evidence.loadPage(1, 50, { sort: "grade" });
    expect(request).toHaveBeenLastCalledWith(
      "/api/results/registers/batchResults?page=1&size=50&sort=grade&parentId=new",
    );
    await evidence.toggle("new");
    expect(evidence.visibleId.value).toBe("");
  }
  request.mockRejectedValueOnce(new Error("denied"));
  await evidence.toggle("new");
  expect(failed).toHaveBeenCalled();
});

it("supports paging a register that has no additional aggregate metrics", async () => {
  const rows = ref([]);
  request.mockResolvedValueOnce({ items: [], totalElements: 0 });
  const queue = useAssessmentRegister(api, "/api/results/registers/grading", rows, "code");
  await queue.load();
  expect(queue.count("active")).toBe(0);
});
it("opens a task in a valid register tab", () => {
  route.query = { tab: "halls" };
  expect(workspace().tab.value).toBe("halls");
  route.query = { tab: "unavailable" };
  expect(workspace().tab.value).toBe("rooms");
});
