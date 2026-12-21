// Author: Tinashe K
// POSTGRAD UAT: two confidential references (FR-ADM-014, FR-ADM-011, FR-APP-023, FR-APP-005).
// Cases POSTGRAD-UAT-020 .. POSTGRAD-UAT-025. Real services; nothing is mocked.
import { expect, request, test, type APIRequestContext } from "@playwright/test";
import {
  UatIdentityKit,
  cleanupPostgradFixture,
  confidentialReferenceBody,
  createDraftApplication,
  createPostgradFixture,
  executeSql,
  gatewayUrl,
  nominateReferee,
  readWorkspace,
  stackIsAvailable,
  submitReferenceViaApi,
  waitForReferenceInvitation,
  type PostgradFixture,
} from "./support/postgrad-uat-fixtures";

let kit: UatIdentityKit;
let fixture: PostgradFixture;
let applicantApi: APIRequestContext;
let staffApi: APIRequestContext;
let refereeApi: APIRequestContext;
let applicationId: string;
let firstRefereeId = "";
let firstToken = "";
let secondToken = "";

test.describe.configure({ mode: "serial" });

test.beforeAll(async () => {
  test.skip(!(await stackIsAvailable()), "UAT stack (Docker Postgres + gateway) is not running.");
  refereeApi = await request.newContext();
  kit = await new UatIdentityKit().open();
  const applicant = await kit.createUser("applicant", "applicant");
  const reviewer = await kit.createUser("admissions", "admissions-officer");
  fixture = createPostgradFixture(applicant.username);
  applicantApi = await kit.apiFor(applicant);
  staffApi = await kit.apiFor(reviewer);
  applicationId = (await createDraftApplication(applicantApi, fixture)).id;
});

test.afterAll(async () => {
  await refereeApi?.dispose();
  await applicantApi?.dispose();
  await staffApi?.dispose();
  await cleanupPostgradFixture(fixture ?? null);
  await kit?.close();
});

function refereeList(workspace: Record<string, any>) {
  return workspace.referees as Array<Record<string, any>>;
}

test("POSTGRAD-UAT-020 [FR-ADM-014, FR-ADM-011] nominating a referee sends a tokenised invitation and counts nothing yet", async () => {
  const afterFirst = await nominateReferee(
    applicantApi,
    applicationId,
    fixture.firstRefereeEmail,
    "Tariro Dube",
    "+263772100001",
  );
  const first = refereeList(afterFirst).find(
    (referee) => referee.email === fixture.firstRefereeEmail,
  )!;
  firstRefereeId = first.id;
  expect(first.invitationStatus).toBe("SENT");
  expect(first.referenceSubmittedAt).toBeNull();
  const invitation = await waitForReferenceInvitation(fixture.firstRefereeEmail);
  firstToken = invitation.token;
  expect(invitation.responseUrl).toContain("/references/");

  await nominateReferee(
    applicantApi,
    applicationId,
    fixture.secondRefereeEmail,
    "Rutendo Moyo",
    "+263772100002",
  );
  secondToken = (await waitForReferenceInvitation(fixture.secondRefereeEmail)).token;
  expect(secondToken).not.toBe(firstToken);

  // GIVEN two invited but silent referees WHEN the workspace is read THEN the REFEREES requirement is still unmet.
  const workspace = await readWorkspace(applicantApi, applicationId);
  expect(workspace.readyForSubmission).toBe(false);
  expect((workspace.missingRequirements as string[]).join(" | ")).toMatch(/Referees/i);
});

test("POSTGRAD-UAT-021 [FR-APP-023] one submitted reference is below the threshold of 2 and submission stays blocked", async () => {
  const submitted = await submitReferenceViaApi(refereeApi, firstToken);
  expect(submitted.ok(), await submitted.text()).toBeTruthy();

  const workspace = await readWorkspace(applicantApi, applicationId);
  expect(workspace.readyForSubmission).toBe(false);
  expect((workspace.missingRequirements as string[]).join(" | ")).toMatch(/Referees/i);

  const submission = await applicantApi.post(
    `/api/admissions/applications/${applicationId}/submission`,
  );
  expect(
    submission.status(),
    "direct API submission must be refused below the reference threshold",
  ).toBeGreaterThanOrEqual(400);
  expect(submission.status()).toBeLessThan(500);
});

