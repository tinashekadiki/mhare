// Author: Tinashe K
import {
  catalogueImportPermissions,
  importJobDestination,
  importJobStatus,
  type ImportJob,
} from "./import-jobs";
import type { RegistrationReportRequestSummary } from "../types/student-records";

const admissionsPermissions = [
  "ADMISSIONS_APPLICATION_REVIEW",
  ...[
    "APPLICATION_DEMAND",
    "EXECUTIVE_STATISTICS",
    "APPLICANT_REGISTERS",
    "SPECIAL_CATEGORY_REGISTERS",
    "SELECTION_SCHEDULES",
    "INTAKE_MOVEMENTS",
    "ADMISSIONS_ANALYSIS",
    "OFFER_LETTERS",
  ].map((code) => "ADMISSIONS_REPORT_" + code + "_READ"),
];
export const taskSources = {
  imports: {
    label: "Imports",
    path: "/api/academic/catalogue-imports/jobs",
    permissions: catalogueImportPermissions,
  },
  reports: {
    label: "Admissions",
    path: "/api/admissions/reports/jobs",
    permissions: admissionsPermissions,
  },
  registration: {
    label: "Registration",
    path: "/api/student-records/registration-reports/jobs",
    permissions: ["STUDENT_RECORDS_REPORT_READ"],
  },
  offers: {
    label: "Offer letters",
    path: "/api/documents/offer-letters/jobs",
    permissions: ["DOCUMENTS_OFFER_LETTER_EXPORT_READ"],
  },
  calculations: {
    label: "Calculations",
    path: "/api/assessment-results/calculation-jobs/history",
    permissions: ["ASSESSMENT_RESULTS_CALCULATION_READ"],
  },
};
export type TaskSource = keyof typeof taskSources;
export function permittedTaskSources(hasPermission: (code: string) => boolean) {
  return (Object.keys(taskSources) as TaskSource[]).filter((key) =>
    taskSources[key].permissions.some(hasPermission),
  );
}

interface OutputJob {
  id: string;
  createdAt: string;
  state: ImportJob["state"];
  format?: string;
  filename?: string;
  detail?: string;
  expiresAt?: string;
  completed?: number;
  total?: number;
}
interface ReportJob extends OutputJob {
  reportCode: string;
  label: string;
}
interface Calculation {
  id: string;
  status: "RUNNING" | "COMPLETED" | "FAILED";
  initiatedAt: string;
  moduleOfferingId: string;
  moduleCode: string;
  moduleName: string;
  academicPeriodCode: string;
  rosterCount: number;
}
export interface BackgroundTask {
  id: string;
  source: TaskSource;
  label: string;
  title: string;
  createdAt: string;
  expiresAt?: string;
  state: ImportJob["state"];
  status:
    | ReturnType<typeof importJobStatus>
    | { label: string; color: "primary" | "neutral" | "error" | "success" };
  detail?: string;
  completed?: number;
  total?: number;
  rowCount?: number;
  skippedCount?: number;
  errorCount?: number;
  to?: { path: string; query?: Record<string, string | undefined> };
  file?: { path: string; name: string; signed?: boolean };
  exportPath?: string;
}

export function isActiveTask(task: BackgroundTask) {
  return task.state === "QUEUED" || task.state === "RUNNING";
}
const states = {
  QUEUED: { label: "Queued", color: "neutral" },
  RUNNING: { label: "In progress", color: "primary" },
  SUCCEEDED: { label: "Ready", color: "success" },
  FAILED: { label: "Failed", color: "error" },
} as const;

export function backgroundTask(
  source: TaskSource,
  item: unknown,
  canExport: boolean,
  canViewRoster: boolean,
): BackgroundTask {
  switch (source) {
    case "imports": {
      const record = item as ImportJob;
      return {
        ...record,
        source,
        title: record.filename,
        label: record.label + " · " + (record.mode === "PREVIEW" ? "Preview" : "Import"),
        status: importJobStatus(record),
        to: importJobDestination(record),
      };
    }
    case "reports": {
      const report = item as ReportJob;
      const path =
        "/api/admissions/reports/" +
        encodeURIComponent(report.reportCode) +
        "/jobs/" +
        encodeURIComponent(report.id);
      const ready = report.state === "SUCCEEDED";
      const task = { ...report, source, status: states[report.state], title: report.label };
      if (report.format) {
        return {
          ...task,
          label:
            (report.format.startsWith("D_") ? "Detailed export" : "Admissions export") +
            " · " +
            report.format.replace(/^D_/, ""),
          file:
            ready && report.filename ? { path: path + "/file", name: report.filename } : undefined,
        };
      }
      return {
        ...task,
        label: "Admissions report",
        to:
          report.state !== "FAILED"
            ? {
                path:
                  "/operations/admissions-reports/" +
                  report.reportCode.toLowerCase().replaceAll("_", "-"),
                query: { job: report.id },
              }
            : undefined,
        exportPath: ready && canExport ? path + "/exports" : undefined,
      };
    }
    case "registration": {
      const request = item as RegistrationReportRequestSummary;
      const state = (
        {
          REQUESTED: "QUEUED",
          GENERATING: "RUNNING",
          COMPLETED: "SUCCEEDED",
          FAILED: "FAILED",
        } as const
      )[request.status];
      return {
        source,
        id: request.id,
        to: { path: "/operations/registration-reports", query: { job: request.id } },
        label: "Registration export · " + request.outputFormat,
        title: request.reportType
          .replaceAll("_", " ")
          .toLowerCase()
          .replace(/^./, (c) => c.toUpperCase()),
        state,
        status: states[state],
        createdAt: request.requestedAt,
        detail: request.failureReason ?? undefined,
        file:
          state === "SUCCEEDED" && request.generatedDocumentId
            ? {
                path:
                  "/api/documents/" +
                  encodeURIComponent(request.generatedDocumentId) +
                  "/registration-report-download?disposition=attachment",
                name: request.reportType + "." + request.outputFormat.toLowerCase(),
                signed: true,
              }
            : undefined,
      };
    }
    case "offers": {
      const offer = item as OutputJob;
      return {
        ...offer,
        source,
        title: offer.format === "ZIP" ? "Offer letters archive" : "Merged offer letters",
        label: "Offer letters · " + (offer.format === "ZIP" ? "ZIP" : "PDF"),
        status: states[offer.state],
        file:
          offer.state === "SUCCEEDED" && offer.filename
            ? {
                path: taskSources.offers.path + "/" + encodeURIComponent(offer.id) + "/download",
                name: offer.filename,
              }
            : undefined,
      };
    }
    case "calculations": {
      const run = item as Calculation;
      const state = run.status === "COMPLETED" ? "SUCCEEDED" : run.status;
      return {
        source,
        id: run.id,
        label: "Calculation · " + run.academicPeriodCode,
        title: run.moduleCode + " · " + run.moduleName,
        state,
        status: states[state],
        createdAt: run.initiatedAt,
        rowCount: run.rosterCount,
        to: canViewRoster
          ? {
              path: "/operations/assessment-capture",
              query: { job: run.id, offeringId: run.moduleOfferingId },
            }
          : undefined,
      };
    }
  }
}
