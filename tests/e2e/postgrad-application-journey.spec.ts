// Author: Tinashe K
// POSTGRAD UAT: applicant-side journey rules on an isolated POSTGRAD-style route.
// Cases POSTGRAD-UAT-010 .. POSTGRAD-UAT-016. Real services; nothing is mocked.
import { expect, test, type APIRequestContext } from "@playwright/test";
import {
  UatIdentityKit,
  cleanupPostgradFixture,
  createDraftApplication,
  createPostgradFixture,
  executeSql,
  readWorkspace,
  stackIsAvailable,
  type PostgradFixture,
} from "./support/postgrad-uat-fixtures";

let kit: UatIdentityKit;
let fixture: PostgradFixture;
let api: APIRequestContext;
let applicationId: string;

test.describe.configure({ mode: "serial" });

test.beforeAll(async () => {
  test.skip(!(await stackIsAvailable()), "UAT stack (Docker Postgres + gateway) is not running.");
  kit = await new UatIdentityKit().open();
  const applicant = await kit.createUser("applicant", "applicant");
  fixture = createPostgradFixture(applicant.username);
  api = await kit.apiFor(applicant);
  applicationId = (await createDraftApplication(api, fixture)).id;
});

test.afterAll(async () => {
  await api?.dispose();
  await cleanupPostgradFixture(fixture ?? null);
  await kit?.close();
});

async function missing(): Promise<string> {
  return ((await readWorkspace(api, applicationId)).missingRequirements as string[]).join(" | ");
}

async function uploadQualificationEvidence(label: string) {
  const response = await api.post("/api/documents/uploads", {
    multipart: {
      ownerType: "APPLICATION",
      ownerId: applicationId,
      documentTypeCode: "ACADEMIC_QUALIFICATIONS",
      file: {
        name: `${label}.pdf`,
        mimeType: "application/pdf",
        buffer: Buffer.from(`%PDF-1.4\n% ${label}\n%%EOF\n`),
      },
    },
  });
  expect(response.ok(), await response.text()).toBeTruthy();
  return (await response.json()).id as string;
}

test("POSTGRAD-UAT-010 [FR-CHOICE-008] only Masters programmes mapped to the route can be chosen", async () => {
  const notOnOffer = await api.put(
    `/api/admissions/applications/${applicationId}/programme-choices`,
    {
      data: { programmeIds: [fixture.bachelorsProgrammeId] },
    },
  );
  expect(
    notOnOffer.status(),
    "Bachelor programme must be refused on the POSTGRAD route",
  ).toBeGreaterThanOrEqual(400);
  expect(notOnOffer.status()).toBeLessThan(500);
  expect((await readWorkspace(api, applicationId)).application.programmeChoices).toHaveLength(0);

  const onOffer = await api.put(`/api/admissions/applications/${applicationId}/programme-choices`, {
    data: { programmeIds: [fixture.mastersProgrammeId] },
  });
  expect(onOffer.ok(), await onOffer.text()).toBeTruthy();
});

test("POSTGRAD-UAT-011 [FR-CHOICE-004, FR-CHOICE-005, FR-CHOICE-002] duplicate, empty and over-maximum choice sets are refused", async () => {
  const duplicate = await api.put(
    `/api/admissions/applications/${applicationId}/programme-choices`,
    {
      data: { programmeIds: [fixture.mastersProgrammeId, fixture.mastersProgrammeId] },
    },
  );
  expect(duplicate.status()).toBeGreaterThanOrEqual(400);
  expect(duplicate.status()).toBeLessThan(500);

  const empty = await api.put(`/api/admissions/applications/${applicationId}/programme-choices`, {
    data: { programmeIds: [] },
  });
  expect(empty.status()).toBeGreaterThanOrEqual(400);
  expect(empty.status()).toBeLessThan(500);

  // Intake maximum is the governed upper bound; lower it to 1 and offer two valid Masters programmes.
  executeSql(
    "emhare_academic_setup",
    `UPDATE intakes SET maximum_programme_choices = 1 WHERE id = '${fixture.intakeId}';`,
  );
  try {
    const overMaximum = await api.put(
      `/api/admissions/applications/${applicationId}/programme-choices`,
      {
        data: { programmeIds: [fixture.mastersProgrammeId, fixture.secondMastersProgrammeId] },
      },
    );
    expect(
      overMaximum.status(),
      "two choices exceed the intake maximum of 1",
    ).toBeGreaterThanOrEqual(400);
    expect(overMaximum.status()).toBeLessThan(500);
  } finally {
    executeSql(
      "emhare_academic_setup",
      `UPDATE intakes SET maximum_programme_choices = 3 WHERE id = '${fixture.intakeId}';`,
    );
  }
});

test("POSTGRAD-UAT-012 [FR-QUAL-008, FR-QUAL-003] a Masters award keeps its type and uses the Degree eligibility level", async () => {
  const documentId = await uploadQualificationEvidence("masters-certificate");
  const saved = await api.post(
    `/api/admissions/applications/${applicationId}/qualification-aggregates`,
    {
      data: {
        level: "DEGREE",
        awardTypeCode: "MASTERS",
        qualificationName: "MSc Computer Science",
        institutionName: "University of Cape Town",
        yearWritten: 2022,
        durationMonths: 24,
        countryId: fixture.countryId,
        documentId,
        results: [],
        expectedVersion: 0,
      },
    },
  );
  expect(saved.ok(), await saved.text()).toBeTruthy();
  const sitting = ((await saved.json()).qualifications as Array<Record<string, any>>)[0]!;
  expect(sitting.level).toBe("DEGREE"); // eligibility level
  expect(sitting.awardTypeCode).toBe("MASTERS"); // award type not lost
  expect(sitting.qualificationName).toBe("MSc Computer Science");
  expect(sitting.institutionName).toBe("University of Cape Town");
  expect(sitting.yearWritten).toBe(2022);
  expect(sitting.durationMonths).toBe(24);
  expect(sitting.countryId).toBe(fixture.countryId);
});

