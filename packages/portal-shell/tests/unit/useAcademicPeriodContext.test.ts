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
  vi.stubGlobal("useState", () => ref(overview.value.academicPeriods[0]));
  vi.stubGlobal("useEmhareApi", () => ({
    request: vi.fn().mockResolvedValue({ items: overview.value.academicPeriods }),
  }));
});

describe("useAcademicPeriodContext", () => {
  it("matches business records by their explicit academic period code", () => {
    const context = useAcademicPeriodContext();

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

  it("matches academic period records by their own identity", () => {
    const context = useAcademicPeriodContext();

    expect(context.matchesAcademicPeriod({ id: "period-1", code: "2027-S1" })).toBe(true);
    expect(context.matchesAcademicPeriod({ id: "period-2", code: "2027-S2" })).toBe(false);
  });
});
it("resolves a stale cookie to the recommended period without downloading the calendar", async () => {
  const request = vi
    .fn()
    .mockResolvedValueOnce({ items: [] })
    .mockResolvedValueOnce({ items: overview.value.academicPeriods });
  vi.stubGlobal("useEmhareApi", () => ({ request }));
  selectedAcademicPeriodId.value = "old";
  const context = useAcademicPeriodContext();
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
