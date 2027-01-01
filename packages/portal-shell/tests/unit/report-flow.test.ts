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
