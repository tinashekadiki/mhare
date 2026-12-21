// Author: Tinashe K
export const catalogueImportPermissions = [
  "ACADEMIC_SETUP_UNIT_TYPE_CREATE",
  "ACADEMIC_SETUP_UNIT_CREATE",
  "ACADEMIC_SETUP_PROGRAMME_LEVEL_CREATE",
  "ACADEMIC_SETUP_PROGRAMME_TYPE_CREATE",
  "ACADEMIC_SETUP_MODULE_CREATE",
  "ACADEMIC_SETUP_PROGRAMME_CREATE",
  "ACADEMIC_SETUP_PROGRAMME_UPDATE",
  "ACADEMIC_SETUP_PROGRAMME_VERSION_CREATE",
  "ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE",
];

export interface ImportJob {
  id: string;
  dataset: string;
  label: string;
  filename: string;
  scopeId?: string;
  programmeId?: string;
  rootOnly: boolean;
  skipExistingCodes: boolean;
  mode: "PREVIEW" | "APPLY";
  state: "QUEUED" | "RUNNING" | "SUCCEEDED" | "FAILED";
  completed: number;
  total: number;
  detail?: string;
  createdAt: string;
  updatedAt: string;
  digest?: string;
  rowCount: number;
  errorCount: number;
  skippedCount: number;
  sampleCount: number;
  canSkip: boolean;
  appliedJobId?: string;
}

export const importJobsChangedEvent = "emhare:import-jobs-changed";

export function notifyImportJobsChanged() {
  window.dispatchEvent(new Event(importJobsChangedEvent));
}

export function importJobDestination({ dataset, id, scopeId, rootOnly, programmeId }: ImportJob) {
  const query: Record<string, string | undefined> = { dataset, job: id };
  if (dataset === "units") {
    if (scopeId) Object.assign(query, { unitId: scopeId, from: "unit-record" });
    else query[rootOnly ? "root" : "hierarchy"] = "1";
  } else if (dataset === "modules" || dataset === "programmes") {
    if (scopeId) Object.assign(query, { unitId: scopeId, from: dataset });
    else query.byOwnerCode = "1";
  } else if (dataset === "programme-versions") {
    Object.assign(query, { programmeId: programmeId || scopeId, from: "programme-record" });
  } else if (dataset === "curriculum-modules") {
    if (scopeId) Object.assign(query, { versionId: scopeId, programmeId, from: "curriculum" });
    else query.byCodes = "1";
  }
  return { path: "/operations/catalogue-imports", query };
}

export function importJobStatus(job: ImportJob) {
  if (job.state === "FAILED") return { label: "Failed", color: "error" } as const;
  if (job.state === "QUEUED") return { label: "Queued", color: "neutral" } as const;
  if (job.state === "RUNNING") return { label: "In progress", color: "primary" } as const;
  if (job.errorCount) return { label: "Needs review", color: "warning" } as const;
  if (job.mode === "APPLY") return { label: "Imported", color: "success" } as const;
  return { label: job.appliedJobId ? "Preview used" : "Preview ready", color: "success" } as const;
}

export function isActiveImport(job: ImportJob) {
  return job.state === "QUEUED" || job.state === "RUNNING";
}
