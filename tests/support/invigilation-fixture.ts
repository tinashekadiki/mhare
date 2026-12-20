// Author: Tinashe K
export function invigilationFixture(path: string, operations: any[]) {
  const url = new URL(path, "http://localhost");
  const params = Object.fromEntries(url.searchParams);
  const session = operations.find(
    (item) => item.attendanceSession?.id === params.parentId,
  )?.attendanceSession;
  const key = url.pathname.split("/").pop();
  if (key === "attendance" || key === "candidates")
    return { items: session.attendanceRecords, totalElements: session.attendanceRecords.length };
  if (key === "incidents")
    return { items: session.incidents, totalElements: session.incidents.length };
  const items = operations.filter(
    (r) =>
      (!params.status || (r.attendanceSession?.status ?? "NOT_OPENED") === params.status) &&
      (!params.search ||
        [r.runNumber, r.venueCode, r.venueName, r.moduleCode, r.moduleName]
          .join(" ")
          .toLowerCase()
          .includes(params.search.toLowerCase())),
  );
  return { items, totalElements: items.length, metrics: { total: operations.length } };
}
