// Author: Tinashe K
import type {
  ApplicantApplicationWorkspace,
  ApplicantQualificationSitting,
  ApplicationEntryType,
  ApplicationSectionOption,
} from "../types/admissions";

export const entryOptions = [
  { value: "NORMAL", label: "Normal", path: "O Level and A Level" },
  { value: "SPECIAL", label: "Special", path: "O Level and another qualification" },
  { value: "MATURE", label: "Mature", path: "O Level with an optional second qualification" },
] as const;
export const isQualificationStage = (code: string) =>
  ["O_LEVEL", "A_LEVEL", "SECOND_QUALIFICATION"].includes(code);

export function splitQualificationSections<T extends ApplicationSectionOption>(
  sections: T[],
  entryType?: ApplicationEntryType | null,
  qualifications?: ApplicantQualificationSitting[],
): T[] {
  if (!entryType) return sections;
  return sections.flatMap((section) => {
    if (section.code !== "QUALIFICATIONS") return [section];
    function stage(code: string, name: string, required = true) {
      const complete = qualifications?.some(
        (item) =>
          matchesStage(item, code) &&
          item.schoolAttendanceId &&
          item.documentId &&
          item.verificationStatus !== "REJECTED",
      );
      return {
        ...section,
        code,
        name,
        required,
        repeatable: false,
        minimumRecords: required ? 1 : 0,
        ...(qualifications
          ? { id: code, status: complete ? "COMPLETE" : "NOT_STARTED", completionSummary: null }
          : {}),
      } as T;
    }
    return [
      stage("O_LEVEL", "O Level"),
      entryType === "NORMAL"
        ? stage("A_LEVEL", "A Level")
        : stage(
            "SECOND_QUALIFICATION",
            entryType === "SPECIAL" ? "Other qualification" : "Second qualification",
            entryType === "SPECIAL",
          ),
    ];
  });
}
function matchesStage(item: ApplicantQualificationSitting, code: string) {
  return code === "SECOND_QUALIFICATION" ? item.level !== "O_LEVEL" : item.level === code;
}
let nextRowId = 0;
export function blankSubject() {
  return {
    key: ++nextRowId,
    examBodyId: "",
    yearWritten: "",
    subjectId: "",
    subjectName: "",
    grade: "",
  };
}
export function subjectRows(kind: string) {
  return Array.from({ length: kind === "O_LEVEL" ? 5 : kind === "A_LEVEL" ? 3 : 0 }, blankSubject);
}
export function qualificationDraft(workspace: ApplicantApplicationWorkspace, code: string) {
  const sittings = workspace.qualifications.filter((item) => matchesStage(item, code));
  const first = sittings[0];
  const school = workspace.schoolsAttended?.find((item) => item.id === first?.schoolAttendanceId);
  const kind =
    code === "SECOND_QUALIFICATION" ? (first?.awardTypeCode ?? first?.level ?? "") : code;
  const saved = sittings.flatMap((sitting) =>
    sitting.results.map((row) => ({
      ...blankSubject(),
      examBodyId: (row.examBody ?? sitting.examBody)?.id ?? "",
      yearWritten: String(row.yearWritten ?? sitting.yearWritten),
      subjectId: row.subject?.id ?? "",
      subjectName: row.subjectNameSnapshot,
      grade: row.grade,
    })),
  );
  return {
    kind,
    schoolId: school?.id ?? null,
    schoolName: school?.schoolName ?? "",
    countryId: first?.countryId ?? "",
    countryCode: school?.countryCode ?? "",
    from: school?.startedOn.slice(0, 4) ?? "",
    to: school?.endedOn?.slice(0, 4) ?? (school ? "Present" : ""),
    expectedVersion: school?.version ?? 0,
    documentId: first?.documentId ?? "",
    qualificationName: first?.qualificationName ?? "",
    awardYear: String(first?.yearWritten ?? ""),
    durationMonths: first?.durationMonths ?? null,
    rows: saved.length ? saved : subjectRows(kind),
    versions: Object.fromEntries(sittings.map((item) => [item.id, item.version])),
    verified: sittings.some((item) => item.verificationStatus === "VERIFIED"),
  };
}
export type QualificationDraft = ReturnType<typeof qualificationDraft>;
export type SubjectRow = ReturnType<typeof blankSubject>;
export type GradeOption = { id: string; pass: boolean; points: number | null };
export function schoolReady(draft: QualificationDraft) {
  return Boolean(
    draft.schoolName.trim() &&
    draft.countryId &&
    draft.countryCode &&
    draft.from &&
    (draft.to === "Present" || Number(draft.to) >= Number(draft.from)),
  );
}
export function effectiveRows(rows: SubjectRow[]) {
  let examBodyId = "",
    yearWritten = "";
  return rows.map((row) => {
    examBodyId = row.examBodyId || examBodyId;
    yearWritten = row.yearWritten || yearWritten;
    return { ...row, examBodyId, yearWritten };
  });
}
type SubjectSelection = { subjectId: string; examBodyId?: string; yearWritten?: string };
export function excludedSubjectIds(rows: SubjectSelection[], index: number) {
  const current = rows[index]!;
  return rows
    .filter(
      (row) =>
        row.subjectId &&
        row.subjectId !== current.subjectId &&
        row.examBodyId === current.examBodyId &&
        row.yearWritten === current.yearWritten,
    )
    .map((row) => row.subjectId)
    .join(",");
}
export function bestThree(rows: SubjectRow[], grades: GradeOption[]) {
  const latest = new Map<string, SubjectRow & { points: number }>();
  for (const row of effectiveRows(rows)) {
    const grade = grades.find((option) => option.id === row.grade && option.pass);
    if (!row.subjectId || !row.yearWritten || !row.examBodyId || grade?.points == null) continue;
    const previous = latest.get(row.subjectId);
    if (!previous || Number(row.yearWritten) >= Number(previous.yearWritten))
      latest.set(row.subjectId, { ...row, points: grade.points });
  }
  const counted = [...latest.values()].sort((a, b) => b.points - a.points).slice(0, 3);
  return { counted, total: counted.reduce((sum, row) => sum + row.points, 0) };
}
export function stageRequest(
  draft: QualificationDraft,
  types: ApplicantApplicationWorkspace["qualificationTypes"],
) {
  const type = types.find((option) => option.value === draft.kind);
  if (!type) return "Choose a qualification.";
  if (!schoolReady(draft)) return "Enter the institution, country and attendance period.";
  if (!draft.documentId) return "Upload your certificate.";
  const award = Boolean(type.awardTypeCode);
  if (award && (!draft.qualificationName.trim() || !draft.awardYear || !draft.durationMonths))
    return "Enter the qualification title, award year and duration.";
  const rows = effectiveRows(draft.rows).filter(
    (row) => row.grade || (award ? row.subjectName : row.subjectId),
  );
  if (!award && !rows.length) return "Enter at least one subject and grade.";
  const seen = new Set<string>();
  for (const row of rows) {
    const subject = award ? row.subjectName.trim() : row.subjectId;
    if (!row.examBodyId || !row.yearWritten || !subject || !row.grade.trim())
      return "Complete the exam body, year, subject and grade for each result.";
    const key = [row.examBodyId, row.yearWritten, subject].join("/");
    if (seen.has(key)) return "Remove the duplicate subject for the same exam body and year.";
    seen.add(key);
  }
  return {
    level: type.level,
    schoolId: draft.schoolId,
    school: {
      schoolName: draft.schoolName.trim(),
      countryCode: draft.countryCode,
      startedOn: draft.from + "-01-01",
      endedOn: draft.to === "Present" ? null : draft.to + "-12-31",
      expectedVersion: draft.expectedVersion,
    },
    countryId: draft.countryId,
    documentId: draft.documentId,
    versions: draft.versions,
    ...(award
      ? {
          awardTypeCode: type.awardTypeCode,
          qualificationName: draft.qualificationName,
          yearWritten: Number(draft.awardYear),
          durationMonths: draft.durationMonths,
        }
      : {}),
    results: rows.map((row) => ({
      examBodyId: row.examBodyId,
      yearWritten: Number(row.yearWritten),
      ...(award ? { subjectName: row.subjectName.trim() } : { subjectId: row.subjectId }),
      grade: row.grade.trim(),
    })),
  };
}