test("POSTGRAD-UAT-022 [FR-ADM-014] the second submitted reference satisfies the REFEREES requirement", async () => {
  const submitted = await submitReferenceViaApi(refereeApi, secondToken);
  expect(submitted.ok(), await submitted.text()).toBeTruthy();
  const workspace = await readWorkspace(applicantApi, applicationId);
  // Other sections (qualifications, payment...) are intentionally still incomplete, only REFEREES must clear.
  expect((workspace.missingRequirements as string[]).join(" | ")).not.toMatch(/Referees/i);
  const received = refereeList(workspace).filter((referee) => referee.referenceSubmittedAt);
  expect(received).toHaveLength(2);
});

test("POSTGRAD-UAT-023 [FR-APP-005] the applicant never sees confidential reference content; admissions staff do", async () => {
  const applicantView = refereeList(await readWorkspace(applicantApi, applicationId));
  for (const referee of applicantView) {
    expect(
      referee.recommendation ?? null,
      "recommendation must not reach the applicant",
    ).toBeNull();
    expect(referee.referenceComments ?? null, "comments must not reach the applicant").toBeNull();
    expect(referee.yearsKnown ?? null).toBeNull();
    expect(referee.referenceRelationshipToApplicant ?? null).toBeNull();
  }
  const rawApplicantPayload = JSON.stringify(applicantView);
  expect(rawApplicantPayload).not.toContain("CONFIDENTIAL-MARKER");

  const staffView = refereeList(await readWorkspace(staffApi, applicationId, true));
  expect(staffView.every((referee) => referee.recommendation === "STRONGLY_RECOMMEND")).toBe(true);
  expect(JSON.stringify(staffView)).toContain("CONFIDENTIAL-MARKER");

  const forbidden = await applicantApi.get(
    `/api/admissions/applications/${applicationId}/workspace/staff`,
  );
  expect(forbidden.status()).toBe(403);
});

test("POSTGRAD-UAT-024 [FR-ADM-014] token negatives: unknown, re-used, expired", async () => {
  const anonymous = await (await import("@playwright/test")).request.newContext();
  try {
    const unknown = await anonymous.get(
      `${gatewayUrl}/api/admissions/referee-references/not-a-real-token-0000`,
    );
    expect(unknown.status()).toBeGreaterThanOrEqual(400);
    expect(unknown.status()).toBeLessThan(500);
  } finally {
    await anonymous.dispose();
  }

  // Re-submission of an already submitted token must be refused and must not overwrite the stored content.
  const replay = await submitReferenceViaApi(refereeApi, firstToken, {
    ...confidentialReferenceBody,
    recommendation: "DO_NOT_RECOMMEND",
    comments: "TAMPERED-REPLAY This replayed response must never be stored.",
  });
  expect(replay.status()).toBeGreaterThanOrEqual(400);
  const staffView = JSON.stringify(refereeList(await readWorkspace(staffApi, applicationId, true)));
  expect(staffView).not.toContain("TAMPERED-REPLAY");

  // Expired invitation: force expiry in SQL, then both the page lookup and a submission must be refused.
  // A third, still-unanswered referee keeps the already-submitted references untouched.
  const thirdEmail = `pg-referee-three-${fixture.codeSuffix.toLowerCase()}@example.test`;
  await nominateReferee(applicantApi, applicationId, thirdEmail, "Nyasha Sibanda", "+263772100003");
  const thirdToken = (await waitForReferenceInvitation(thirdEmail)).token;
  executeSql(
    "emhare_admissions",
    `UPDATE applicant_referee_invitations SET expires_at = now() - interval '1 hour'
     WHERE application_id = '${applicationId}' AND status = 'SENT';`,
  );
  const expiredOpen = await (await import("@playwright/test")).request.newContext();
  try {
    const page = await expiredOpen.get(
      `${gatewayUrl}/api/admissions/referee-references/${thirdToken}`,
    );
    expect(page.status()).toBeGreaterThanOrEqual(400);
    expect(page.status()).toBeLessThan(500);
  } finally {
    await expiredOpen.dispose();
  }
  const expiredSubmission = await submitReferenceViaApi(refereeApi, thirdToken);
  expect(expiredSubmission.status()).toBeGreaterThanOrEqual(400);
  expect(expiredSubmission.status()).toBeLessThan(500);
});

