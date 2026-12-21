<script setup lang="ts">
// Author: Tinashe K
import { onUnmounted } from "vue";
import EmhareJobProgress from "@emhare/portal-shell/components/feedback/EmhareJobProgress.vue";
import type { ImportJob } from "@emhare/portal-shell/utils/import-jobs";
import { notifyTasksChanged } from "@emhare/portal-shell/utils/task-events";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
import { requestRegisterPage } from "@emhare/portal-shell/utils/register-page";

import type {
  AcademicSetupOverview,
  ProgrammeVersionSummary,
} from "@emhare/portal-shell/types/academic";
import {
  catalogueImportPermissions,
  type CatalogueTemplate,
  type CatalogueImportResult,
} from "../../utils/academic-catalogue-import";
definePageMeta({
  layout: "dashboard",
  requiredAnyPermissions: catalogueImportPermissions,
  breadcrumbLabel: "Import records",
  navigationSection: "/operations/academic-structure",
  key: (route) =>
    JSON.stringify([route.path, Object.entries(route.query).filter(([key]) => key !== "job")]),
});
const route = useRoute();
const queryValue = (field: string) => {
  const value = route.query[field];
  return typeof value === "string" ? value : "";
};
const requestedDataset = queryValue("dataset");
const unitId = queryValue("unitId");
const programmeId = queryValue("programmeId");
const versionId = queryValue("versionId");
const originatingScreen = queryValue("from");
const hasEntityScope = Boolean(unitId || programmeId || versionId);
const correction = requestedDataset === "programme-duration-corrections" && !hasEntityScope;
const correctionPreview = {
  path: "programme-duration-corrections",
  label: "programme durations",
  permission: "ACADEMIC_SETUP_PROGRAMME_UPDATE",
  columns: [
    "code",
    "name",
    "ownerCode",
    "previousMinimumYears",
    "previousMaximumYears",
    "minimumDurationYears",
    "maximumDurationYears",
  ],
  exampleCsv: "",
};
const rootImport = requestedDataset === "units" && queryValue("root") === "1" && !hasEntityScope;
const hierarchyImport =
  requestedDataset === "units" && queryValue("hierarchy") === "1" && !rootImport && !hasEntityScope;
const isModuleDataset = requestedDataset === "modules";
const ownedDataset = isModuleDataset || requestedDataset === "programmes";
const ownerCodeImport = ownedDataset && queryValue("byOwnerCode") === "1" && !hasEntityScope;
const allocationImport =
  requestedDataset === "curriculum-modules" && queryValue("byCodes") === "1" && !hasEntityScope;
const unitImport = Boolean(
  unitId &&
  !programmeId &&
  !versionId &&
  ["units", "modules", "programmes"].includes(requestedDataset),
);
const programmeImport = Boolean(
  !unitId &&
  programmeId &&
  ((requestedDataset === "programme-versions" && !versionId) ||
    (requestedDataset === "curriculum-modules" && versionId)),
);
const registerImports: Record<string, { label: string; path: string; tab: string }> = {
  "unit-types": {
    label: "Hierarchy levels",
    path: "/operations/academic-structure",
    tab: "unit-types",
  },
  "programme-levels": { label: "Programme levels", path: "/operations/programmes", tab: "levels" },
  "programme-types": { label: "Programme types", path: "/operations/programmes", tab: "types" },
};
const register =
  !hasEntityScope && Object.hasOwn(registerImports, requestedDataset)
    ? registerImports[requestedDataset]
    : undefined;
const hasImportContext =
  correction ||
  allocationImport ||
  ownerCodeImport ||
  hierarchyImport ||
  rootImport ||
  unitImport ||
  programmeImport ||
  Boolean(register);
const requiresTarget = unitImport || programmeImport;
const api = useEmhareApi(),
  auth = useEmhareAuth(),
  { confirmAction } = useEmhareConfirm();
