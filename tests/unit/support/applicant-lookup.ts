// Author: Tinashe K
export function applicantLookup(
  resource?: string,
  params?: { level?: string; excludeIds?: string },
) {
  const advanced = params?.level === "A_LEVEL";
  if (resource === "countries") return [{ value: "zw", label: "Zimbabwe" }];
  if (resource?.endsWith("/examBodies")) return [{ value: "zimsec", label: "ZIMSEC" }];
  if (resource?.endsWith("/grades"))
    return (advanced ? ["A", "B", "C", "D", "E", "U"] : ["A", "B", "C", "D", "F"]).map((value) => ({
      value,
      label: value,
    }));
  if (resource?.endsWith("/subjects"))
    return (
      advanced
        ? [{ value: "physics", label: "Physics" }]
        : [{ value: "maths", label: "Mathematics" }]
    ).filter((row) => !params?.excludeIds?.split(",").includes(row.value));
  return [];
}
