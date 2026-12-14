<script setup lang="ts">
// Author: Tinashe K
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
  key: (route) => route.fullPath,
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
const scoped = Boolean(unitId || programmeId || versionId);
const api = useEmhareApi(),
  auth = useEmhareAuth(),
  { confirmAction } = useEmhareConfirm();
const templates = ref<CatalogueTemplate[]>([]),
  selectedPath = ref(""),
  file = ref<File>(),
  result = ref<CatalogueImportResult>(),
  busy = ref(false),
  message = ref("");
interface CatalogueImportTarget {
  id: string;
  label: string;
  fields: Record<string, string>;
  unitId: string;
}
const target = ref<CatalogueImportTarget>();
const available = computed(() => templates.value.filter((t) => auth.hasPermission(t.permission)));
const current = computed(() => available.value.find((t) => t.path === selectedPath.value));
const base = useRuntimeConfig().app.baseURL.replace(/\/$/, "");
const returnTo = computed(() => ({
  path: "/operations/academic-structure",
  query: {
    unitId: target.value?.unitId || unitId || undefined,
    programmeId: programmeId || undefined,
    versionId: versionId || undefined,
    showDrafts:
      requestedDataset === "programme-versions" && result.value?.mode === "APPLY" ? "1" : undefined,
    refresh: result.value?.mode === "APPLY" ? "1" : undefined,
  },
}));
const exampleCsv = computed(() => {
  const template = current.value;
  if (!template || !target.value) return template?.exampleCsv ?? "";
  const fields = target.value.fields;
  return (
    template.columns.join(",") +
    "\r\n" +
    template.columns.map((column) => fields[column] ?? "").join(",") +
    "\r\n"
  );
});