test("POSTGRAD-UAT-025 [FR-ADM-014, FR-REF-001] removing a referee closes pending invitations and excludes withdrawn responses", async () => {
  const submitted = refereeList(await readWorkspace(applicantApi, applicationId)).find(
    (referee) => referee.id === firstRefereeId,
  )!;
  const withdraw = await applicantApi.delete(
    `/api/admissions/applications/${applicationId}/referees/${submitted.id}?expectedVersion=${submitted.version}`,
  );
  expect(withdraw.ok(), await withdraw.text()).toBeTruthy();
  const workspace = await readWorkspace(applicantApi, applicationId);
  expect(refereeList(workspace).some((referee) => referee.id === submitted.id)).toBe(false);
  expect((workspace.missingRequirements as string[]).join(" | ")).toMatch(/Referees/i);
  // A completed reference is immutable. The public receipt contains no confidential response.
  const receipt = await refereeApi.get(
    `${gatewayUrl}/api/admissions/referee-references/${firstToken}`,
  );
  expect(receipt.ok()).toBeTruthy();
  const publicReceipt = await receipt.json();
  expect(publicReceipt.status).toBe("SUBMITTED");
  expect(publicReceipt).not.toHaveProperty("comments");
  expect(publicReceipt).not.toHaveProperty("recommendation");
  expect((await submitReferenceViaApi(refereeApi, firstToken)).status()).toBe(409);

  const email = `pg-withdrawn-${fixture.codeSuffix.toLowerCase()}@example.test`;
  const afterNomination = await nominateReferee(
    applicantApi,
    applicationId,
    email,
    "Rudo Banda",
    "+263772100005",
  );
  const nominee = refereeList(afterNomination).find((referee) => referee.email === email)!;
  const { token } = await waitForReferenceInvitation(email);
  const removePending = await applicantApi.delete(
    `/api/admissions/applications/${applicationId}/referees/${nominee.id}?expectedVersion=${nominee.version}`,
  );
  expect(removePending.ok(), await removePending.text()).toBeTruthy();
  const reopened = await refereeApi.get(`${gatewayUrl}/api/admissions/referee-references/${token}`);
  expect(reopened.status()).toBe(409);
  expect((await submitReferenceViaApi(refereeApi, token)).status()).toBe(409);
});

test("POSTGRAD-UAT-026 [FR-ADM-014] the referee completes the confidential form on the public token page", async ({
  page,
}) => {
  const email = `pg-referee-ui-${fixture.codeSuffix.toLowerCase()}@example.test`;
  await nominateReferee(applicantApi, applicationId, email, "Chipo Ncube", "+263772100004");
  const { responseUrl } = await waitForReferenceInvitation(email);

  // GIVEN an unauthenticated referee WHEN they open the emailed link THEN no applicant login is required.
  await page.goto(responseUrl);
  await expect(
    page.getByRole("heading", { name: "Confidential reference", exact: true }),
  ).toBeVisible({ timeout: 15_000 });
  const submit = page.getByRole("button", { name: "Submit confidential reference" });
  await expect(submit).toBeDisabled();

  await page.getByLabel("Relationship to applicant").fill("Academic supervisor");
  await page.getByLabel("Years known").fill("4");
  await page.getByLabel("Recommendation").evaluate((element: HTMLElement) => element.click());
  await page.getByRole("option", { name: "Strongly recommend" }).click();
  await expect(page.getByRole("listbox")).toBeHidden();
  await page.getByLabel("Reference comments").click();
  await page
    .getByLabel("Reference comments")
    .fill("UI-MARKER Outstanding research potential and sound judgement.");
  await expect(submit).toBeDisabled(); // declaration still unticked
  await page
    .getByLabel(
      "I confirm that this confidential reference is accurate and represents my own assessment.",
    )
    .evaluate((element: HTMLElement) => element.click());
  await expect(submit).toBeEnabled();
  await submit.click();
  await expect(
    page.getByRole("heading", { name: "Reference submitted", exact: true }),
  ).toBeVisible();

  // WHEN the same link is reopened THEN the form is not offered again.
  await page.reload();
  await expect(
    page.getByRole("heading", { name: "Reference submitted", exact: true }),
  ).toBeVisible();
  await expect(page.getByLabel("Reference comments")).toHaveCount(0);
});
