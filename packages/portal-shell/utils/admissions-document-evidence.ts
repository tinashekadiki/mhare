// Author: Tinashe K
import type { ApplicationDocumentRequirementState } from "../types/admissions";

export function expandDocumentEvidence(
  requirements: ApplicationDocumentRequirementState[],
): (ApplicationDocumentRequirementState & { qualificationSittingId?: string })[] {
  return requirements.flatMap((requirement) =>
    requirement.evidenceDocuments?.length
      ? requirement.evidenceDocuments.map((evidence) => ({
          ...requirement,
          ...evidence,
          applicationDocumentId: null,
          requirementName: `${requirement.requirementName} · ${evidence.label}`,
          evidenceDocuments: [],
        }))
      : [requirement],
  );
}

export function qualificationCertificateLabel(kind: string) {
  if (kind === "O_LEVEL") return "O level Certificate(s)";
  if (kind === "A_LEVEL") return "A level Certificate(s)";
  return "Certificate";
}