const templates = ref<CatalogueTemplate[]>([]),
  file = ref<File>(),
  result = ref<ImportJob>(),
  activeAction = ref<"LOAD" | "PREVIEW" | "APPLY">(),
  message = ref("");
const jobsPath = "/api/academic/catalogue-imports/jobs";
const router = useRouter();
const jobId = ref("");
const job = ref<ImportJob>();
const readError = ref("");
const sample = ref<Record<string, string>[]>([]);
type Issue = NonNullable<CatalogueImportResult["errors"]>[number];
type Section = "errors" | "skipped";
function emptyIssuePage() {
  return { items: [] as Issue[], page: 1, size: 25, total: 0, pending: false, error: "" };
}
const issues = ref({ errors: emptyIssuePage(), skipped: emptyIssuePage() });
const sections: Section[] = ["errors", "skipped"];
const canSkip = computed(
  () => (hierarchyImport || ownerCodeImport || allocationImport) && result.value?.canSkip,
);
const canApply = computed(
  () =>
    result.value?.mode === "PREVIEW" &&
    result.value.rowCount > 0 &&
    !result.value.errorCount &&
    !!result.value.digest &&
    !result.value.appliedJobId,
);
let revision = 0;
let timer: ReturnType<typeof setTimeout> | undefined;
function stopPolling() {
  clearTimeout(timer);
  return ++revision;
}
onUnmounted(stopPolling);

function changeLink(id: string) {
  jobId.value = id;
  if (id !== queryValue("job"))
    void router.replace({ query: { ...route.query, job: id || undefined } });
}

function resetJob() {
  stopPolling();
  job.value = undefined;
  result.value = undefined;
  sample.value = [];
  issues.value = { errors: emptyIssuePage(), skipped: emptyIssuePage() };
  readError.value = "";
  activeAction.value = undefined;
  message.value = "";
}

function loadSample(page: number, size: number, params: Record<string, string>) {
  return requestRegisterPage<Record<string, string>>(api, jobsPath + "/" + jobId.value + "/rows", {
    ...params,
    section: "sample",
    page,
    size,
  });
}
async function loadIssues(section: Section, page: number, size: number) {
  const group = issues.value[section];
  if (group.pending) return;
  Object.assign(group, { pending: true, error: "", page, size, items: [] });
  try {
    const rows = await requestRegisterPage<Issue>(api, jobsPath + "/" + jobId.value + "/rows", {
      section,
      page: page - 1,
      size,
    });
    Object.assign(group, { items: rows.items, total: rows.totalElements });
  } catch (error) {
    group.error = api.errorMessage(error);
  } finally {
    group.pending = false;
  }
}

