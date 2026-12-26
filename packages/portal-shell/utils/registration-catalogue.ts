// Author: Tinashe K
export function registrationCatalogueUrl(
  academicPeriodId: string,
  enrolment: { programmeId: string; programmeVersionId: string | null },
  periodNumber: number,
) {
  const params = new URLSearchParams({ academicPeriodId });
  if (enrolment.programmeVersionId) {
    params.set("programmeVersionId", enrolment.programmeVersionId);
  } else {
    params.set("programmeId", enrolment.programmeId);
  }
  params.set("periodNumber", String(periodNumber));
  return `/api/academic/registration-catalogue?${params.toString()}`;
}
