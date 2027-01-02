<script setup lang="ts">
// Author: Tinashe K
import { ref, computed, nextTick, onMounted, onBeforeUnmount, watch } from "vue";
import type { PDFDocumentProxy, RenderTask, PDFDocumentLoadingTask } from "pdfjs-dist";
import {
  reportFormats,
  reportEndpoints,
  reportHome,
  reportPreview,
  runSteps,
  type ReportFormat,
  type ReportSource,
  type ReportRun,
} from "../../utils/report-downloads";
import { notifyTasksChanged } from "../../utils/task-events";
import type { RegistrationReportRequestSummary } from "../../types/student-records";
import EmhareReportSteps from "./EmhareReportSteps.vue";
import { useTableReports } from "../../composables/useTableReports";
const tables = useTableReports();
const props = defineProps<{ source: ReportSource; job: string }>();
const api = useEmhareApi();
const router = useRouter();
const run = ref<ReportRun>(),
  registration = ref<RegistrationReportRequestSummary>();
const failure = ref(""),
  downloadError = ref(""),
  busy = ref(false);
const ready = ref(false),
  dialog = ref(false),
  format = ref<ReportFormat>("pdf");
const page = ref(1),
  pages = ref(0),
  zoom = ref(100),
  canvas = ref<HTMLCanvasElement>();
const endpoint = reportEndpoints[props.source];
const path = endpoint + "/" + encodeURIComponent(props.job);
const home = computed(() => {
  if (!run.value) return "/operations";
  const code = run.value.code;
  if (props.source === "overview" && code.startsWith("table-"))
    return (
      tables?.drafts.get(props.job)?.home ?? tables?.catalogue.value[code]?.home ?? "/operations"
    );
  return reportHome(props.source, code);
});
function editFilters() {
  if (tables) tables.returning.value = tables.drafts.get(props.job);
}
const step = computed(() => (ready.value ? 5 : (run.value?.completed ?? 0)));
const showRows = computed(
  () => props.source === "reports" && /^[A-Z_]+$/.test(run.value?.code ?? ""),
);
let storedPdf: Blob | undefined,
  documentTask: PDFDocumentLoadingTask | undefined,
  viewer: PDFDocumentProxy | undefined,
  drawing: RenderTask | undefined;
let timer: ReturnType<typeof setTimeout>,
  generation = 0;
