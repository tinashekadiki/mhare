// Author: Tinashe K

import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";

const source = readFileSync(
  resolve("apps/applicant-portal/pages/applications/[applicationId].vue"),
  "utf8",
);
const identityMismatchPanelSource = readFileSync(
  resolve("packages/portal-shell/components/domain/admissions/EmhareIdentityNameMismatchPanel.vue"),
  "utf8",
);

describe("applicant evidence-first qualification capture", () => {
  it("keeps identity evidence in Personal Details and hides an empty generic document step", () => {
    expect(source).toContain("personalEvidenceRequirements");
    expect(source).toContain('requirement.captureSectionCode === "PERSONAL_DETAILS"');
    expect(source).toContain(
      'section.code !== "DOCUMENTS" || supportingDocumentRequirements.value.length > 0',
    );
    expect(source).toContain("personalFieldsDisabled");
  });

  it("starts school qualifications with eight or three rows and saves one aggregate request", () => {
    expect(source).toContain('kind === "O_LEVEL" ? 8 : 3');
    expect(source).toContain("qualification-aggregates");
    expect(source).toContain("results: resultForms.value.map");
    expect(source).not.toContain(
      "Capture the examination sitting before adding its subject results",
    );
    expect(source).toContain("fields.examBodyCode");
    expect(source).toContain("fields.schoolOrInstitution");
    expect(source).toContain("fields.yearWritten");
    expect(source).toContain("prefill.qualificationResults.slice(0, 20)");
  });

  it("maps certificate and masters awards onto the existing eligibility levels", () => {
    expect(source).toContain('CERTIFICATE: { level: "OTHER", awardTypeCode: "CERTIFICATE" }');
    expect(source).toContain('MASTERS: { level: "DEGREE", awardTypeCode: "MASTERS" }');
  });

  it("keeps a persistent identity mismatch workflow without blocking the draft", () => {
    expect(source).toContain("EmhareIdentityNameMismatchPanel");
    expect(source).toContain("identityNameMismatch");
    expect(identityMismatchPanelSource).toContain("Identity name mismatch");
    expect(identityMismatchPanelSource).toContain("Replace document");
    expect(identityMismatchPanelSource).toContain("Correct OCR reading");
    expect(identityMismatchPanelSource).toContain("Use document details");
    expect(identityMismatchPanelSource).toContain("You can continue completing this draft");
    expect(source).toContain("hydrateExistingIdentityNameMismatch");
    expect(source).toContain("hydratedIdentityDocumentIds");
    expect(source).not.toContain("identityNameMismatch.value ? false");
  });

  it("keeps programme-version and employment evidence visible while reviewing a draft", () => {
    expect(source).toContain(
      "description: `${programme.owningAcademicUnitName} · Curriculum ${programme.programmeVersionCode}`",
    );
    expect(source).toContain('v-if="workspace.employmentHistory.length"');
    expect(
      source.match(
        /v-if="workspace\.employmentHistory\.length && \(!isDraft \|\| activeSection\?\.repeatable\)"/g,
      ),
    ).toHaveLength(2);
    expect(source).toContain('v-if="workspace.referees.length"');
    expect(
      source.match(
        /v-if="workspace\.referees\.length && \(!isDraft \|\| activeSection\?\.repeatable\)"/g,
      ),
    ).toHaveLength(2);
  });
});
