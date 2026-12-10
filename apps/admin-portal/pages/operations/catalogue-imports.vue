<script setup lang="ts">
// Author: Tinashe K
import {
  catalogueImportPermissions,
  type CatalogueTemplate,
  type CatalogueImportResult,
} from "../../utils/academic-catalogue-import";
definePageMeta({ layout: "dashboard", requiredAnyPermissions: catalogueImportPermissions });
const api = useEmhareApi(),
  auth = useEmhareAuth(),
  { confirmAction } = useEmhareConfirm();
const templates = ref<CatalogueTemplate[]>([]),
  selectedPath = ref(""),
  file = ref<File>(),
  result = ref<CatalogueImportResult>(),
  busy = ref(false),
  message = ref("");
const available = computed(() => templates.value.filter((t) => auth.hasPermission(t.permission)));
const current = computed(() => available.value.find((t) => t.path === selectedPath.value));
const base = useRuntimeConfig().app.baseURL.replace(/\/$/, "");
async function loadTemplates() {
  busy.value = true;
  message.value = "";
  try {
    templates.value = await api.request<CatalogueTemplate[]>(
      "/api/academic/catalogue-imports/templates",
    );
    selectedPath.value = available.value[0]?.path ?? "";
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
  if (!current.value || !file.value || busy.value) return;
  const preview = result.value;
  busy.value = true;
  message.value = "";
  try {
    if (
      mode === "APPLY" &&
      (preview?.mode !== "PREVIEW" ||
        !(await confirmAction({
          title: "Import these catalogue records?",
          text: `Create ${preview.rowCount} records in ${current.value.label}. Existing records will be preserved.`,
          confirmButtonText: "Import records",
        })))
    )
      return;
    const form = new FormData();
    form.append("file", file.value);
    form.append("mode", mode);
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
        <p v-if="templates.length && !available.length">
          Your staff role has no catalogue creation permissions.
        </p>
        <section v-if="available.length" class="space-y-4 rounded-lg border border-default p-4">
          <h2 class="text-lg font-semibold">1. Prepare the file</h2>
          <label class="block"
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
              Download a template and replace the sample records. Keep the header and column order.
              Use one worksheet, up to 500 data rows and 512 KiB. Use values only. Enter parent
              units before their children.
            </p>
            <div class="flex flex-wrap gap-4">
              <a
                class="font-medium text-primary underline"
                :download="current.path + '.csv'"
                :href="'data:text/csv;charset=utf-8,' + encodeURIComponent(current.exampleCsv)"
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
