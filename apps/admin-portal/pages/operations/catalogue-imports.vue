<script setup lang="ts">
// Author: Tinashe K
import { catalogueOwnerOptions } from "@emhare/portal-shell/utils/academic-catalogue-owners";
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
  result = ref<CatalogueImportResult>(),
  activeAction = ref<"LOAD" | "PREVIEW" | "APPLY">(),
  message = ref("");
const skipExistingCodes = ref(false);
const errors = computed(() => result.value?.errors ?? []);
const skipped = computed(() => result.value?.skipped ?? []);
const canSkip = computed(
  () =>
    (hierarchyImport || ownerCodeImport || allocationImport) &&
    errors.value.some((issue) => issue.existingCode),
);
const canApply = computed(
  () => result.value?.mode === "PREVIEW" && result.value.rowCount > 0 && !errors.value.length,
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
const catalogueOverview = ref<AcademicSetupOverview>();
const eligibleOwners = computed(() => catalogueOwnerOptions(catalogueOverview.value ?? null));
const activeTypes = computed(() =>
  catalogueOverview.value?.programmeTypes.filter((type) => type.status === "ACTIVE"),
);
const activeLevels = computed(() =>
  catalogueOverview.value?.programmeLevels.filter((level) => level.status === "ACTIVE"),
);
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

async function loadTarget(overview: AcademicSetupOverview): Promise<CatalogueImportTarget> {
  if (unitImport) {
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
  if (programmeImport) {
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
  if (!hasImportContext) return;
  activeAction.value = "LOAD";
  message.value = "";
  target.value = undefined;
  try {
    templates.value = await api.request<CatalogueTemplate[]>(
      "/api/academic/catalogue-imports/templates",
    );
    if ((requiresTarget || ownerCodeImport) && current.value) {
      const overview = await api.request<AcademicSetupOverview>("/api/academic/overview");
      if (ownerCodeImport || requestedDataset === "programmes") catalogueOverview.value = overview;
      if (requiresTarget) target.value = await loadTarget(overview);
    }
  } catch (e) {
    message.value = api.errorMessage(e);
  } finally {
    activeAction.value = undefined;
  }
}
onMounted(loadTemplates);
function selectFile(selectedFile: File | null | undefined) {
  if (busy.value) return;
  file.value = undefined;
  result.value = undefined;
  message.value = "";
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
  if (!current.value || !ready.value || !file.value || busy.value) return;
  if (mode === "PREVIEW") skipExistingCodes.value = skip;
  const preview = result.value;
  activeAction.value = mode;
  message.value = "";
  try {
    if (
      mode === "APPLY" &&
      (!preview ||
        !canApply.value ||
        !(await confirmAction({
          title: correction
            ? "Correct these programme durations?"
            : "Import these catalogue records?",
          text: correction
            ? `Update only the minimum and maximum durations of ${preview.rowCount} programmes. Confirm that the original file contained years. Each change will be audited.`
            : `Create ${preview.rowCount} records in ${current.value.label}${target.value ? ` for ${target.value.label}` : ""}. Existing records will be preserved.${skipped.value.length ? " Skipped rows: " + skipped.value.length + "." : ""}`,
          confirmButtonText: correction ? "Apply corrections" : "Import records",
        })))
    )
      return;
    const form = new FormData();
    form.append("file", file.value);
    form.append("mode", mode);
    if (target.value) form.append("scopeId", target.value.id);
    if (skipExistingCodes.value) form.append("skipExistingCodes", "true");
    if (rootImport) form.append("rootOnly", "true");
    if (mode === "APPLY" && preview) form.append("expectedDigest", preview.digest);
    result.value = await api.request<CatalogueImportResult>(
      "/api/academic/catalogue-imports/" + current.value.path,
      { method: "POST", body: form, retry: 0 },
    );
  } catch (e) {
    result.value = undefined;
    message.value = api.errorMessage(e);
  } finally {
    activeAction.value = undefined;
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
          <div v-if="catalogueOverview" class="space-y-3 rounded-md bg-elevated p-3 text-sm">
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
                  <ul class="space-y-1">
                    <li v-for="type in activeTypes" :key="type.id">
                      <code class="font-semibold text-primary">{{ type.code }}</code> ·
                      {{ type.name }}
                    </li>
                  </ul>
                </div>
                <div>
                  <h3 class="mb-1 font-semibold">Programme level · <code>levelCode</code></h3>
                  <ul class="space-y-1">
                    <li v-for="level in activeLevels" :key="level.id">
                      <code class="font-semibold text-primary">{{ level.code }}</code> ·
                      {{ level.name }}
                    </li>
                  </ul>
                </div>
              </div>
            </template>
            <details v-if="ownerCodeImport">
              <summary class="cursor-pointer font-semibold">
                Eligible departments · <code>ownerCode</code> ({{ eligibleOwners.length }})
              </summary>
              <ul class="mt-2 max-h-56 space-y-1 overflow-auto">
                <li v-for="owner in eligibleOwners" :key="owner.value">{{ owner.label }}</li>
              </ul>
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
          <div v-if="errors.length" class="space-y-2 rounded-md border border-error/40 p-3 text-sm">
            <h3 class="font-semibold text-error">
              {{ errors.length }} {{ errors.length === 1 ? "error" : "errors" }}
            </h3>
            <p>Resolve these errors before importing.</p>
            <EmharePaginatedCollection
              :items="errors"
              :show-pagination="errors.length > 25"
              v-slot="{ items }"
            >
              <ul class="max-h-72 space-y-1 overflow-auto">
                <li v-for="issue in items" :key="issue.row" class="break-words">
                  <strong
                    >Row {{ issue.row
                    }}<template v-if="issue.code"> · {{ issue.code }}</template></strong
                  >
                  — {{ issue.message }}
                </li>
              </ul>
            </EmharePaginatedCollection>
            <div v-if="canSkip" class="space-y-2">
              <p>
                <template v-if="allocationImport"
                  >Keep existing allocations unchanged and preview the remaining rows.</template
                >
                <template v-else>Skip rows whose codes already exist and preview again.</template>
                <template v-if="hierarchyImport"
                  >New units can still link to active parents in the catalogue.</template
                >
              </p>
              <UButton
                :label="allocationImport ? 'Skip existing allocations' : 'Skip existing codes'"
                :disabled="busy"
                @click="run('PREVIEW', true)"
              />
            </div>
          </div>
          <details v-if="skipped.length" class="rounded-md border border-default p-3 text-sm">
            <summary class="cursor-pointer font-semibold">
              {{ skipped.length }} skipped ·
              {{
                correction
                  ? "Already correct"
                  : allocationImport
                    ? "Existing allocations"
                    : "Existing codes"
              }}
            </summary>
            <EmharePaginatedCollection
              :items="skipped"
              :show-pagination="skipped.length > 25"
              v-slot="{ items }"
            >
              <ul class="mt-2 max-h-52 overflow-auto">
                <li v-for="issue in items" :key="issue.row">
                  Row {{ issue.row }} · {{ issue.code }}
                </li>
              </ul>
            </EmharePaginatedCollection>
          </details>
          <p v-if="!errors.length && !result.rowCount">
            {{ correction ? "No durations to correct." : "No new records to import." }}
          </p>
          <EmharePaginatedCollection
            v-if="result.sample.length"
            :items="result.sample"
            v-slot="{ items }"
          >
            <div class="overflow-x-auto">
              <table class="w-full text-left text-sm">
                <caption class="pb-2 text-left font-semibold">
                  {{
                    result.mode === "PREVIEW" ? "Validated records" : "Imported records"
                  }}
                </caption>
                <thead class="bg-elevated">
                  <tr>
                    <th scope="col" class="p-2">Row</th>
                    <th scope="col" v-for="column in current.columns" :key="column" class="p-2">
                      {{ correction ? column.replace(/([A-Z])/g, " $1").toLowerCase() : column }}
                    </th>
                  </tr>
                </thead>
                <tbody>
                  <tr
                    v-for="row in items"
                    :key="row.rowNumber"
                    class="border-t border-default align-top"
                  >
                    <th scope="row" class="p-2 text-muted">{{ row.rowNumber }}</th>
                    <td
                      v-for="column in current.columns"
                      :key="column"
                      class="max-w-96 break-words p-2"
                    >
                      {{ row[column] }}
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
          </EmharePaginatedCollection>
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
