<script setup lang="ts">
// Author: Tinashe K
import { shallowRef, onBeforeUnmount } from "vue";
definePageMeta({ layout: "dashboard" });
const methods = [
  { code: "IVERI", name: "iVeri", detail: "Online card payments" },
  { code: "ECOCASH", name: "EcoCash", detail: "Mobile money" },
  { code: "ZIMSWITCH", name: "ZimSwitch", detail: "Online card payments" },
] as const;
type MethodCode = (typeof methods)[number]["code"];
type MethodSettings = {
  supportedCurrencies: string[];
  currencies: string[];
  logoDocumentId: string | null;
  configuredKeys: string[];
  environmentReady: boolean;
  connection?: Record<string, string>;
};
type PaymentDefaults = {
  id: string;
  version: number;
  available: string[];
  active: string[];
  credentialsWritable: boolean;
  methods: Record<MethodCode, MethodSettings>;
};
const credentialFields: Record<MethodCode, Record<string, string>> = {
  IVERI: { applicationId: "Application ID", sharedSecret: "Shared secret (optional)" },
  ECOCASH: {
    username: "API username",
    password: "API password",
    merchantCode: "Merchant code",
    merchantPin: "Merchant PIN",
    merchantNumber: "Merchant number",
    terminalId: "Terminal ID",
    location: "Location",
    superMerchantName: "Super merchant name",
    merchantName: "Merchant name",
  },
  ZIMSWITCH: { entityId: "Entity ID", accessToken: "Access token" },
};
const cardUrls = [
  "https://portal.host.iveri.com/Lite/Authorise.aspx",
  "https://portal.nedsecure.co.za/Lite/Authorise.aspx",
];
const walletUrls = [
  "https://payonline.econet.co.zw/ecocashGateway-preprod/payment/v1",
  "https://developers.ecocash.co.zw/sandbox/payment/v1",
];
const connectionLabels: Record<string, string> = {
  gatewayUrl: "Gateway URL",
  successfulUrl: "Success return URL",
  failUrl: "Failure return URL",
  tryLaterUrl: "Retry return URL",
  errorUrl: "Error return URL",
  baseUrl: "Payment API URL",
  notifyUrl: "Notification URL",
  brands: "Card brands from your bank",
  testMode: "Test mode",
};
const connection = ref<Record<string, string>>({});
const editing = ref<MethodCode | null>(null);
const currencies = ref<string[]>([]);
const replacements = ref<Record<string, string>>({});
const logo = shallowRef<File | null>(null);
const preview = ref("");
function clearPreview() {
  if (preview.value) URL.revokeObjectURL(preview.value);
  preview.value = "";
  logo.value = null;
}
onBeforeUnmount(clearPreview);
function closeEditor() {
  clearPreview();
  editing.value = null;
  replacements.value = {};
  connection.value = {};
}
function configure(code: MethodCode) {
  closeEditor();
  editing.value = code;
  connection.value = { ...settings.value!.methods[code].connection };
  currencies.value = [...settings.value!.methods[code].currencies];
}
async function chooseLogo(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  if (!file) return;
  clearPreview();
  if (
    !["image/png", "image/jpeg"].includes(file.type) ||
    file.size > 2 * 1024 * 1024 ||
    !file.size
  ) {
    input.value = "";
    await showError("Logo not accepted", "Choose a PNG or JPEG image up to 2 MB.");
    return;
  }
  logo.value = file;
  preview.value = URL.createObjectURL(file);
}
async function saveMethod() {
  if (!editing.value || !settings.value || saving.value) return;
  const code = editing.value;
  saving.value = true;
  let uploadingLogo = !!logo.value;
  try {
    let logoDocumentId = settings.value.methods[code].logoDocumentId;
    if (logo.value) {
      const upload = new FormData();
      upload.set("file", logo.value);
      upload.set("documentTypeCode", "PAYMENT_METHOD_LOGO");
      upload.set("ownerType", "FINANCE_RECORD");
      upload.set("ownerId", settings.value.id);
      const stored = await api.request<{ id: string }>("/api/documents/uploads", {
        method: "POST",
        body: upload,
      });
      logoDocumentId = stored.id;
      uploadingLogo = false;
    }
    const credentials = Object.fromEntries(
      Object.entries(replacements.value).filter(([, value]) => value.trim()),
    );
    const result = await api.request<PaymentDefaults>(endpoint + "/" + code, {
      method: "PUT",
      body: {
        version: settings.value.version,
        logoDocumentId,
        credentials,
        ...(settings.value.methods[code].connection ? { connection: connection.value } : {}),
        currencies: currencies.value,
      },
    });
    applySettings(result);
    closeEditor();
    toast.add({
      title: methods.find((item) => item.code === code)!.name + " settings saved",
      color: "success",
    });
  } catch (error) {
    await showError(
      uploadingLogo ? "Logo could not be uploaded" : "Method could not be saved",
      api.errorMessage(error),
    );
  } finally {
    saving.value = false;
  }
}
const endpoint = "/api/finance/defaults/payment-methods";
const api = useEmhareApi();
const toast = useToast();
const { showError } = useEmhareConfirm();
const settings = ref<PaymentDefaults | null>(null);
const selected = ref<string[]>([]);
const saving = ref(false);
const loading = ref(false);
const loadError = ref("");
const changed = computed(() =>
  settings.value?.available.some(
    (code) => settings.value!.active.includes(code) !== selected.value.includes(code),
  ),
);
const selectLabel =
  typeof window !== "undefined" && window.location.hostname === "events.uz.ac.zw"
    ? "Show all configured TEST payment methods"
    : "Show all configured payment methods";
