// Author: Tinashe K
import type { EmharePortalKind } from "./portal-routing";

export function assignedPortal(access?: string): EmharePortalKind | null {
  switch (access) {
    case "APPLICANT":
      return "applicant";
    case "STUDENT":
      return "student";
    case "ADMIN":
      return "staff";
    default:
      return null;
  }
}

export type FurtherStudy = {
  eligible: boolean;
  studentNumber: string;
  completed: { name: string; code: string; startedOn: string; endedOn: string }[];
};

export function priorStudy(study?: FurtherStudy) {
  const last = study?.completed[0];
  return {
    previouslyStudiedAtUz: Boolean(study),
    registrationNumber: study?.studentNumber ?? "",
    enrolmentStartedOn: last?.startedOn ?? "",
    enrolmentEndedOn: last?.endedOn ?? "",
    previouslyAcceptedOffer: Boolean(last),
    previouslyTookUpPlace: Boolean(last),
  };
}

export function applicationPaths(student: boolean) {
  const prefix = student ? "/student/admissions" : "";
  return { home: prefix || "/", applications: prefix + "/applications" };
}