async function loadTarget(): Promise<CatalogueImportTarget> {
  const overview = await api.request<AcademicSetupOverview>("/api/academic/overview");
  if (
    ["units", "modules", "programmes"].includes(requestedDataset) &&
    unitId &&
    !programmeId &&
    !versionId
  ) {
    const unit = overview.academicUnits.find(({ id }) => id === unitId);
    if (!unit) throw new Error("The selected academic unit could not be found.");
    const parent = overview.academicUnits.find(({ id }) => id === unit.parentId);
    return {
      id: unit.id,
      unitId: unit.id,
      label: [parent?.name, `${unit.name} (${unit.code})`].filter(Boolean).join(" / "),
      fields: { [requestedDataset === "units" ? "parentCode" : "ownerCode"]: unit.code },
    };
  }
  if (
    !unitId &&
    programmeId &&
    (requestedDataset === "programme-versions" || requestedDataset === "curriculum-modules")
  ) {
    const programme = overview.programmes.find(({ id }) => id === programmeId);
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
      const versions = await api.request<ProgrammeVersionSummary[]>(
        `/api/academic/programmes/${programme.id}/versions`,
      );
      const version = versions.find(({ id }) => id === versionId);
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
  busy.value = true;
  message.value = "";
  target.value = undefined;
  try {
    templates.value = await api.request<CatalogueTemplate[]>(
      "/api/academic/catalogue-imports/templates",
    );
    const requestedTemplate = available.value.find(({ path }) => path === requestedDataset);
    selectedPath.value = scoped
      ? (requestedTemplate?.path ?? "")
      : (requestedTemplate?.path ?? available.value[0]?.path ?? "");
    if (scoped && requestedTemplate) target.value = await loadTarget();
  } catch (e) {
    message.value = api.errorMessage(e);
  } finally {
    busy.value = false;
  }
}
onMounted(loadTemplates);
function reset() {
  file.value = undefined;
  result.value = undefined;
  message.value = "";
}
function selectFile(event: Event) {
  file.value = (event.target as HTMLInputElement).files?.[0];
  result.value = undefined;
  message.value = "";
}
async function run(mode: "PREVIEW" | "APPLY") {
  if (!current.value || !file.value || busy.value || (scoped && !target.value)) return;
  const preview = result.value;
  busy.value = true;
  message.value = "";
  try {
    if (
      mode === "APPLY" &&
      (preview?.mode !== "PREVIEW" ||
        !(await confirmAction({
          title: "Import these catalogue records?",
          text: `Create ${preview.rowCount} records in ${current.value.label}${target.value ? ` for ${target.value.label}` : ""}. Existing records will be preserved.`,
          confirmButtonText: "Import records",
        })))
    )
      return;
    const form = new FormData();
    form.append("file", file.value);
    form.append("mode", mode);
    if (target.value) form.append("scopeId", target.value.id);
    if (mode === "APPLY" && preview) form.append("expectedDigest", preview.digest);
    result.value = await api.request<CatalogueImportResult>(
      "/api/academic/catalogue-imports/" + current.value.path,
      { method: "POST", body: form, retry: 0 },
    );
  } catch (e) {
    result.value = undefined;
    message.value = api.errorMessage(e);
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <UDashboardPanel
    ><template #header
      ><UDashboardNavbar title="Academic catalogue imports"
        ><template #leading><UDashboardSidebarCollapse /></template></UDashboardNavbar></template
    ><template #body>
      <div
        data-testid="catalogue-import-workspace"
        class="mx-auto w-full max-w-5xl space-y-5 p-4 sm:p-6"
      >
        <header>
          <h2 class="text-2xl font-semibold text-highlighted">Import college records</h2>
          <p class="mt-1 text-muted">
            Create academic records from a CSV file or Excel workbook. Preview before saving.
            Existing records are never replaced.
          </p>
          <a
            class="font-medium text-primary underline"
            :href="base + '/help?asset=college-setup-guide/guide.html'"
            >College setup and import guide</a
          >
        </header>
        <p v-if="message" role="alert" class="rounded border border-error/40 bg-error/5 p-3">
          {{ message }}
        </p>
        <UButton
          v-if="!templates.length && !busy"
          label="Reload templates"
          @click="loadTemplates"
        />
        <NuxtLink
          v-if="scoped || requestedDataset === 'units'"
          :to="returnTo"
          class="inline-block font-medium text-primary underline"
        >
          Back to Academic Structure
        </NuxtLink>
        <p v-if="templates.length && (scoped ? !current : !available.length)">
          {{
            scoped
              ? "This import dataset is unavailable for your staff role."
              : "Your staff role has no catalogue creation permissions."
          }}
        </p>
        <section
          v-if="available.length && (!scoped || target)"
          class="space-y-4 rounded-lg border border-default p-4"
        >
          <h2 class="text-lg font-semibold">1. Prepare the file</h2>
          <div v-if="target" class="rounded-md bg-elevated p-3 text-sm">
            <p class="font-semibold text-highlighted">{{ current?.label }} · {{ target.label }}</p>
            <p class="mt-1 text-muted">
              Every row must use
              <template v-for="(value, field) in target.fields" :key="field">
                <code class="ml-1">{{ field }}={{ value }}</code>
              </template>
            </p>
          </div>
          <label v-else class="block"
            >Dataset
            <select
              v-model="selectedPath"
              :disabled="busy"
              class="ml-2 rounded border border-default bg-default p-2"
              @change="reset"
            >
              <option v-for="t in available" :key="t.path" :value="t.path">{{ t.label }}</option>
            </select></label
          >
          <div v-if="current" class="space-y-3">
            <p>
              Download a template and fill in your records. Keep the header and column order. Use
              one worksheet, up to 500 data rows and 512 KiB. Use values only. Enter parent units
              before their children.
            </p>
            <div class="flex flex-wrap gap-4">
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
            </div>
            <h2 class="pt-2 text-lg font-semibold">2. Preview and import</h2>
            <label class="block"
              >Catalogue file
              <input
                :key="selectedPath"
                type="file"
                accept=".csv,.xlsx"
                :disabled="busy"
                class="block py-2"
                @change="selectFile"
            /></label>
            <UButton label="Preview file" :disabled="busy || !file" @click="run('PREVIEW')" />
          </div>
        </section>
        <section
          v-if="result && current"
          aria-live="polite"
          class="space-y-3 rounded-lg border border-default p-4"
        >
          <h2 class="text-lg font-semibold">
            {{ result.mode === "PREVIEW" ? "Preview complete" : "Import complete" }}
          </h2>
          <p>
            {{ result.rowCount }} {{ current.label }}
            {{ result.mode === "PREVIEW" ? "validated. No records were saved." : "saved." }}
          </p>
          <div class="overflow-auto">
            <table class="w-full text-left text-sm">
              <caption class="text-left text-muted">
                First five file records
              </caption>
              <thead>
                <tr>
                  <th v-for="c in current.columns" :key="c" class="p-2">{{ c }}</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="(r, i) in result.sample" :key="i">
                  <td v-for="c in current.columns" :key="c" class="border-t border-default p-2">
                    {{ r[c] }}
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <UButton
            v-if="result.mode === 'PREVIEW'"
            label="Import records"
            :disabled="busy"
            @click="run('APPLY')"
          />
        </section></div></template
  ></UDashboardPanel>
</template>