const controller = new AbortController();
const signal = controller.signal;
async function file(extension: ReportFormat) {
  const base =
    props.source === "registration"
      ? "/api/documents/" + encodeURIComponent(run.value!.documentId!) + "/registration-report"
      : path;
  const blob = await api.request<Blob>(base + "/" + extension, {
    responseType: "blob",
    signal,
    retry: 0,
  });
  if (!blob.size || /html|json/.test(blob.type)) throw Error("File unavailable");
  return blob;
}
async function paint() {
  if (!viewer) return;
  const version = ++generation;
  drawing?.cancel();
  try {
    const current = await viewer.getPage(page.value);
    await nextTick();
    if (signal.aborted || version !== generation || !canvas.value) return;
    const viewport = current.getViewport({ scale: Math.min(3, (1.8 * zoom.value) / 100) });
    const target = canvas.value;
    target.width = Math.ceil(viewport.width);
    target.height = Math.ceil(viewport.height);
    drawing = current.render({ canvas: target, viewport });
    await drawing.promise;
    if (signal.aborted || version !== generation) return;
    ready.value = true;
    target.parentElement?.scrollTo(0, 0);
  } catch {
    if (!signal.aborted && version === generation) {
      ready.value = false;
      failure.value = "Preview unavailable. Retry to reopen this report.";
    }
  }
}
watch([page, zoom], paint);
async function preview() {
  storedPdf = await file("pdf");
  const [pdf, worker] = await Promise.all([
    import("pdfjs-dist"),
    import("pdfjs-dist/build/pdf.worker.min.mjs?url"),
  ]);
  if (signal.aborted) return;
  pdf.GlobalWorkerOptions.workerSrc = worker.default;
  const data = new Uint8Array(await storedPdf.arrayBuffer());
  if (signal.aborted) return;
  documentTask = pdf.getDocument({ data });
  viewer = await documentTask.promise;
  pages.value = viewer.numPages;
  await paint();
}
async function check() {
  clearTimeout(timer);
  if (signal.aborted) return;
  failure.value = "";
  try {
    if (props.source === "registration") {
      const entry = await api.request<RegistrationReportRequestSummary>(path, { signal });
      registration.value = entry;
      const state = (
        {
          REQUESTED: "QUEUED",
          GENERATING: "RUNNING",
          COMPLETED: "SUCCEEDED",
          FAILED: "FAILED",
        } as const
      )[entry.status];
      run.value = {
        id: entry.id,
        code: entry.reportType,
        title: entry.reportType
          .toLowerCase()
          .replaceAll("_", " ")
          .replace(/^./, (c) => c.toUpperCase()),
        state,
        completed: state === "SUCCEEDED" ? 4 : state === "RUNNING" ? 2 : 0,
        total: 4,
        createdAt: entry.requestedAt,
        filename: entry.reportType.toLowerCase().replaceAll("_", "-"),
        documentId: entry.generatedDocumentId ?? undefined,
        detail: entry.failureReason ?? undefined,
      };
    } else run.value = await api.request<ReportRun>(path, { signal });
    if (signal.aborted) return;
    if (run.value.id !== props.job) throw Error("Mismatched report");
    if (run.value.state === "SUCCEEDED") {
      if (props.source === "registration" && !run.value.documentId)
        throw Error("Missing report document");
      notifyTasksChanged();
      await preview();
    } else if (run.value.state === "FAILED") {
      notifyTasksChanged();
      failure.value = run.value.detail || "Report generation failed.";
    } else timer = setTimeout(check, 1500);
  } catch (error) {
    if (!signal.aborted)
      failure.value = api.errorMessage(
        error,
        "Could not open the saved report. Check your access or generate a new report if it expired.",
      );
  }
}
async function retry() {
  if (busy.value) return;
  busy.value = true;
  try {
    if (run.value?.state !== "FAILED") {
      await documentTask?.destroy();
      viewer = undefined;
      pages.value = 0;
      await check();
      return;
    }
    const old = registration.value;
    const scope = old ? JSON.parse(old.scopeJson) : {};
    const result = await api.request<{ id: string }>(
      old ? "/api/student-records/registration-reports/requests" : path + "/retry",
      {
        method: "POST",
        retry: 0,
        body: old
          ? {
              academicPeriodId: scope.academicPeriodId,
              programmeId: scope.programmeId,
              academicUnitId: scope.academicUnitId,
              moduleId: scope.moduleId,
              reportType: old.reportType,
              outputFormat: "PDF",
            }
          : undefined,
      },
    );
    notifyTasksChanged();
    if (!signal.aborted) await router.replace(reportPreview(props.source, result.id));
  } catch (error) {
    failure.value = api.errorMessage(error, "Could not retry. Check Tasks.");
  } finally {
    busy.value = false;
  }
}
async function download() {
  if (!ready.value || busy.value) return;
  busy.value = true;
  downloadError.value = "";
  try {
    const chosen = format.value;
    const blob = chosen === "pdf" ? storedPdf! : await file(chosen);
    if (signal.aborted) return;
    const link = document.createElement("a");
    link.href = URL.createObjectURL(blob);
    link.download = (run.value?.filename || "report") + "." + chosen;
    link.click();
    setTimeout(() => URL.revokeObjectURL(link.href), 60000);
    dialog.value = false;
  } catch (error) {
    downloadError.value = api.errorMessage(error, "Could not retrieve this file. Please retry.");
  } finally {
    busy.value = false;
  }
}
onMounted(check);
onBeforeUnmount(() => {
  controller.abort();
  clearTimeout(timer);
  drawing?.cancel();
  void documentTask?.destroy();
});
</script>
<template>
  <UDashboardPanel>
    <template #header
      ><UDashboardNavbar :title="run?.title || 'Report'"
        ><template #right
          ><EmhareReportSteps :step="dialog ? 2 : ready ? 1 : 0" /></template></UDashboardNavbar
    ></template>
    <template #body>
      <section class="emhare-panel overflow-hidden" aria-label="Report preview">
        <div class="flex flex-wrap items-center gap-2 border-b border-default px-4 py-3">
          <UButton
            :to="home"
            icon="i-lucide-arrow-left"
            color="primary"
            variant="ghost"
            label="Edit filters"
            @click="editFilters"
          />
          <span v-if="run" class="text-xs text-muted"
            >{{
              new Date(run.createdAt).toLocaleString("en-GB", {
                dateStyle: "medium",
                timeStyle: "short",
                timeZone: "Africa/Harare",
              })
            }}
            CAT</span
          >
          <div class="flex-1" />
          <template v-if="ready">
            <UButton
              v-if="showRows"
              label="View rows"
              color="neutral"
              variant="ghost"
              :to="{ path: home, query: { job: job } }"
            />
            <div class="flex items-center gap-1 text-sm tabular-nums">
              <UButton
                icon="i-lucide-chevron-left"
                aria-label="Previous page"
                :disabled="page <= 1"
                variant="outline"
                color="neutral"
                @click="page--"
              />
              <span class="px-1">{{ page }} / {{ pages }}</span>
              <UButton
                icon="i-lucide-chevron-right"
                aria-label="Next page"
                :disabled="page >= pages"
                variant="outline"
                color="neutral"
                @click="page++"
              />
            </div>
            <div class="flex items-center gap-1 text-sm tabular-nums">
              <UButton
                icon="i-lucide-minus"
                aria-label="Zoom out"
                :disabled="zoom <= 50"
                variant="outline"
                color="neutral"
                @click="zoom -= 25"
              />
              <span class="px-1">{{ zoom }}%</span>
              <UButton
                icon="i-lucide-plus"
                aria-label="Zoom in"
                :disabled="zoom >= 250"
                variant="outline"
                color="neutral"
                @click="zoom += 25"
              />
            </div>
            <UButton
              icon="i-lucide-download"
              label="Download"
              @click="
                downloadError = '';
                dialog = true;
              "
            />
          </template>
        </div>
        <div v-if="failure" role="alert" class="space-y-3 p-6">
          <p>{{ failure }}</p>
          <UButton label="Retry" :loading="busy" @click="retry" />
        </div>
        <div v-else-if="!ready" class="mx-auto max-w-xl space-y-4 px-5 py-12">
          <div class="flex justify-between text-sm font-semibold" role="status">
            <span>{{ runSteps[step] }}</span
            ><span>{{ step }} / 5</span>
          </div>
          <progress
            aria-label="Report progress"
            :value="step"
            max="5"
            class="h-2 w-full accent-primary"
          />
          <UButton
            label="Run in background"
            color="neutral"
            variant="outline"
            :to="home"
            icon="i-lucide-list-checks"
          />
        </div>
        <div v-show="ready" class="h-[calc(100dvh-13rem)] min-h-96 overflow-auto bg-elevated p-4">
          <canvas
            ref="canvas"
            :aria-label="'Report page ' + page"
            class="mx-auto block max-w-none bg-white shadow-md"
            :style="{ width: zoom + '%' }"
          />
        </div>
      </section>
      <UModal v-model:open="dialog" title="Download report" :description="run?.title">
        <template #body>
          <fieldset class="space-y-2">
            <legend class="sr-only">Download format</legend>
            <label
              v-for="item in reportFormats"
              :key="item.value"
              class="flex cursor-pointer items-center gap-3 rounded-lg border p-3 font-medium"
              :class="item.value === format ? 'border-primary bg-primary/5' : 'border-default'"
              ><input
                v-model="format"
                type="radio"
                name="format"
                class="accent-primary"
                :value="item.value"
                :disabled="busy"
              />{{ item.label
              }}<span class="ml-auto text-sm text-muted">.{{ item.value }}</span></label
            >
          </fieldset>
          <p v-if="downloadError" class="mt-3 text-error" role="alert">{{ downloadError }}</p>
        </template>
        <template #footer
          ><div class="flex w-full justify-end gap-2">
            <UButton
              color="neutral"
              variant="outline"
              label="Cancel"
              :disabled="busy"
              @click="dialog = false"
            /><UButton
              label="Download"
              icon="i-lucide-download"
              :loading="busy"
              @click="download"
            /></div
        ></template>
      </UModal>
    </template>
  </UDashboardPanel>
</template>
