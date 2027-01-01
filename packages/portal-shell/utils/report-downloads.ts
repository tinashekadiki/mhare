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
