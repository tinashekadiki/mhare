// Author: Tinashe K

import { beforeEach, describe, expect, it, vi } from "vitest";
import { computed, ref } from "vue";
import { useAcademicPeriodContext } from "../../composables/useAcademicPeriodContext";

const selectedAcademicPeriodId = ref<string | null>("period-1");
const overview = ref({
  academicPeriods: [
    {
      id: "period-1",
      code: "2027-S1",
      academicYearId: "year-2027",
    },
  ],
  intakes: [],
});

beforeEach(() => {
  selectedAcademicPeriodId.value = "period-1";
  vi.stubGlobal("computed", computed);
  vi.stubGlobal("useCookie", () => selectedAcademicPeriodId);
  vi.stubGlobal("useEmhareApi", () => ({
    request: vi.fn().mockResolvedValue({ items: overview.value.academicPeriods }),
  }));
});

describe("useAcademicPeriodContext", () => {
  it("keeps the period local to the page even with an old global cookie", async () => {
    const context = useAcademicPeriodContext();
    expect(context.selectedAcademicPeriodId.value).toBeNull();
    await context.ensureAcademicPeriods();
    expect(context.selectedAcademicPeriodId.value).toBe("period-1");
    expect(useAcademicPeriodContext().selectedAcademicPeriodId.value).toBeNull();
    context.selectAcademicPeriod(null);
    await context.ensureAcademicPeriods();
    expect(context.selectedAcademicPeriodId.value).toBeNull();
    expect(context.selectedAcademicPeriod.value).toBeNull();
  });
  it("matches business records by their explicit academic period code", async () => {
    const context = useAcademicPeriodContext();
    await context.ensureAcademicPeriods();

    expect(
      context.matchesAcademicPeriod({
        id: "result-batch-1",
        academicPeriodCode: "2027-S1",
      }),
    ).toBe(true);
    expect(
      context.matchesAcademicPeriod({
        id: "result-batch-2",
        academicPeriodCode: "2027-S2",
      }),
    ).toBe(false);
  });

  it("matches academic period records by their own identity", async () => {
    const context = useAcademicPeriodContext();
    await context.ensureAcademicPeriods();

    expect(context.matchesAcademicPeriod({ id: "period-1", code: "2027-S1" })).toBe(true);
    expect(context.matchesAcademicPeriod({ id: "period-2", code: "2027-S2" })).toBe(false);
  });
});
it("resolves a stale page selection to the recommended period without downloading the calendar", async () => {
  const request = vi
    .fn()
    .mockResolvedValueOnce({ items: [] })
    .mockResolvedValueOnce({ items: overview.value.academicPeriods });
  vi.stubGlobal("useEmhareApi", () => ({ request }));
  const context = useAcademicPeriodContext();
  context.selectedAcademicPeriodId.value = "old";
  await context.ensureAcademicPeriods();
  expect(request).toHaveBeenCalledWith(
    "/api/academic/registers/academicPeriods?page=0&size=1&id=old",
  );
  expect(request).toHaveBeenLastCalledWith(
    "/api/academic/registers/academicPeriods?page=0&size=1&recommended=true",
  );
  expect(context.selectedAcademicYearId.value).toBe("year-2027");
  await context.ensureAcademicPeriods();
  expect(request).toHaveBeenCalledTimes(2);
  expect(context.matchesAcademicPeriod({ academicPeriodId: "period-1" })).toBe(true);
  expect(context.matchesAcademicPeriod({ code: "2027-S1" })).toBe(true);
  expect(context.matchesAcademicPeriod({})).toBe(false);
});
it("handles a missing calendar and ignores a late response after switching periods", async () => {
  const late = Promise.withResolvers<any>();
  const request = vi
    .fn()
    .mockResolvedValueOnce({ items: [] })
    .mockReturnValueOnce(late.promise)
    .mockResolvedValueOnce({ items: [{ id: "current", code: "now" }] })
    .mockRejectedValueOnce(Error("offline"));
  vi.stubGlobal("useEmhareApi", () => ({ request }));
  selectedAcademicPeriodId.value = null;
  const context = useAcademicPeriodContext();
  await context.ensureAcademicPeriods();
  expect(context.selectedAcademicPeriodCode.value).toBeNull();
  expect(context.selectedAcademicYearId.value).toBeNull();
  expect(context.matchesAcademicPeriod({})).toBe(true);
  const old = context.ensureAcademicPeriods();
  context.selectAcademicPeriod("current");
  late.resolve({ items: [{ id: "stale" }] });
  await old;
  expect(context.selectedAcademicPeriodCode.value).toBe("now");
  context.selectAcademicPeriod("unknown");
  expect(context.matchesAcademicPeriod({ code: "now" })).toBe(false);
});

it("lets staff pick and clear the page's period without affecting the next page", async () => {
  const { mount, flushPromises } = await import("@vue/test-utils");
  const Filter = (await import("../../components/domain/academic/EmhareAcademicPeriodFilter.vue"))
    .default;
  const context = useAcademicPeriodContext();
  const wrapper = mount(Filter, {
    props: { context },
    global: { stubs: { EmhareRemoteSelect: true, UButton: { template: "<button/>" } } },
  });
  wrapper.getComponent({ name: "EmhareRemoteSelect" }).vm.$emit("update:modelValue", "period-1");
  await flushPromises();
  expect(context.selectedAcademicPeriodCode.value).toBe("2027-S1");
  await wrapper.get('[aria-label="Clear academic period"]').trigger("click");
  expect(context.selectedAcademicPeriodId.value).toBeNull();
  expect(useAcademicPeriodContext().selectedAcademicPeriodId.value).toBeNull();
  wrapper.unmount();
});