function matchesScope(item: ImportJob) {
  return (
    item.dataset === requestedDataset &&
    (item.scopeId ?? "") === (target.value?.id ?? "") &&
    Boolean(item.rootOnly) === rootImport &&
    (!versionId || item.programmeId === programmeId)
  );
}
async function track(id: string, ticket: number, submitted?: ImportJob) {
  try {
    const item =
      submitted ?? (await api.request<ImportJob>(jobsPath + "/" + encodeURIComponent(id)));
    if (ticket !== revision) return;
    if (item.id !== id || !matchesScope(item)) {
      message.value = "This job belongs to a different import destination. Open it from Tasks.";
      activeAction.value = undefined;
      return;
    }
    job.value = item;
    if (item.mode === "PREVIEW" && item.appliedJobId) {
      changeLink(item.appliedJobId);
      return await track(item.appliedJobId, ticket);
    }
    if (item.state === "QUEUED" || item.state === "RUNNING") {
      activeAction.value = item.mode;
      timer = setTimeout(() => void track(id, ticket), 1500);
      return;
    }
    notifyTasksChanged();
    if (item.state === "SUCCEEDED") {
      for (const section of sections)
        issues.value[section].total = section === "errors" ? item.errorCount : item.skippedCount;
      const [rows] = await Promise.all([
        item.sampleCount ? loadSample(0, 25, {}) : undefined,
        ...sections
          .filter((section) => issues.value[section].total > 0)
          .map((section) => loadIssues(section, 1, 25)),
      ]);
      if (ticket !== revision) return;
      sample.value = rows?.items ?? [];
      result.value = item;
    }
  } catch (error) {
    if (ticket !== revision) return;
    readError.value = api.errorMessage(error);
  }
  activeAction.value = undefined;
}
function resume(id: string) {
  resetJob();
  jobId.value = id;
  if (!id || !ready.value) return;
  activeAction.value = "LOAD";
  void track(id, revision);
}
watch(
  () => queryValue("job"),
  (id) => {
    if (id !== jobId.value && ready.value) {
      file.value = undefined;
      resume(id);
    }
  },
);
const busy = computed(() => Boolean(activeAction.value));
const maxCatalogueFileBytes = 512 * 1024;
interface CatalogueImportTarget {
  id: string;
  label: string;
  fields: Record<string, string>;
  unitId: string;
}
const target = ref<CatalogueImportTarget>();
const referenceCodes = ref({ programmeTypes: "", programmeLevels: "", academicUnits: "" });
const current = computed(() =>
  (correction ? [correctionPreview] : templates.value).find(
    (template) => template.path === requestedDataset && auth.hasPermission(template.permission),
  ),
);
const ready = computed(() => current.value && (!requiresTarget || target.value));
const importTitle = computed(() => {
  if (correction) return "Correct imported programme durations";
  if (allocationImport) return "Import curriculum allocations by code";
  if (ownerCodeImport)
    return isModuleDataset ? "Import Modules by owner code" : "Import programmes by owner code";
  if (hierarchyImport) return "Import by parent code";
  if (rootImport) return "Import top-level academic units";
  if (unitImport && requestedDataset === "units") return "Import child units";
  if (!hasImportContext) return "Choose an import destination";
  if (requestedDataset === "modules") return "Import Modules";
  if (requestedDataset === "curriculum-modules") return "Import curriculum Modules";
  return current.value ? `Import ${current.value.label.toLowerCase()}` : "Import records";
});
const base = useRuntimeConfig().app.baseURL.replace(/\/$/, "");
const returnDestination = computed(() => {
  const refresh = result.value?.mode === "APPLY" ? "1" : undefined;
  if (correction)
    return {
      label: "Back to Programmes",
      to: { path: "/operations/programmes", query: { refresh } },
    };
  const showDrafts = requestedDataset === "programme-versions" && refresh ? "1" : undefined;
  if (unitImport && originatingScreen === "unit-record") {
    return {
      label: "Back to academic unit",
      to: { path: `/operations/register-records/academic-units/${encodeURIComponent(unitId)}` },
    };
  }
  if (ownerCodeImport || (unitImport && ownedDataset && originatingScreen === requestedDataset)) {
    return {
      label: requestedDataset === "modules" ? "Back to Modules" : "Back to Programmes",
      to: {
        path: `/operations/${requestedDataset}`,
        query: { unitId: unitId || undefined, refresh },
      },
    };
  }
  if (allocationImport || (programmeImport && originatingScreen === "curriculum")) {
    return {
      label: "Back to Curriculum",
      to: {
        path: "/operations/curriculum",
        query: { programmeId: programmeId || undefined, versionId: versionId || undefined },
      },
    };
  }
  if (programmeImport && originatingScreen === "programme-record") {
    return {
      label: "Back to programme",
      to: {
        path: `/operations/records/programmes/${encodeURIComponent(programmeId)}`,
        query: { versionId: versionId || undefined, showDrafts },
      },
    };
  }
  if (programmeImport && versionId && originatingScreen === "version-record") {
    return {
      label: "Back to programme version",
      to: {
        path: `/operations/register-records/programme-versions/${encodeURIComponent(versionId)}`,
      },
    };
  }
  return {
    label: register ? `Back to ${register.label}` : "Back to Academic Structure",
    to: {
      path: register?.path ?? "/operations/academic-structure",
      query: {
        tab: register?.tab,
        unitId: target.value?.unitId || unitId || undefined,
        programmeId: programmeId || undefined,
        versionId: versionId || undefined,
        showDrafts,
        refresh,
      },
    },
  };
});
const exampleCsv = computed(() => {
  const template = current.value;
  if (!template || (!target.value && !rootImport && !ownerCodeImport && !allocationImport))
    return template?.exampleCsv ?? "";
  const fields = target.value?.fields ?? {};
  return (
    template.columns.join(",") +
    "\r\n" +
    template.columns.map((column) => fields[column] ?? "").join(",") +
    "\r\n"
  );
});

