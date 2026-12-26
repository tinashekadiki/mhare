// Author: Tinashe K
export function applicantLookup(
  resource?: string,
  params?: { level?: string; excludeIds?: string },
) {
  const advanced = params?.level === "A_LEVEL";
  if (resource?.endsWith("/DISABILITY_STATUSES")) return [{ value: "DECLARED", label: "Declared" }];
  if (resource?.endsWith("/NEXT_OF_KIN_RELATIONSHIPS"))
    return [
      { value: "PARENT", label: "Parent" },
      { value: "GUARDIAN", label: "Guardian" },
    ];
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

export const applicantFormOptions = {
  qualificationTypes: [
    { value: "O_LEVEL", label: "O Level", level: "O_LEVEL", awardTypeCode: null },
    { value: "A_LEVEL", label: "A Level", level: "A_LEVEL", awardTypeCode: null },
    { value: "CERTIFICATE", label: "Certificate", level: "OTHER", awardTypeCode: "CERTIFICATE" },
    { value: "DIPLOMA", label: "Diploma", level: "DIPLOMA", awardTypeCode: "DIPLOMA" },
    {
      value: "PROFESSIONAL",
      label: "Professional qualification",
      level: "PROFESSIONAL",
      awardTypeCode: "PROFESSIONAL",
    },
    { value: "DEGREE", label: "Degree", level: "DEGREE", awardTypeCode: "DEGREE" },
    { value: "MASTERS", label: "Masters", level: "DEGREE", awardTypeCode: "MASTERS" },
    { value: "OTHER", label: "Other", level: "OTHER", awardTypeCode: "OTHER" },
  ],
  achievementTypes: [
    { value: "AWARD", label: "Award" },
    { value: "OTHER", label: "Other" },
  ],
} as const;
