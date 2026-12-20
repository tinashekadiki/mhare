// Author: Tinashe K
export function academicPageFixture(overview: any, resource: string, params: Record<string, any>) {
  const size = Number(params.size ?? 25);
  const offset = Number(params.page ?? 0) * size;
  const source = overview?.[resource] ?? [];
  const allRows = source.filter((row: any) => {
    if (
      params.versionTab &&
      ({ APPROVED: "active", DRAFT: "draft", RETIRED: "inactive" } as Record<string, string>)[
        row.status
      ] !== params.versionTab
    )
      return false;
    if (params.programmeId && row.programmeId && row.programmeId !== params.programmeId)
      return false;
    if (params.code && row.code !== params.code) return false;
    if (
      Object.keys(params)
        .filter((key) => key.startsWith("filter."))
        .some(
          (key) =>
            !String(row[key.slice(7)] ?? "")
              .toLowerCase()
              .includes(params[key].toLowerCase()),
        )
    )
      return false;

    if (params.codes && !params.codes.split(",").includes(row.code)) return false;
    if (params.ownerId && row.owningAcademicUnitId !== params.ownerId) return false;
    if (
      params.eligibleOwner &&
      (row.status !== "ACTIVE" ||
        !overview.academicUnitTypes?.some(
          (type: any) =>
            type.id === row.academicUnitTypeId && type.leafAllowed && type.status === "ACTIVE",
        ) ||
        source.some((child: any) => child.parentId === row.id))
    )
      return false;
    if (
      params.eligibleParent &&
      (row.status !== "ACTIVE" ||
        !overview.academicUnitTypes?.some(
          (type: any) =>
            type.id === row.academicUnitTypeId && type.levelOrder === Number(params.levelOrder) - 1,
        ) ||
        [...(overview.programmes ?? []), ...(overview.modules ?? [])].some(
          (item: any) => item.owningAcademicUnitId === row.id,
        ))
    )
      return false;
    if (
      params.availableForVersionId &&
      overview.curriculumModules?.some((item: any) => item.moduleId === row.id)
    )
      return false;
    if (
      params.programmeLevelIds &&
      !params.programmeLevelIds.split(",").includes(row.programmeLevelId)
    )
      return false;
    if (params.ids && !params.ids.split(",").includes(row.id)) return false;
    if (
      params.excludeId === row.id ||
      (params.excludeStatus && params.excludeStatus === row.status)
    )
      return false;
    if (!params.eligibleParent && params.levelOrder && Number(params.levelOrder) !== row.levelOrder)
      return false;
    return [
      "id",
      "status",
      "parentId",
      "academicPeriodTypeId",
      "academicUnitTypeId",
      "academicYearId",
      "programmeLevelId",
      "leafAllowed",
    ].every((key) => !params[key] || String(row[key]) === String(params[key]));
  });
  const enhanced =
    resource === "academicUnits"
      ? allRows.map((row: any) => {
          const type = overview.academicUnitTypes?.find(
            (type: any) => type.id === row.academicUnitTypeId,
          );
          const child = overview.academicUnitTypes?.find(
            (level: any) => level.levelOrder === type?.levelOrder + 1 && level.status === "ACTIVE",
          );
          const hasChildren = source.some((unit: any) => unit.parentId === row.id);
          const active = row.status === "ACTIVE";
          return {
            ...row,
            ...(params.deleted === "true" ? { deleted: true } : {}),
            parentName: source.find((item: any) => item.id === row.parentId)?.name,
            levelOrder: type?.levelOrder,
            childTypeName: child?.name,
            childTypeId: child?.id,
            hasChildren,
            eligibleOwner: active && type?.status === "ACTIVE" && type?.leafAllowed && !hasChildren,
            eligibleParent:
              active &&
              child &&
              ![...(overview.programmes ?? []), ...(overview.modules ?? [])].some(
                (item: any) => item.owningAcademicUnitId === row.id,
              ),
          };
        })
      : allRows;
  const matches = enhanced.filter(
    (row: any) =>
      !params.search ||
      Object.values(row).join(" ").toLowerCase().includes(params.search.toLowerCase()),
  );
  if (params.sort)
    matches.sort(
      (a: any, b: any) =>
        String(a[params.sort]).localeCompare(String(b[params.sort]), "en", { numeric: true }) *
        (params.direction === "desc" ? -1 : 1),
    );
  return {
    items: matches.slice(offset, offset + size),
    totalElements: matches.length,
    totalAllocations: allRows.length,
    totalCredits: allRows.reduce((sum: number, row: any) => sum + Number(row.creditValue ?? 0), 0),
  };
}
