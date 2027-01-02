// Author: Tinashe K
import { describe, expect, it } from "vitest";
import {
  bestThree,
  blankSubject,
  effectiveRows,
  excludedSubjectIds,
  qualificationDraft,
  stageRequest,
  splitQualificationSections,
  subjectRows,
} from "@emhare/portal-shell/utils/qualification-stage";
import type { ApplicantApplicationWorkspace } from "@emhare/portal-shell/types/admissions";

const types = [
  { value: "O_LEVEL", level: "O_LEVEL", label: "O Level", awardTypeCode: null },
  { value: "A_LEVEL", level: "A_LEVEL", label: "A Level", awardTypeCode: null },
  { value: "CERTIFICATE", level: "OTHER", awardTypeCode: "CERTIFICATE", label: "Certificate" },
];
const grades = ["A", "B", "C", "D", "E", "U"].map((id, index) => ({
  id,
  pass: id !== "U",
  points: 5 - index,
}));
const subject = (
  subjectId: string,
  grade: string,
  yearWritten = "2025",
  examBodyId = "zimsec",
) => ({ ...blankSubject(), subjectId, grade, examBodyId, yearWritten });
const workspace = { qualifications: [] } as unknown as ApplicantApplicationWorkspace;
const school = {
  schoolName: "School",
  countryId: "zw",
  countryCode: "ZW",
  from: "2020",
  to: "Present",
};
describe("qualification stage", () => {
  it("uses the latest attempt for each distinct subject and the three highest qualifying passes", () => {
    const rows = [
      subject("maths", "E"),
      subject("maths", "A", "2023"),
      subject("physics", "C"),
      subject("chem", "B"),
      subject("eng", "A"),
      subject("fail", "U"),
      subject("chem", "A", "2026"),
      blankSubject(),
    ];
    const result = bestThree(rows, grades);
    expect(result.total).toBe(13);
    expect(result.counted.map((row) => row.subjectId)).toEqual(["chem", "eng", "physics"]);
    expect(
      bestThree([subject("one", "A", "", ""), subject("two", "B", "2025", "")], grades).total,
    ).toBe(0);
  });
  it("carries forward each field independently without overriding a change", () => {
    const rows = subjectRows("O_LEVEL");
    Object.assign(rows[0]!, { examBodyId: "one", yearWritten: "2020" });
    rows[2]!.yearWritten = "2022";
    rows[3]!.examBodyId = "two";
    expect(effectiveRows(rows).map((row) => [row.examBodyId, row.yearWritten])).toEqual([
      ["one", "2020"],
      ["one", "2020"],
      ["one", "2022"],
      ["two", "2022"],
      ["two", "2022"],
    ]);
  });
  it("excludes other selections in the inherited sitting and releases changed or removed subjects", () => {
    const rows = effectiveRows([
      subject("english", "A"),
      blankSubject(),
      subject("maths", "", "", ""),
      subject("history", "A", "2024"),
      subject("physics", "B", "2025", "cambridge"),
    ]);
    expect(excludedSubjectIds(rows, 1)).toBe("english,maths");
    expect(excludedSubjectIds(rows, 0)).toBe("maths");
    expect(excludedSubjectIds(rows, 3)).toBe("");
    expect(excludedSubjectIds(rows, 4)).toBe("");
    rows[0]!.subjectId = "biology";
    rows.splice(2, 1);
    expect(excludedSubjectIds(rows, 1)).toBe("biology");
    rows[1]!.subjectId = "biology";
    expect(excludedSubjectIds(rows, 1)).toBe("");
  });
  it("validates only entered rows, detects duplicate subjects and retains overrides", () => {
    const draft = qualificationDraft(workspace, "O_LEVEL");
    expect(stageRequest(draft, types)).toMatch(/attendance/);
    Object.assign(draft, school);
    expect(stageRequest(draft, types)).toMatch(/Upload/);
    draft.documentId = "doc";
    expect(stageRequest(draft, types)).toMatch(/at least one/);
    draft.rows = [subject("english", "A", "", "")];
    expect(stageRequest(draft, types)).toMatch(/exam body/);
    draft.rows = [subject("english", "A", "")];
    expect(stageRequest(draft, types)).toMatch(/year/);
    draft.rows = [subject("", "A")];
    expect(stageRequest(draft, types)).toMatch(/subject/);
    draft.rows = [subject("english", "")];
    expect(stageRequest(draft, types)).toMatch(/grade/);
    draft.rows = [subject("english", "A"), subject("english", "C")];
    expect(stageRequest(draft, types)).toMatch(/duplicate/);
    draft.rows[1]!.yearWritten = "2026";
    expect(stageRequest(draft, types)).toMatchObject({
      school: { endedOn: null },
      results: [{ grade: "A" }, { grade: "C" }],
    });
  });
  it("records other awards with or without optional results", () => {
    const draft = qualificationDraft(workspace, "SECOND_QUALIFICATION");
    expect(stageRequest(draft, types)).toMatch(/Choose/);
    Object.assign(draft, school, { kind: "CERTIFICATE", documentId: "proof" });
    for (const [field, value] of [
      ["qualificationName", "Business"],
      ["awardYear", "2025"],
      ["durationMonths", 18],
    ]) {
      expect(stageRequest(draft, types)).toMatch(/title/);
      Object.assign(draft, { [String(field)]: value });
    }
    expect(stageRequest(draft, types)).toMatchObject({
      awardTypeCode: "CERTIFICATE",
      yearWritten: 2025,
      durationMonths: 18,
      results: [],
    });
    draft.rows = [{ ...subject("", "Merit", "2024"), subjectName: "Taxation" }];
    expect(stageRequest(draft, types)).toMatchObject({
      results: [{ yearWritten: 2024, subjectName: "Taxation", grade: "Merit" }],
    });
  });
  it("reopens the linked institution and both school and non-school subjects", () => {
    const record = {
      schoolAttendanceId: "id",
      id: "s",
      level: "OTHER",
      documentId: "file",
      qualificationName: "Award",
      yearWritten: 2024,
      awardTypeCode: "CERTIFICATE",
      durationMonths: 12,
      version: 6,
      countryId: "zw",
      verificationStatus: "VERIFIED",
      results: [
        {
          subjectNameSnapshot: "Tax",
          grade: "Merit",
          examBody: { id: "board" },
          yearWritten: 2023,
        },
      ],
    };
    const data = {
      qualifications: [record],
      schoolsAttended: [
        { ...school, id: "id", startedOn: "2021-01-01", endedOn: null, version: 4 },
      ],
    } as unknown as ApplicantApplicationWorkspace;
    expect(qualificationDraft(data, "SECOND_QUALIFICATION")).toMatchObject({
      verified: true,
      kind: "CERTIFICATE",
      schoolId: "id",
      from: "2021",
      to: "Present",
      rows: [{ yearWritten: "2023", examBodyId: "board", subjectName: "Tax" }],
      versions: { s: 6 },
    });
    const section = {
      name: "Qualifications",
      code: "QUALIFICATIONS",
      repeatable: true,
      minimumRecords: 1,
      required: true,
      sortOrder: 1,
    };
    expect(splitQualificationSections([section], "MATURE", data.qualifications)[1]).toMatchObject({
      required: false,
      status: "COMPLETE",
    });
    record.verificationStatus = "REJECTED";
    expect(splitQualificationSections([section], "SPECIAL", data.qualifications)[1]).toMatchObject({
      required: true,
      status: "NOT_STARTED",
    });
  });
});
