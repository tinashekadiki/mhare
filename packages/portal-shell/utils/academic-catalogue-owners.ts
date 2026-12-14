// Author: Tinashe K
import type { AcademicSetupOverview } from "../types/academic";

export function catalogueOwnerOptions(
  overview: Pick<AcademicSetupOverview, "academicUnits" | "academicUnitTypes"> | null,
) {
  if (!overview) return [];
  const activeLeafTypeIds = new Set(
    overview.academicUnitTypes
      .filter((type) => type.status === "ACTIVE" && type.leafAllowed)
      .map((type) => type.id),
  );
  const parentIds = new Set(overview.academicUnits.map((unit) => unit.parentId));
  return overview.academicUnits
    .filter(
      (unit) =>
        unit.status === "ACTIVE" &&
        activeLeafTypeIds.has(unit.academicUnitTypeId) &&
        !parentIds.has(unit.id),
    )
    .map((unit) => ({ label: `${unit.code} · ${unit.name}`, value: unit.id }));
}
