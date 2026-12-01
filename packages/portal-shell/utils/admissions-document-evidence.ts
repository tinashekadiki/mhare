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
