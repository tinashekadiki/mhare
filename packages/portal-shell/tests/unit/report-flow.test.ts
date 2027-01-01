// Author: Tinashe K
import { it, expect } from "vitest";
import { backgroundTask } from "../../utils/background-tasks";
it("routes saved reports through preview without download shortcuts", () => {
  for (const source of ["reports", "registration", "overview"] as const) {
    const result = backgroundTask(
      source,
      {
        id: "a",
        reportCode: "APPLICATION_DEMAND",
        code: "finance",
        state: "SUCCEEDED",
        reportType: "ENROLMENT",
        status: "COMPLETED",
        generatedDocumentId: "a",
        outputFormat: "PDF",
      },
      true,
      false,
    );
    expect(result.file).toBeUndefined();
    expect(result).not.toHaveProperty("exportPath");
    expect(result.to).toBeDefined();
  }
});
it("opens a read-only summary on the paged screen without file actions", () => {
  const summary = backgroundTask(
    "summaries",
    { id: "saved", state: "SUCCEEDED", reportCode: "APPLICATION_DEMAND", label: "Demand" },
    false,
    false,
  );
  expect(summary.to).toEqual({
    path: "/operations/admissions-reports/application-demand",
    query: { job: "saved" },
  });
  expect(summary.file).toBeUndefined();
});
