<script setup lang="ts">
// Author: Tinashe K
definePageMeta({ layout: "dashboard" });

type ApplicationNumberDefaults = { prefix: string; sequenceDigits: number; version: number };
const endpoint = "/api/admissions/defaults/application-number";
const api = useEmhareApi();
const toast = useToast();
const { showError } = useEmhareConfirm();
const saved = ref<ApplicationNumberDefaults | null>(null);
const prefix = ref("");
const sequenceDigits = ref(5);
const loading = ref(false);
const saving = ref(false);
const loadError = ref("");
const normalizedPrefix = computed(() => prefix.value.trim().toUpperCase());
const validPrefix = computed(() => /^[A-Z]{1,6}$/.test(normalizedPrefix.value));
const validDigits = computed(
  () =>
    Number.isInteger(sequenceDigits.value) &&
    sequenceDigits.value >= 1 &&
    sequenceDigits.value <= 12,
);
const canSave = computed(
  () =>
    validPrefix.value &&
    validDigits.value &&
    (normalizedPrefix.value !== saved.value?.prefix ||
      sequenceDigits.value !== saved.value.sequenceDigits),
);

function applySettings(settings: ApplicationNumberDefaults) {
  saved.value = settings;
  prefix.value = settings.prefix;
  sequenceDigits.value = settings.sequenceDigits;
}

async function loadDefaults() {
  loading.value = true;
  loadError.value = "";
  try {
    applySettings(await api.request<ApplicationNumberDefaults>(endpoint));
  } catch (error) {
    loadError.value = api.errorMessage(error, "Application numbering could not be loaded.");
  } finally {
    loading.value = false;
  }
}

async function saveDefaults() {
  if (!saved.value || saving.value || !canSave.value) return;
  saving.value = true;
  try {
    applySettings(
      await api.request<ApplicationNumberDefaults>(endpoint, {
        method: "PUT",
        body: {
          prefix: normalizedPrefix.value,
          sequenceDigits: sequenceDigits.value,
          version: saved.value.version,
        },
      }),
    );
    toast.add({ title: "Application numbering saved", color: "success" });
  } catch (error) {
    await showError("Defaults could not be saved", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}
onMounted(loadDefaults);
</script>

<template>
  <UDashboardPanel>
    <template #header>
      <UDashboardNavbar title="Admissions defaults">
        <template #leading><UDashboardSidebarCollapse /></template>
        <template #right>
          <UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :disabled="saving"
            :loading="loading"
            @click="loadDefaults"
          />
        </template>
      </UDashboardNavbar>
    </template>
    <template #body>
      <div class="w-full max-w-3xl">
        <UAlert
          v-if="loadError"
          title="Defaults unavailable"
          :description="loadError"
          color="error"
          variant="soft"
        />
        <USkeleton v-else-if="loading" class="h-52 w-full" />
        <form
          v-else-if="saved"
          class="rounded-lg border border-default bg-default"
          @submit.prevent="saveDefaults"
        >
          <div class="space-y-5 p-5">
            <div>
              <h2 class="text-lg font-semibold text-highlighted">Application numbers</h2>
              <p class="mt-1 text-sm text-muted">
                Changes apply to new applications only. Existing numbers stay the same.
              </p>
            </div>
            <div class="grid gap-4 sm:grid-cols-2">
              <UFormField
                label="Prefix"
                help="Use 1 to 6 letters."
                :error="!validPrefix && 'Enter 1 to 6 letters from A to Z.'"
              >
                <UInput v-model="prefix" maxlength="6" class="w-full" :disabled="saving" />
              </UFormField>
              <UFormField
                label="Minimum sequence digits"
                help="The sequence expands automatically when needed."
                :error="!validDigits && 'Enter a whole number from 1 to 12.'"
              >
                <UInput
                  v-model.number="sequenceDigits"
                  type="number"
                  :min="1"
                  :max="12"
                  step="1"
                  class="w-full"
                  :disabled="saving"
                />
              </UFormField>
            </div>
            <div class="rounded-md bg-uzazure-50 p-4 text-sm text-uzazure-950" aria-live="polite">
              <p v-if="validPrefix && validDigits">
                First number for a 2027 intake
                <strong class="ml-2 font-mono text-base"
                  >{{ normalizedPrefix }}27{{ "1".padStart(sequenceDigits, "0") }}</strong
                >
              </p>
              <p class="mt-1">
                The two digits after the prefix identify the intake year. Intakes in the same year
                share a sequence for each prefix. Changing the width keeps the sequence running.
              </p>
            </div>
          </div>
          <div class="flex justify-end border-t border-default px-5 py-3">
            <UButton
              type="submit"
              label="Save defaults"
              icon="i-lucide-save"
              :disabled="!canSave"
              :loading="saving"
            />
          </div>
        </form>
      </div>
    </template>
  </UDashboardPanel>
</template>
