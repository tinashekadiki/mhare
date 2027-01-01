// Author: Tinashe K
import { ref, getCurrentScope, onScopeDispose } from "vue";
import {
  reportEndpoints,
  reportPreview,
  type ReportRun,
  type ReportSource,
} from "../utils/report-downloads";
import { notifyTasksChanged } from "../utils/task-events";
export function useReportRuns() {
  let disposed = false;
  if (getCurrentScope())
    onScopeDispose(() => {
      disposed = true;
    });
  const api = useEmhareApi();
  const starting = ref(false),
    startError = ref("");

  async function generate(
    source: ReportSource,
    code: string,
    filters: Record<string, string | null> = {},
    onStarted?: (id: string) => void,
  ) {
    if (starting.value) return;
    starting.value = true;
    startError.value = "";
    try {
      const registration = source === "registration";
      const run = await api.request<Pick<ReportRun, "id">>(
        registration
          ? "/api/student-records/registration-reports/requests"
          : reportEndpoints[source] + "/" + encodeURIComponent(code),
        {
          method: "POST",
          retry: 0,
          body: registration ? { ...filters, reportType: code, outputFormat: "PDF" } : filters,
        },
      );
      onStarted?.(run.id);
      notifyTasksChanged();
      if (!disposed) await navigateTo(reportPreview(source, run.id));
    } catch (error) {
      startError.value = api.errorMessage(
        error,
        "Could not start the report. Check Tasks before retrying.",
      );
    } finally {
      starting.value = false;
    }
  }
  return { generate, starting, startError };
}
