// Author: Tinashe K
import type { AdmissionsApplicationSummary } from "../types/admissions";
export function applicantDisplayNumber(
  application: Pick<AdmissionsApplicationSummary, "applicationNumber" | "applicantNumber">,
) {
  return application.applicationNumber?.startsWith("EMH-")
    ? application.applicantNumber
    : application.applicationNumber || application.applicantNumber;
}
export function formatNationalId(value: string) {
  const compact = value.toUpperCase().replace(/[-\s]/g, "");
  const parts = compact.match(/^(\d{2})(\d{0,7})(?:([A-Z])(\d{0,2}))?$/);
  return parts ? parts.slice(1).filter(Boolean).join("-") : compact;
}
export function validNationalId(value: string) {
  return /^\d{2}-\d{6,7}-[A-Z]-\d{2}$/.test(value);
}
