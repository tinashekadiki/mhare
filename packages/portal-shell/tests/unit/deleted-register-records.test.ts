// Author: Tinashe K
import { effectScope, nextTick, ref } from "vue";
import { flushPromises } from "@vue/test-utils";
import { expect, it, vi } from "vitest";
import { useDeletedRegisterRecords } from "../../composables/useDeletedRegisterRecords";

it("loads deleted records only on request and clears results when returning to current records", async () => {
  const scope = effectScope();
  const request = vi.fn().mockResolvedValue([{ id: "deleted-unit" }]);
  try {
    const archive = scope.run(() =>
      useDeletedRegisterRecords("/api/academic/units?deletedOnly=true", request, String),
    )!;
    expect(request).not.toHaveBeenCalled();
    expect(archive.rows.value).toEqual([]);

    archive.status.value = "deleted";
    await flushPromises();
    expect(request).toHaveBeenCalledExactlyOnceWith("/api/academic/units?deletedOnly=true");
    expect(archive.rows.value).toEqual([{ id: "deleted-unit", deleted: true }]);

    request.mockRejectedValueOnce(new Error("Cannot read deleted records"));
    archive.refresh();
    await flushPromises();
    expect(archive.error.value).toContain("Cannot read deleted records");
    expect(archive.loading.value).toBe(false);

    archive.status.value = "current";
    await flushPromises();
    expect(archive.rows.value).toEqual([]);
    expect(archive.error.value).toBe("");
    expect(request).toHaveBeenCalledTimes(2);
  } finally {
    scope.stop();
  }
});

it("ignores results and failures from a superseded archive scope", async () => {
  const scope = effectScope();
  const endpoint = ref("/first");
  const firstResponse = Promise.withResolvers<{ id: string }[]>();
  const secondResponse = Promise.withResolvers<{ id: string }[]>();
  const request = vi
    .fn()
    .mockReturnValueOnce(firstResponse.promise)
    .mockReturnValueOnce(secondResponse.promise);
  try {
    const archive = scope.run(() => useDeletedRegisterRecords(endpoint, request, String))!;
    archive.status.value = "all";
    await nextTick();
    expect(archive.loading.value).toBe(true);

    endpoint.value = "/second";
    await nextTick();
    endpoint.value = "";
    await nextTick();
    firstResponse.resolve([{ id: "stale" }]);
    secondResponse.reject(new Error("Stale error"));
    await flushPromises();

    expect(request).toHaveBeenCalledTimes(2);
    expect(archive.rows.value).toEqual([]);
    expect(archive.error.value).toBe("");
    expect(archive.loading.value).toBe(false);
  } finally {
    scope.stop();
  }
});