async function loadTarget(): Promise<CatalogueImportTarget> {
  if (unitImport) {
    const unit = (
      await requestRegisterPage<AcademicSetupOverview["academicUnits"][number]>(
        api,
        "academicUnits",
        { id: unitId, size: 1 },
      )
    ).items[0];
    if (!unit) throw new Error("The selected academic unit could not be found.");
    const parent = unit.parentId
      ? (
          await requestRegisterPage<AcademicSetupOverview["academicUnits"][number]>(
            api,
            "academicUnits",
            { id: unit.parentId, size: 1 },
          )
        ).items[0]
      : undefined;
    return {
      id: unit.id,
      unitId: unit.id,
      label: [parent?.name, `${unit.name} (${unit.code})`].filter(Boolean).join(" / "),
      fields: { [requestedDataset === "units" ? "parentCode" : "ownerCode"]: unit.code },
    };
  }
  if (programmeImport) {
    const programme = (
      await requestRegisterPage<AcademicSetupOverview["programmes"][number]>(api, "programmes", {
        id: programmeId,
        size: 1,
      })
    ).items[0];
    if (!programme) throw new Error("The selected programme could not be found.");
    const label = `${programme.name} (${programme.code})`;
    if (requestedDataset === "programme-versions" && !versionId) {
      return {
        id: programme.id,
        unitId: programme.owningAcademicUnitId,
        label,
        fields: { programmeCode: programme.code },
      };
    }
    if (requestedDataset === "curriculum-modules" && versionId) {
      const version = (
        await requestRegisterPage<ProgrammeVersionSummary>(api, "programmeVersions", {
          id: versionId,
          programmeId: programme.id,
          size: 1,
        })
      ).items[0];
      if (!version || version.status !== "DRAFT")
        throw new Error("Select a draft curriculum version to import Modules.");
      return {
        id: version.id,
        unitId: programme.owningAcademicUnitId,
        label: `${label} / ${version.versionCode}`,
        fields: { programmeCode: programme.code, versionCode: version.versionCode },
      };
    }
  }
  throw new Error("The selected dataset and import target do not match.");
}
async function loadTemplates() {
  if (!hasImportContext) return;
  const ticket = stopPolling();
  activeAction.value = "LOAD";
  message.value = "";
  target.value = undefined;
  try {
    templates.value = await api.request<CatalogueTemplate[]>(
      "/api/academic/catalogue-imports/templates",
    );
    if (requiresTarget && current.value) target.value = await loadTarget();
  } catch (e) {
    message.value = api.errorMessage(e);
  } finally {
    if (ticket === revision) activeAction.value = undefined;
  }
  if (ticket === revision && queryValue("job") && ready.value) resume(queryValue("job"));
}
onMounted(loadTemplates);
function selectFile(selectedFile: File | null | undefined) {
  if (busy.value) return;
  resetJob();
  changeLink("");
  file.value = undefined;
  if (!selectedFile) return;
  if (!/\.(csv|xlsx)$/i.test(selectedFile.name)) {
    message.value = "Choose a CSV or Excel (.xlsx) file.";
    return;
  }
  if (selectedFile.size > maxCatalogueFileBytes) {
    message.value = "Choose a file no larger than 512 KiB.";
    return;
  }
  file.value = selectedFile;
}
async function run(mode: "PREVIEW" | "APPLY", skip = false) {
  if (!current.value || !ready.value || busy.value) return;
  const preview = result.value;
  if (mode === "APPLY" ? !canApply.value : skip ? !canSkip.value : !file.value) return;
  const ticket = stopPolling();
  activeAction.value = mode;
  message.value = "";
  try {
    let path = jobsPath + "/" + current.value.path;
    let body: FormData | undefined;
    if (mode === "APPLY" && preview) {
      const confirmed = await confirmAction({
        title: correction
          ? "Correct these programme durations?"
          : "Import these catalogue records?",
        text: correction
          ? `Update only the minimum and maximum durations of ${preview.rowCount} programmes. Confirm that the original file contained years. Each change will be audited.`
          : `Create ${preview.rowCount} records in ${current.value.label}${target.value ? ` for ${target.value.label}` : ""}. Existing records will be preserved.${preview.skippedCount ? ` Skipped rows: ${preview.skippedCount}.` : ""}`,
        confirmButtonText: correction ? "Apply corrections" : "Import records",
      });
      if (ticket !== revision) return;
      if (!confirmed) {
        activeAction.value = undefined;
        return;
      }
      path =
        jobsPath +
        "/" +
        preview.id +
        "/apply?expectedDigest=" +
        encodeURIComponent(preview.digest!);
    } else if (skip && preview) {
      path = jobsPath + "/" + preview.id + "/skip";
    } else {
      body = new FormData();
      body.append("file", file.value!);
      if (target.value) body.append("scopeId", target.value.id);
      if (programmeId) body.append("programmeId", programmeId);
      if (rootImport) body.append("rootOnly", "true");
    }
    job.value = undefined;
    readError.value = "";
    result.value = undefined;
    issues.value = { errors: emptyIssuePage(), skipped: emptyIssuePage() };
    const queued = await api.request<ImportJob>(path, { method: "POST", body, retry: 0 });
    notifyTasksChanged();
    if (ticket !== revision) return;
    changeLink(queued.id);
    await track(queued.id, ticket, queued);
  } catch (error) {
    if (ticket !== revision) return;
    activeAction.value = undefined;
    message.value =
      api.errorMessage(error) +
      (mode === "APPLY" ? " Check your import in Tasks before submitting again." : "");
  }
}
</script>
<template>
  <UDashboardPanel
    ><template #header
      ><UDashboardNavbar :title="importTitle"
        ><template #leading><UDashboardSidebarCollapse /></template></UDashboardNavbar></template
    ><template #body>
      <div
        data-testid="catalogue-import-workspace"
        class="mx-auto w-full max-w-5xl space-y-3 p-3 sm:p-4"
      >
        <header v-if="!ready" class="space-y-2 text-sm">
          <p v-if="!hasImportContext" class="text-muted">
            Open the register or academic unit where the records belong and select its import
            action.
          </p>
          <a
            class="font-medium text-primary underline"
            :href="base + '/help?asset=college-setup-guide/guide.html'"
            >College setup and import guide</a
          >
        </header>
        <p
          v-if="message && !ready"
          role="alert"
          class="rounded border border-error/40 bg-error/5 p-3"
        >
          {{ message }}
        </p>
        <UButton
          v-if="hasImportContext && message && !ready && !busy"
          label="Reload templates"
          @click="loadTemplates"
        />
        <NuxtLink
          :to="returnDestination.to"
          class="inline-block font-medium text-primary underline"
        >
          {{ returnDestination.label }}
        </NuxtLink>
        <p v-if="templates.length && !current">
          This import dataset is unavailable for your staff role.
        </p>
        <section v-if="ready" class="emhare-panel space-y-3 p-4">
          <h2 class="text-lg font-semibold">1. Prepare the file</h2>
          <div v-if="correction" class="space-y-2 rounded-md bg-elevated p-3 text-sm">
            <p class="font-semibold">Use the original workbook only for rows entered in years.</p>
            <p>
              Keep the original <code>minimumDurationPeriods</code> and
              <code>maximumDurationPeriods</code> headers and values. For example, 3 was saved as
              1.5 years and will become 3 years. Remove rows that were already entered in semesters.
            </p>
            <p>
              Check the previous and proposed years below before applying. Records that already show
              the intended years are skipped. Review any mismatches individually. Only durations
              will change.
            </p>
          </div>
          <div v-else-if="target" class="rounded-md bg-elevated p-3 text-sm">
            <p class="font-semibold text-highlighted">{{ current?.label }} · {{ target.label }}</p>
            <p class="mt-1 text-muted">
              Every row must use
              <template v-for="(value, field) in target.fields" :key="field">
                <code class="ml-1">{{ field }}={{ value }}</code>
              </template>
            </p>
          </div>
          <div v-else-if="allocationImport" class="space-y-2 rounded-md bg-elevated p-3 text-sm">
            <p>
              Use one row per allocation. Match <code>programmeCode</code> and
              <code>versionCode</code> to an existing draft, then enter the active Module’s
              <code>moduleCode</code>. You can include multiple programmes and versions in one file.
            </p>
            <p>
              Each Module and <code>sortOrder</code> must be unique within its version. Use
              COMPULSORY, ELECTIVE or OPTIONAL for <code>moduleType</code>. You can leave
              <code>minimumMarkRequired</code> blank.
            </p>
          </div>
          <p v-else-if="hierarchyImport" class="text-sm text-muted">
            Enter each parent’s academic unit code in <code>parentCode</code>. The parent can
            already exist or appear anywhere in this file. Leave the field blank for top-level units
            only.
          </p>
          <p v-else-if="rootImport" class="text-sm text-muted">
            Leave <code>parentCode</code> blank for every top-level academic unit.
          </p>
          <div
            v-if="ownerCodeImport || requestedDataset === 'programmes'"
            class="space-y-3 rounded-md bg-elevated p-3 text-sm"
          >
            <p v-if="ownerCodeImport">
              Use one row per {{ isModuleDataset ? "Module" : "programme" }}. Enter the owning
              department’s academic unit code in <code>ownerCode</code>. Different rows can use
              different departments.
            </p>
            <p v-if="isModuleDataset">
              Enter the Module credits in <code>creditValue</code> and a whole number in
              <code>academicLevel</code>. New Modules are saved as drafts.
            </p>
            <template v-else>
              <p>
                Enter <code>minimumDurationYears</code> and <code>maximumDurationYears</code> in
                years, from 0.5 to 50 in half-year steps. Use 1.5 for 18 months. Download the latest
                template before uploading.
              </p>
              <p>
                Imported programme codes can have up to 12 characters. Enter the original code in
                <code>code</code>. Keep the <code>legacyProgrammeCode</code> column, but you can
                leave its cells blank. New programmes entered manually have a limit of 5 characters.
              </p>
              <p>
                Replace any example values in the template. Use the codes below for the programme
                type and level.
              </p>
              <div class="grid gap-3 sm:grid-cols-2">
                <div>
                  <h3 class="mb-1 font-semibold">Programme type · <code>typeCode</code></h3>
                  <EmhareRemoteSelect
                    class="w-full"
                    v-model="referenceCodes.programmeTypes"
                    aria-label="Programme type codes"
                    resource="programmeTypes"
                    :params="{ status: 'ACTIVE' }"
                    placeholder="Search by code or name"
                  />
                </div>
                <div>
                  <h3 class="mb-1 font-semibold">Programme level · <code>levelCode</code></h3>
                  <EmhareRemoteSelect
                    class="w-full"
                    v-model="referenceCodes.programmeLevels"
                    aria-label="Programme level codes"
                    resource="programmeLevels"
                    :params="{ status: 'ACTIVE' }"
                    placeholder="Search by code or name"
                  />
                </div>
              </div>
            </template>
            <details v-if="ownerCodeImport">
              <summary class="cursor-pointer font-semibold">
                Eligible departments · <code>ownerCode</code>
              </summary>
              <EmhareRemoteSelect
                class="w-full"
                v-model="referenceCodes.academicUnits"
                aria-label="Department codes"
                resource="academicUnits"
                :params="{ eligibleOwner: true }"
                placeholder="Search by code or name"
              />
            </details>
          </div>
          <div v-if="current" class="space-y-2">
            <p class="text-sm text-muted">
              Keep the template headers and column order. Use values only, with up to 2,000 data
              rows in one worksheet.
            </p>
            <div v-if="!correction" class="flex flex-wrap gap-x-4 gap-y-2 text-sm">
              <a
                class="font-medium text-primary underline"
                :download="current.path + '.csv'"
                :href="'data:text/csv;charset=utf-8,' + encodeURIComponent(exampleCsv)"
                >Download CSV template</a
              ><a
                class="font-medium text-primary underline"
                :download="current.path + '.xlsx'"
                :href="base + '/academic-import-templates/' + current.path + '.xlsx'"
                >Download Excel template</a
              >
              <a
                class="font-medium text-primary underline"
                :href="base + '/help?asset=college-setup-guide/guide.html'"
                >College setup and import guide</a
              >
            </div>
            <section class="mt-4 space-y-3 border-t border-default pt-4">
              <h2 class="text-lg font-semibold">
                2. Preview and {{ correction ? "correct" : "import" }}
              </h2>
              <div class="max-w-xl space-y-3">
                <UFormField label="Catalogue file" name="catalogueFile">
                  <UFileUpload
                    :model-value="file"
                    :label="
                      file
                        ? 'Choose a replacement or drop it here'
                        : 'Choose a file or drop it here'
                    "
                    description="CSV or Excel (.xlsx), up to 512 KiB"
                    variant="area"
                    layout="list"
                    color="primary"
                    accept=".csv,.xlsx"
                    aria-label="Catalogue file"
                    file-icon="i-lucide-file-spreadsheet"
                    :file-image="false"
                    :file-delete="{ disabled: busy }"
                    :disabled="busy"
                    reset
                    :ui="{
                      base: 'border-primary/40 bg-primary/5 p-2 hover:bg-primary/10',
                      wrapper: 'py-2',
                    }"
                    @update:model-value="selectFile"
                  />
                </UFormField>
                <p
                  v-if="message"
                  role="alert"
                  class="rounded-md border border-error/40 bg-error/5 px-3 py-2 text-sm"
                >
                  {{ message }}
                </p>
                <UButton
                  icon="i-lucide-eye"
                  label="Preview file"
                  :loading="activeAction === 'PREVIEW'"
                  :disabled="busy || !file"
                  @click="run('PREVIEW')"
                />
              </div>
            </section>
          </div>
        </section>
        <EmhareJobProgress
          v-if="job || readError"
          :state="readError ? 'failed' : (job?.state ?? 'idle')"
          :title="job?.mode === 'APPLY' ? 'Catalogue import' : 'Catalogue preview'"
          :completed="job?.completed"
          :total="job?.total"
          :detail="readError || job?.detail || job?.filename"
          :on-retry="readError ? () => resume(jobId) : undefined"
        />
        <p v-if="job && busy" class="text-sm text-muted">
          You can leave this page and return to the job from Tasks.
        </p>
        <section v-if="result && current" aria-live="polite" class="emhare-panel space-y-3 p-4">
          <h2 class="text-lg font-semibold">
            {{
              result.mode === "PREVIEW"
                ? "Preview complete"
                : correction
                  ? "Corrections complete"
                  : "Import complete"
            }}
          </h2>
          <p>
            {{ result.rowCount }} {{ current.label }}
            {{ result.mode === "PREVIEW" ? "validated. No records were saved." : "saved." }}
          </p>
          <template v-for="section in sections" :key="section">
            <component
              v-if="issues[section].total"
              :is="section === 'errors' ? 'div' : 'details'"
              :role="section === 'errors' ? 'alert' : undefined"
              class="space-y-2 rounded-md border p-3 text-sm"
              :class="section === 'errors' ? 'border-error/40' : 'border-default'"
            >
              <template v-if="section === 'errors'">
                <h3 class="font-semibold text-error">
                  {{ result.errorCount }} {{ result.errorCount === 1 ? "error" : "errors" }}
                </h3>
                <p>Resolve these errors before importing.</p>
              </template>
              <summary v-else class="cursor-pointer font-semibold">
                {{ result.skippedCount }} skipped ·
                {{
                  correction
                    ? "Already correct"
                    : allocationImport
                      ? "Existing allocations"
                      : "Existing codes"
                }}
              </summary>
              <div v-if="issues[section].error" class="text-error">
                {{ issues[section].error }}
                <UButton
                  label="Retry"
                  variant="link"
                  @click="loadIssues(section, issues[section].page, issues[section].size)"
                />
              </div>
              <ul class="max-h-72 space-y-1 overflow-auto" :aria-busy="issues[section].pending">
                <li
                  v-for="(issue, index) in issues[section].items"
                  :key="index"
                  class="break-words"
                >
                  <strong
                    >Row {{ issue.row
                    }}<template v-if="issue.code"> · {{ issue.code }}</template></strong
                  >
                  <template v-if="section === 'errors'"> — {{ issue.message }}</template>
                </li>
              </ul>
              <div
                v-if="issues[section].total > 25"
                class="flex flex-wrap items-center justify-between gap-2 border-t border-muted pt-2"
                data-emhare-pagination
              >
                <span
                  >{{ issues[section].total }} records · Page {{ issues[section].page }} of
                  {{ Math.ceil(issues[section].total / issues[section].size) }}</span
                >
                <USelect
                  :aria-label="section + ' per page'"
                  :items="[25, 50, 100].map((value) => ({ value, label: value + ' per page' }))"
                  :disabled="issues[section].pending"
                  :model-value="issues[section].size"
                  @update:model-value="loadIssues(section, 1, $event)"
                />
                <UPagination
                  :disabled="issues[section].pending"
                  :page="issues[section].page"
                  :items-per-page="issues[section].size"
                  :total="issues[section].total"
                  @update:page="loadIssues(section, $event, issues[section].size)"
                />
              </div>
              <div v-if="section === 'errors' && canSkip" class="space-y-2">
                <p>
                  <template v-if="allocationImport"
                    >Keep existing allocations unchanged and preview the remaining rows.</template
                  >
                  <template v-else>Skip rows whose codes already exist and preview again.</template>
                  <template v-if="hierarchyImport">
                    New units can still link to active parents in the catalogue.</template
                  >
                </p>
                <UButton
                  :label="allocationImport ? 'Skip existing allocations' : 'Skip existing codes'"
                  :disabled="busy"
                  @click="run('PREVIEW', true)"
                />
              </div>
            </component>
          </template>
          <p v-if="!result.errorCount && !result.rowCount">
            {{ correction ? "No durations to correct." : "No new records to import." }}
          </p>
          <EmharePaginatedTable
            :data="sample"
            :load-page="loadSample"
            :total-records="result.sampleCount"
            :columns="[
              { accessorKey: 'rowNumber', header: 'Row' },
              ...current.columns.map((column) => ({
                accessorKey: column,
                header: correction ? column.replace(/([A-Z])/g, ' $1').toLowerCase() : column,
              })),
            ]"
            v-if="result.sampleCount"
            :key="result.id"
            ><template #caption>{{
              result.mode === "PREVIEW" ? "Validated records" : "Imported records"
            }}</template></EmharePaginatedTable
          >
          <UButton
            v-if="canApply"
            :label="correction ? 'Apply corrections' : 'Import records'"
            :loading="activeAction === 'APPLY'"
            :disabled="busy"
            @click="run('APPLY')"
          />
        </section></div></template
  ></UDashboardPanel>
</template>
