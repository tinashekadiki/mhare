// Author: Tinashe K
import { vi } from "vitest";
import { financeRegisterPage } from "./finance-register";

export function campusFixtures(request: ReturnType<typeof vi.fn>) {
  vi.stubGlobal("useRoute", () => ({ query: {} }));
  const fixture = request.getMockImplementation() as (path: string, options?: any) => Promise<any>;
  request.mockImplementation(async (path: string, options?: any) => {
    const url = new URL(path, "http://localhost");
    const params = Object.fromEntries(url.searchParams);
    const base = url.pathname.split(/\/(lookups|registers)\//)[0]!;
    const name = url.pathname.split("/").pop()!;
    if (path.startsWith("/api/finance/registers/"))
      return financeRegisterPage(
        path,
        await fixture("/api/finance/" + (name === "catalogues" ? "fee-catalogues" : "collections")),
      );
    if (
      !/^\/api\/(dining|accommodation|exams)\/(operations|setup)\/(lookups|registers)\//.test(path)
    )
      return fixture(path, options);
    const data = await fixture(base);
    if (base === "/api/accommodation/operations") {
      const periods = (
        await fixture("/api/accommodation/setup").catch(() => ({ applicationPeriods: [] }))
      ).applicationPeriods;
      if (params.academicPeriodId && periods.length) {
        for (const key of ["applications", "rates", "waitlistEntries"])
          data[key] = (data[key] ?? []).filter((item: any) =>
            periods.some(
              (period: any) =>
                period.academicPeriodId === params.academicPeriodId &&
                period.id === item.applicationPeriodId,
            ),
          );
        data.allocations = data.allocations.filter((row: any) =>
          data.applications.some((a: any) => a.id === row.applicationId),
        );
        data.allocationEvents = (data.allocationEvents ?? []).filter((row: any) =>
          data.allocations.some((a: any) => a.id === row.allocationId),
        );
      }
      data.applications = data.applications.map((item: any) => ({
        ...periods.find((period: any) => period.id === item.applicationPeriodId),
        ...item,
      }));
      if (params.studentId)
        data.allocations = data.allocations.filter((row: any) =>
          data.applications.some(
            (a: any) => a.id === row.applicationId && a.studentId === params.studentId,
          ),
        );
    }
    if (base === "/api/dining/operations") {
      data.assignments = data.assignments.filter(
        (row: any) => !params.academicPeriodId || row.academicPeriodId === params.academicPeriodId,
      );
      data.sessions = data.sessions.filter(
        (row: any) =>
          !params.startDate ||
          (row.serviceDate >= params.startDate && row.serviceDate <= params.endDate!),
      );
      data.dietaryRequirements = data.dietaryRequirements.filter((row: any) =>
        data.assignments.some((a: any) => a.studentId === row.studentId),
      );
      data.attendanceEvents = data.attendanceEvents.filter((row: any) =>
        data.sessions.some((s: any) => s.id === row.sessionId),
      );
      data.workflowEvents = data.workflowEvents.filter((row: any) =>
        [...data.sessions, ...data.assignments].some((s: any) => s.id === row.aggregateId),
      );
      data.attendanceStatistics = data.attendanceStatistics.filter(
        (r: any) => r.dimension === "ACADEMIC_PERIOD" && r.groupCode === params.academicPeriodCode,
      );
    }
    if (base === "/api/exams/setup") {
      data.slots = data.sessions.find((s: any) => s.id === params.parentId)?.slots ?? [];
      data.availability =
        data.venues.find((v: any) => v.id === params.parentId)?.availability ?? [];
    }
    for (const key of Object.keys(data))
      if (Array.isArray(data[key]))
        data[key] = data[key].filter(
          (r: any) =>
            !params.academicPeriodId ||
            !r.academicPeriodId ||
            r.academicPeriodId === params.academicPeriodId,
        );
    if (name === "summary")
      return Object.fromEntries(
        Object.keys(data).map((key) => {
          const metrics: Record<string, number> = { total: data[key].length };
          for (const r of data[key]) {
            const status = r.status?.toLowerCase() ?? (r.active ? "active" : "inactive");
            metrics[status] = (metrics[status] ?? 0) + 1;
            metrics.totalCapacity =
              (metrics.totalCapacity ?? 0) + (r.active ? (r.capacity ?? 0) : 0);
            metrics.availableCapacity =
              (metrics.availableCapacity ?? 0) +
              (r.active && r.conditionStatus === "AVAILABLE" ? r.capacity : 0);
            metrics.capacity = (metrics.capacity ?? 0) + (r.examinationCapacity ?? 0);
            if (
              r.outcome === "ADMITTED" &&
              !r.reversed &&
              r.capturedAt.slice(0, 10) === new Date().toISOString().slice(0, 10)
            )
              metrics.today = (metrics.today ?? 0) + 1;
          }
          return [key, metrics];
        }),
      );
    let items = (data[name] ?? []).filter(
      (r: any) =>
        (!params.id || params.id === r.id) &&
        (!params.status || r.status === params.status) &&
        (!params.studentId || !r.studentId || r.studentId === params.studentId),
    );
    if (path.includes("/lookups/"))
      items = items.filter(
        (r: any) =>
          r.active !== false &&
          r.conditionStatus !== "MAINTENANCE" &&
          (name !== "sessions" || r.status === "OPEN") &&
          (name !== "applicationPeriods" || r.status !== "CLOSED") &&
          (name !== "applications" || ["ELIGIBLE", "WAITLISTED"].includes(r.status)) &&
          (name !== "rates" || (r.status === "ACTIVE" && r.ratingStatus === "RATED")) &&
          (name !== "allocations" || ["ALLOCATED", "CHECKED_IN"].includes(r.status)),
      );
    return { items: items.slice(0, Number(params.size ?? 25)), totalElements: items.length };
  });
}
