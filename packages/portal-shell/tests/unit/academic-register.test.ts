// Author: Tinashe K
import { describe, expect, it, vi } from "vitest";
import { effectScope, nextTick, ref } from "vue";
import { flushPromises } from "@vue/test-utils";
import { useServerRegister } from "../../composables/useServerRegister";
import { requestRegisterPage } from "../../utils/register-page";
vi.mock("../../utils/register-page", () => ({ requestRegisterPage: vi.fn() }));
const request = vi.mocked(requestRegisterPage);
describe("Academic register", () => {
  it("sends page, search and column criteria to the gateway and resets when scope changes", async () => {
    const scope = effectScope();
    vi.stubGlobal("useEmhareApi", () => ({ errorMessage: String }));
    const owner = ref("a");
    const search = ref("");
    const register = scope.run(() =>
      useServerRegister("modules", () => ({ ownerId: owner.value }), search),
    )!;
    request.mockResolvedValue({ items: [{ id: "one" }], totalElements: 250 });
    await register.refresh();
    expect(register.table.totalRecords).toBe(250);
    expect(register.items).toHaveLength(1);
    register.table["onUpdate:pageSize"](50);
    register.table["onUpdate:page"](3);
    await flushPromises();
    expect(request).toHaveBeenLastCalledWith(
      expect.anything(),
      "modules",
      expect.objectContaining({ page: 2, size: 50, ownerId: "a" }),
      false,
      expect.any(AbortSignal),
    );
    register.table["onUpdate:columnsQuery"]({
      sort: [{ key: "name", direction: "desc" }],
      filters: [{ key: "code", value: "ABC" }],
    });
    await flushPromises();
    expect(request).toHaveBeenLastCalledWith(
      expect.anything(),
      "modules",
      expect.objectContaining({ page: 0, sort: "name", direction: "desc", "filter.code": "ABC" }),
      false,
      expect.any(AbortSignal),
    );
    vi.useFakeTimers();
    search.value = "Math";
    await nextTick();
    await vi.advanceTimersByTimeAsync(300);
    expect(request).toHaveBeenLastCalledWith(
      expect.anything(),
      "modules",
      expect.objectContaining({ search: "Math" }),
      false,
      expect.any(AbortSignal),
    );
    vi.useRealTimers();
    owner.value = "b";
    await flushPromises();
    expect(request).toHaveBeenLastCalledWith(
      expect.anything(),
      "modules",
      expect.objectContaining({ page: 0, ownerId: "b" }),
      false,
      expect.any(AbortSignal),
    );
    scope.stop();
  });
});

describe("Academic register edge cases", () => {
  it("fetches an action target outside the current page without replacing that page", async () => {
    vi.stubGlobal("useEmhareApi", () => ({ errorMessage: String }));
    const scope = effectScope();
    const register = scope.run(() => useServerRegister("academicUnits"))!;
    request
      .mockReset()
      .mockResolvedValueOnce({ items: [{ id: "other" }], totalElements: 200 })
      .mockResolvedValueOnce({ items: [{ id: "wanted" }], totalElements: 1 });
    await register.refresh();
    const query = new URLSearchParams("recordKind=academic-units&recordId=wanted");
    await register.prepareAction(query, "modules");
    expect(await register.find(null)).toBeUndefined();
    expect(await register.find("other")).toEqual({ id: "other" });
    await register.prepareAction(query, "academic-units");
    expect(request).toHaveBeenCalledTimes(2);
    expect(request).toHaveBeenLastCalledWith(expect.anything(), "academicUnits", {
      size: 1,
      id: "wanted",
    });
    expect(register.items).toEqual([{ id: "other" }]);
    expect(register.actionItems).toContainEqual({ id: "wanted" });
    expect(register.total).toBe(200);
    scope.stop();
  });
  it("resets to the last valid page if a deletion empties a page", async () => {
    vi.stubGlobal("useEmhareApi", () => ({ errorMessage: String }));
    const scope = effectScope();
    const register = scope.run(() => useServerRegister("modules"))!;
    request
      .mockReset()
      .mockResolvedValueOnce({ items: [{ id: "first" }], totalElements: 26 })
      .mockResolvedValueOnce({ items: [], totalElements: 25 })
      .mockResolvedValueOnce({ items: [{ id: "first" }], totalElements: 25 });
    await register.refresh();
    register.table["onUpdate:page"](2);
    await flushPromises();
    expect(register.table.page).toBe(1);
    expect(register.items[0]!.id).toBe("first");
    expect(request).toHaveBeenCalledTimes(3);
    scope.stop();
  });
  it("discards an obsolete result when a parent is cleared, then allows retry", async () => {
    vi.stubGlobal("useEmhareApi", () => ({ errorMessage: String }));
    const scope = effectScope();
    const parentId = ref("parent");
    const register = scope.run(() =>
      useServerRegister("academicUnits", () =>
        parentId.value ? { parentId: parentId.value } : null,
      ),
    )!;
    let resolve!: (page: { items: unknown[]; totalElements: number }) => void;
    request.mockReset().mockReturnValueOnce(
      new Promise((done) => {
        resolve = done;
      }),
    );
    const first = register.refresh();
    parentId.value = "";
    await nextTick();
    expect(request.mock.calls[0]![4]?.aborted).toBe(true);
    resolve({ items: [{ id: "stale" }], totalElements: 1 });
    await first;
    expect(register.items).toEqual([]);
    expect(register.loading).toBe(false);
    request.mockRejectedValueOnce("Unavailable");
    parentId.value = "new-parent";
    await flushPromises();
    expect(register.error).toBe("Unavailable");
    request.mockResolvedValueOnce({ items: [{ id: "current" }], totalElements: 1 });
    await register.refresh();
    expect(register.error).toBe("");
    expect(register.items[0]?.id).toBe("current");
    scope.stop();
  });
});
