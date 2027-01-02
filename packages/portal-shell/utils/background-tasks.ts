// Author: Tinashe K
import {
  catalogueImportPermissions,
  importJobDestination,
  importJobStatus,
  type ImportJob,
} from "./import-jobs";
import { reportEndpoints, reportPreview, type ReportRun } from "./report-downloads";
import type { RegistrationReportRequestSummary } from "../types/student-records";

const admissionsRunPermissions = [
  "ADMISSIONS_APPLICATION_REVIEW",
  "ADMISSIONS_CASE_READ",
  "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
  "ADMISSIONS_REPORT_EXPORT",
];
const summaryPermissions = [
  "APPLICATION_DEMAND",
  "EXECUTIVE_STATISTICS",
  "APPLICANT_REGISTERS",
  "SPECIAL_CATEGORY_REGISTERS",
  "SELECTION_SCHEDULES",
  "INTAKE_MOVEMENTS",
  "ADMISSIONS_ANALYSIS",
  "OFFER_LETTERS",
  "PAYMENTS_RECEIVED",
].map((code) => "ADMISSIONS_REPORT_" + code + "_READ");
export const taskSources = {
  imports: {
    label: "Imports",
    path: "/api/academic/catalogue-imports/jobs",
    permissions: catalogueImportPermissions,
  },
  reports: {
    label: "Admissions",
    path: reportEndpoints.reports,
    permissions: admissionsRunPermissions,
  },
  summaries: {
    label: "Admissions summaries",
    path: "/api/admissions/reports/jobs",
    permissions: summaryPermissions,
  },
  overview: {
    label: "Module reports",
    path: reportEndpoints.overview,
    permissions: [
      "CORE_AUDIT_READ",
      "CORE_AUTHORIZATION_ROLE_MANAGE",
      "CORE_AUTHORIZATION_ASSIGN",
      "CORE_USER_MANAGE",
      "CORE_WORKFLOW_MANAGE",
      "CORE_WORKFLOW_TASK",
      "CORE_REFERENCE_MANAGE",
      "ADMISSIONS_APPLICATION_REVIEW",
      "ADMISSIONS_SETUP_MANAGE",
      "NOTIFICATIONS_DEFAULTS_MANAGE",
      "STUDENT_RECORDS_REPORT_READ",
      "STUDENT_RECORDS_PROFILE_READ",
      "STUDENT_RECORDS_ADMISSION_CORRECTION_CONFIRM",
      "FINANCE_ADMISSION_CORRECTION_CONFIRM",
      "FINANCE_APPLICATION_PAYMENT_READ",
      "FINANCE_PAYMENT_DEFAULTS_MANAGE",
      "FINANCE_CLEARANCE_POLICY_READ",
      "FINANCE_FEE_CATALOGUE_READ",
      "FINANCE_FEE_STRUCTURE_READ",
      "FINANCE_STUDENT_DISCOUNT_READ",
      "FINANCE_BILLING_READ",
      "STUDENT_RECORDS_REGISTRATION_WINDOW_MANAGE",
      "STUDENT_RECORDS_REGISTRATION_WINDOW_APPROVE",
      "STUDENT_RECORDS_REGISTRATION_OVERRIDE_REQUEST",
      "STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE",
      "ASSESSMENT_RESULTS_COMPONENT_ROSTER_READ",
      "ASSESSMENT_RESULTS_CALCULATION_READ",
      "ASSESSMENT_RESULTS_DECISION_READ",
      "ASSESSMENT_RESULTS_BATCH_READ",
      "ASSESSMENT_RESULTS_PUBLISHED_RESULT_READ",
      "ASSESSMENT_RESULTS_AMENDMENT_READ",
      "EXAMS_RUN_READ",
      "EXAMS_INVIGILATION_READ",
      "ACCOMMODATION_OPERATION_READ",
      "DINING_OPERATION_READ",
      "FINANCE_STUDENT_ACCOUNT_READ",
      "FINANCE_COLLECTIONS_READ",
      "STUDENT_RECORDS_CONVERSION_MANAGE",
      "ASSESSMENT_RESULTS_OFFERING_READ",
      "EXAMS_SETUP_READ",
      "ACCOMMODATION_SETUP_READ",
      "DINING_SETUP_READ",
      "DOCUMENTS_OFFICIAL_READ",
      "NOTIFICATIONS_NOTIFICATION_READ",
      "COMMUNICATIONS_READ",
    ],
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
export function permittedTaskSources(
  hasPermission: (code: string) => boolean,
  hasPrefix?: (prefix: string) => boolean,
) {
  return (Object.keys(taskSources) as TaskSource[]).filter(
    (key) =>
      ((key !== "summaries" ||
        !(
          hasPermission("ADMISSIONS_APPLICATION_REVIEW") ||
          hasPermission("ADMISSIONS_REPORT_EXPORT")
        )) &&
        taskSources[key].permissions.some(hasPermission)) ||
      (key === "overview" &&
        (hasPrefix?.("ACADEMIC_SETUP_") ||
          hasPrefix?.("ACADEMIC_REGISTRATION_RULE_") ||
          (hasPermission("ADMISSIONS_CASE_READ") && hasPermission("ADMISSIONS_REPORT_EXPORT")))),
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
  _canExport: boolean,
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
    case "summaries": {
      const report = item as OutputJob & { label: string; reportCode: string };
      return {
        ...report,
        source,
        status: states[report.state],
        title: report.label,
        label: "Admissions report",
        to: {
          path:
            "/operations/admissions-reports/" +
            report.reportCode.toLowerCase().replaceAll("_", "-"),
          query: { job: report.id },
        },
      };
    }
    case "overview":
    case "reports": {
      const run = item as ReportRun;
      return {
        ...run,
        source,
        label: source === "overview" ? "Module report" : "Admissions report",
        status: states[run.state],
        to: reportPreview(source, run.id),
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
        to: reportPreview("registration", request.id),
        label: "Registration report",
        completed: state === "SUCCEEDED" ? 4 : state === "RUNNING" ? 2 : 0,
        total: 4,
        title: request.reportType
          .replaceAll("_", " ")
          .toLowerCase()
          .replace(/^./, (c) => c.toUpperCase()),
        state,
        status: states[state],
        createdAt: request.requestedAt,
        detail: request.failureReason ?? undefined,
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
