// Author: Tinashe K
export type ReportFormat = "csv" | "xlsx" | "pdf";
export const reportFormats: { label: string; value: ReportFormat }[] = [
  { label: "CSV", value: "csv" },
  { label: "Excel", value: "xlsx" },
  { label: "PDF", value: "pdf" },
];

// Progress advances on observed transitions only. Synchronous reports skip the queue.
export const reportStages = {
  starting: [0, "Starting"],
  queued: [1, "Queued"],
  running: [2, "Generating"],
  preview: [3, "Loading preview"],
  downloading: [3, "Retrieving file"],
  ready: [4, "Preview ready"],
  complete: [4, "File ready"],
  failed: [0, "Failed"],
} as const;

export type ReportPhase = keyof typeof reportStages;

export function reportPhase(state: string): ReportPhase {
  switch (state) {
    case "REQUESTED":
    case "QUEUED":
      return "queued";
    case "GENERATING":
    case "RUNNING":
      return "running";
    case "SUCCEEDED":
    case "COMPLETED":
      return "preview";
    case "FAILED":
      return "failed";
    default:
      return "starting";
  }
}

export const reportEndpoints = {
  reports: "/api/admissions/reports/runs",
  overview: "/api/reports/runs",
  registration: "/api/student-records/registration-reports/jobs",
} as const;
export type ReportSource = keyof typeof reportEndpoints;
export type ReportRun = {
  id: string;
  code: string;
  title: string;
  state: "QUEUED" | "RUNNING" | "FAILED" | "SUCCEEDED";
  completed: number;
  total: number;
  createdAt: string;
  detail?: string;
  filename?: string;
  documentId?: string;
};
export function reportPreview(source: ReportSource, job: string) {
  return { path: "/operations/report-preview", query: { source, job } };
}
export function reportHome(source: ReportSource, code: string) {
  if (source === "registration") return "/operations/registration-reports";
  if (source === "overview")
    return (
      "/operations/module-reports/" +
      (["payments", "balances"].includes(code) ? "finance?report=" + code : code)
    );
  if (code === "selection") return "/operations/admissions/faculty-selection";
  if (code === "outcomes") return "/operations/admissions/outcomes-report";
  return (
    "/operations/admissions-reports/" +
    (code === "detailed" ? "applicant-registers" : code.toLowerCase().replaceAll("_", "-"))
  );
}
export const runSteps = [
  "Queued",
  "Preparing records",
  "Preparing files",
  "Finishing report",
  "Loading preview",
  "Preview ready",
];