function applySettings(result: PaymentDefaults) {
  settings.value = result;
  selected.value = [...result.active];
}
async function refresh() {
  loading.value = true;
  loadError.value = "";
  try {
    applySettings(await api.request<PaymentDefaults>(endpoint));
  } catch (error) {
    loadError.value = api.errorMessage(error, "Payment methods could not be loaded.");
  } finally {
    loading.value = false;
  }
}
async function save() {
  if (!settings.value || saving.value || !changed.value) return;
  saving.value = true;
  try {
    applySettings(
      await api.request<PaymentDefaults>(endpoint, {
        method: "PUT",
        body: { active: selected.value, version: settings.value.version },
      }),
    );
    toast.add({ title: "Payment methods saved", color: "success" });
  } catch (error) {
    await showError("Defaults could not be saved", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}
onMounted(refresh);
</script>
<template>
  <UDashboardPanel>
    <template #header>
      <UDashboardNavbar title="Finance defaults">
        <template #leading><UDashboardSidebarCollapse /></template>
        <template #right
          ><UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :disabled="saving || !!editing"
            :loading="loading"
            @click="refresh"
        /></template>
      </UDashboardNavbar>
    </template>
    <template #body>
      <UAlert
        v-if="loadError"
        title="Payment methods unavailable"
        color="error"
        :description="loadError"
      />
      <USkeleton v-else-if="loading" class="h-56 max-w-3xl" />
      <form
        v-else-if="settings"
        class="max-w-3xl"
        @submit.prevent="editing ? saveMethod() : save()"
      >
        <UCard>
          <div class="space-y-2 pb-4">
            <h2 class="font-semibold text-highlighted">Online application payments</h2>
            <p class="text-sm text-muted">
              Applicants see selected methods that support their fee currency. A method must be
              fully configured before you can select it.
            </p>
            <UButton
              type="button"
              :label="selectLabel"
              color="primary"
              variant="outline"
              :disabled="saving || !!editing || !settings.available.length"
              @click="selected = [...settings.available]"
            />
          </div>
          <fieldset :disabled="saving" class="divide-y divide-default border-y border-default">
            <legend class="sr-only">Payment methods</legend>
            <div v-for="method in methods" :key="method.code" class="py-4">
              <div class="flex flex-wrap items-center gap-3">
                <label class="flex grow items-center gap-3">
                  <input
                    type="checkbox"
                    v-model="selected"
                    :aria-label="method.name"
                    :value="method.code"
                    :disabled="!!editing || !settings.available.includes(method.code)"
                    class="size-4 accent-primary"
                  />
                  <EmharePaymentMethodLogo
                    v-if="settings.methods[method.code].logoDocumentId"
                    :document-id="settings.methods[method.code].logoDocumentId!"
                    :name="method.name"
                  />
                  <span
                    ><span class="block font-semibold text-highlighted">{{ method.name }}</span>
                    <span class="text-sm text-muted">{{ method.detail }}</span></span
                  >
                </label>
                <span class="text-xs text-muted">{{
                  settings.available.includes(method.code)
                    ? settings.methods[method.code].currencies.join(" · ")
                    : "Setup incomplete"
                }}</span>
                <UButton
                  type="button"
                  variant="outline"
                  color="neutral"
                  :aria-label="'Configure ' + method.name"
                  label="Configure"
                  :disabled="changed || !!editing"
                  @click="configure(method.code)"
                />
              </div>
              <div
                v-if="editing === method.code"
                class="mt-4 space-y-5 rounded-lg bg-elevated/50 p-4"
              >
                <div class="flex flex-wrap items-center gap-4">
                  <img
                    v-if="preview"
                    :src="preview"
                    class="h-12 w-24 object-contain"
                    alt="New logo preview"
                  />
                  <label class="text-sm font-medium">
                    <span>{{
                      settings.methods[method.code].logoDocumentId ? "Replace logo" : "Upload logo"
                    }}</span>
                    <input
                      type="file"
                      accept="image/png,image/jpeg"
                      class="mt-2 block max-w-full file:mr-3 file:rounded-md file:border file:border-default file:bg-default file:px-3 file:py-1.5 file:text-primary"
                      @change="chooseLogo"
                    />
                    <span class="mt-1 block text-xs text-muted">PNG or JPEG up to 2 MB</span>
                  </label>
                </div>
                <div class="space-y-4">
                  <fieldset
                    v-if="settings.methods[method.code].connection"
                    :disabled="!settings.credentialsWritable"
                    class="space-y-3 mb-5"
                  >
                    <legend class="text-sm font-semibold">Connection</legend>
                    <label class="flex gap-2 text-sm items-center">
                      <input
                        type="checkbox"
                        name="enabled"
                        v-model="connection.enabled"
                        true-value="true"
                        false-value="false"
                        class="size-4 accent-primary"
                      />
                      Enable connector
                    </label>
                    <p class="text-xs text-muted">
                      Use the gateway assigned by your bank and TEST merchant details. Keep the
                      return addresses registered for this portal. After setup, select the method
                      and save defaults to show it to applicants.
                    </p>
                    <div class="grid gap-3 sm:grid-cols-2">
                      <template v-for="(label, key) in connectionLabels" :key="key">
                        <label
                          v-if="key in connection"
                          class="text-sm font-medium"
                          :class="key.endsWith('Url') ? 'sm:col-span-2' : ''"
                        >
                          {{ label }}
                          <select
                            v-if="key === 'testMode'"
                            name="testMode"
                            v-model="connection[key]"
                            class="mt-1 block w-full rounded-md border border-default bg-default px-3 py-2"
                          >
                            <option value="INTERNAL">Internal</option>
                            <option value="EXTERNAL">External</option>
                          </select>
                          <select
                            v-else-if="
                              key === 'baseUrl' || (key === 'gatewayUrl' && method.code === 'IVERI')
                            "
                            v-model="connection[key]"
                            :name="key"
                            class="mt-1 block w-full rounded-md border border-default bg-default px-3 py-2"
                          >
                            <option
                              v-for="endpointUrl in new Set([
                                connection[key],
                                ...(key === 'baseUrl' ? walletUrls : cardUrls),
                              ])"
                              :key="endpointUrl"
                              :value="endpointUrl"
                            >
                              {{ endpointUrl }}
                            </option>
                          </select>
                          <input
                            v-else
                            v-model.trim="connection[key]"
                            :name="key"
                            :type="key === 'brands' ? 'text' : 'url'"
                            autocomplete="off"
                            class="mt-1 block w-full rounded-md border border-default bg-default px-3 py-2 focus:outline-primary"
                          />
                        </label>
                      </template>
                    </div>
                    <p v-if="method.code === 'ZIMSWITCH'" class="text-xs text-muted">
                      Separate brand codes with spaces. Applicants return to the payment step of
                      their own application.
                    </p>
                  </fieldset>
                  <fieldset class="space-y-2">
                    <legend class="font-medium text-sm">Accepted currencies</legend>
                    <div class="flex flex-wrap gap-5">
                      <label
                        v-for="currency in settings.methods[method.code].supportedCurrencies"
                        :key="currency"
                        class="flex items-center gap-2 text-sm"
                      >
                        <input
                          type="checkbox"
                          class="size-4 accent-primary"
                          v-model="currencies"
                          :disabled="
                            method.code === 'IVERI' &&
                            currencies.length > 0 &&
                            !currencies.includes(currency)
                          "
                          :value="currency"
                        />{{ currency }}
                      </label>
                    </div>
                    <p v-if="method.code === 'IVERI'" class="text-sm text-muted">
                      Select the single currency assigned to your iVeri application ID.
                    </p>
                    <p v-if="method.code === 'ECOCASH'" class="text-sm text-muted">
                      EcoCash uses ZiG for ZWG payments.
                    </p>
                    <p v-if="!currencies.length" class="text-sm text-warning">
                      Select at least one currency to enable this method.
                    </p>
                  </fieldset>
                  <div class="space-y-2">
                    <h3 class="text-sm font-semibold">Merchant credentials</h3>
                    <p class="text-sm text-muted">
                      {{
                        settings.credentialsWritable
                          ? "All fields are required unless marked optional. Leave a stored field blank to keep its current value."
                          : "Credential editing is unavailable until the Finance encryption key is mounted."
                      }}
                    </p>
                    <div class="grid gap-4 sm:grid-cols-2">
                      <label
                        v-for="(label, key) in credentialFields[method.code]"
                        :key="key"
                        class="text-sm font-medium"
                      >
                        <span class="flex items-center justify-between gap-2"
                          >{{ label
                          }}<span
                            v-if="settings.methods[method.code].configuredKeys.includes(key)"
                            class="text-xs text-success"
                            >Stored</span
                          ></span
                        >
                        <input
                          :name="key"
                          :aria-label="label"
                          type="password"
                          autocomplete="new-password"
                          data-clarity-mask="true"
                          :disabled="!settings.credentialsWritable"
                          v-model="replacements[key]"
                          maxlength="1024"
                          class="mt-1 block w-full rounded-md border border-default bg-default px-3 py-2 focus:outline-primary"
                          :placeholder="
                            settings.methods[method.code].configuredKeys.includes(key)
                              ? '••••••••'
                              : 'Enter value'
                          "
                        />
                      </label>
                    </div>
                  </div>
                </div>
                <div class="mt-4 flex justify-end gap-3">
                  <UButton
                    type="button"
                    label="Cancel"
                    color="neutral"
                    variant="outline"
                    @click="closeEditor"
                  />
                  <UButton
                    type="button"
                    label="Save method"
                    :loading="saving"
                    @click="saveMethod"
                  />
                </div>
              </div>
            </div>
          </fieldset>
          <div v-if="!editing" class="mt-5 flex justify-end">
            <UButton type="submit" label="Save defaults" :loading="saving" :disabled="!changed" />
          </div>
        </UCard>
      </form>
    </template>
  </UDashboardPanel>
</template>