test("POSTGRAD-UAT-013 [FR-QUAL-008] a Bachelor's Degree is stored as DEGREE/DEGREE alongside the Masters", async () => {
  const documentId = await uploadQualificationEvidence("degree-certificate");
  const saved = await api.post(
    `/api/admissions/applications/${applicationId}/qualification-aggregates`,
    {
      data: {
        level: "DEGREE",
        awardTypeCode: "DEGREE",
        qualificationName: "BSc Statistics Honours",
        institutionName: "University of Zimbabwe",
        yearWritten: 2019,
        durationMonths: 48,
        countryId: fixture.countryId,
        documentId,
        results: [],
        expectedVersion: 0,
      },
    },
  );
  expect(saved.ok(), await saved.text()).toBeTruthy();
  const awards = ((await saved.json()).qualifications as Array<Record<string, any>>)
    .map((q) => q.awardTypeCode)
    .sort();
  expect(awards).toEqual(["DEGREE", "MASTERS"]);
});

// FR-QUAL-008 lists title, institution, country, year AND duration. The service only enforces title and
// institution (saveQualificationAggregate), so this case encodes the requirement and is expected to fail
// until the defect is fixed. test.fail keeps the suite green while the defect is open and turns red once fixed.
for (const omitted of ["countryId", "yearWritten", "durationMonths"] as const) {
  test(`POSTGRAD-UAT-014 [FR-QUAL-008] Degree evidence without ${omitted} is refused (KNOWN DEFECT)`, async () => {
    test.fail(
      true,
      `Service accepts non-school qualifications without ${omitted}; FR-QUAL-008 requires it.`,
    );
    const documentId = await uploadQualificationEvidence(`incomplete-${omitted}`);
    const data: Record<string, unknown> = {
      level: "DEGREE",
      awardTypeCode: "MASTERS",
      qualificationName: "MSc Incomplete Metadata",
      institutionName: "University of Somewhere",
      yearWritten: 2021,
      durationMonths: 24,
      countryId: fixture.countryId,
      documentId,
      results: [],
      expectedVersion: 0,
    };
    delete data[omitted];
    const response = await api.post(
      `/api/admissions/applications/${applicationId}/qualification-aggregates`,
      { data },
    );
    expect(response.status()).toBeGreaterThanOrEqual(400);
  });
}

test("POSTGRAD-UAT-015 [FR-ADM-014, FR-ADM-011] employment history is required until at least one record exists", async () => {
  expect(await missing()).toMatch(/Employment history/i);
  const saved = await api.post(`/api/admissions/applications/${applicationId}/employment-history`, {
    data: {
      employerName: "UZ Business School",
      positionTitle: "Operations Manager",
      startedOn: "2020-01-15",
      endedOn: "2025-12-31",
      current: false,
      responsibilities: "Leading operational planning and service improvement.",
      expectedVersion: 0,
    },
  });
  expect(saved.ok(), await saved.text()).toBeTruthy();
  expect(await missing()).not.toMatch(/Employment history/i);
});

test("POSTGRAD-UAT-016 [FR-ADM-020, FR-PAY-002, FR-PAY-010] the application fee is priced in USD, rated, and not yet cleared", async () => {
  // Finance creates the reference asynchronously and Admissions projects the resulting event.
  await expect
    .poll(async () => (await readWorkspace(api, applicationId)).application.payment, {
      message: "Finance payment reference must reach the applicant workspace",
      timeout: 20_000,
    })
    .toBeTruthy();
  const { application } = await readWorkspace(api, applicationId);
  expect(application.paymentRequired).toBe(true);
  expect(application.payment, "payment reference must exist before submission").toBeTruthy();
  expect(application.payment.currencyCode).toBe("USD");
  expect(application.payment.baseCurrencyCode).toBe("USD");
  expect(Number(application.payment.amountDue)).toBe(25);
  expect(application.payment.ratingStatus).toBe("RATED");
  expect(application.payment.status).not.toBe("PAID");
  expect(application.payment.workflowCleared).toBe(false);
  expect(application.paymentClearanceStatus).not.toBe("CLEARED");
  expect(await missing()).toMatch(/fee|payment/i);
});

test("POSTGRAD-UAT-017 [FR-APP-035, FR-PAY-011] uploaded proof of payment alone does not clear the gate", async () => {
  const { application } = await readWorkspace(api, applicationId);
  const upload = await api.post("/api/documents/uploads", {
    multipart: {
      ownerType: "FINANCE_RECORD",
      ownerId: application.payment.financePaymentReferenceId,
      documentTypeCode: "PROOF_OF_PAYMENT",
      file: {
        name: "proof-of-payment.pdf",
        mimeType: "application/pdf",
        buffer: Buffer.from("%PDF-1.4\n% proof\n%%EOF\n"),
      },
    },
  });
  expect(upload.ok(), await upload.text()).toBeTruthy();
  const after = (await readWorkspace(api, applicationId)).application;
  expect(after.payment.workflowCleared).toBe(false);
  expect(after.payment.status).not.toBe("PAID");
});
