<script setup lang="ts">
import EmhareInfoTip from "@emhare/portal-shell/components/actions/EmhareInfoTip.vue";
// Author: Tinashe K
import { shallowRef, onBeforeUnmount } from "vue";
import { paymentMethodNames } from "@emhare/portal-shell/utils/payment-methods";
import EmhareRowAction from "@emhare/portal-shell/components/actions/EmhareRowAction.vue";
definePageMeta({ layout: "dashboard" });
const methods = [
  { code: "IVERI", name: paymentMethodNames.IVERI, detail: "Online card payments" },
  { code: "ECOCASH", name: paymentMethodNames.ECOCASH, detail: "Mobile money" },
  { code: "ZIMSWITCH", name: paymentMethodNames.ZIMSWITCH, detail: "Online card payments" },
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
type ConnectionResult = {
  operation: string;
  passed: boolean;
  httpStatus: number | null;
  response: string;
};
type PaymentDefaults = {
  testResult?: ConnectionResult | null;
  id: string;
  version: number;
  configured: string[];
  available: string[];
  active: string[];
  credentialsWritable: boolean;
  methods: Record<MethodCode, MethodSettings>;
};
function methodName(code: MethodCode) {
  return methods.find((method) => method.code === code)!.name;
}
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
      title: methodName(code) + " settings saved",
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
const lastTest = ref<(ConnectionResult & { method: string }) | null>(null);
const testing = ref<MethodCode | null>(null);
const busy = computed(() => saving.value || testing.value !== null);
const loading = ref(false);
const loadError = ref("");
const methodColumns = [
  { accessorKey: "methodName", header: "Payment method", enableHiding: false },
  { accessorKey: "detail", header: "Payment type" },
  { accessorKey: "currencies", header: "Accepted currencies" },
  { accessorKey: "status", header: "Setup status" },
  { accessorKey: "supportedCurrencies", header: "Supported currencies", hidden: true },
  { accessorKey: "connector", header: "Connector", hidden: true },
  { accessorKey: "environment", header: "Environment", hidden: true },
  { accessorKey: "code", header: "Method code", hidden: true },
  { id: "selection", header: "Show in both portals" },
  { id: "actions", header: "Actions" },
];
const methodRows = computed(() => {
  const defaults = settings.value;
  if (!defaults) return [];
  return methods.map(({ code, name, detail }) => {
    const config = defaults.methods[code];
    const available = defaults.available.includes(code);
    const configured = defaults.configured.includes(code);
    const status = defaults.active.includes(code)
      ? "Active"
      : available
        ? "Ready"
        : configured
          ? "Test required"
          : config.supportedCurrencies.length
            ? "Setup incomplete"
            : "Unavailable";
    return {
      code,
      methodName: name,
      detail,
      available,
      configured,
      status,
      currencies: config.currencies.join(" · ") || "—",
      supportedCurrencies: config.supportedCurrencies.join(" · ") || "—",
      connector: config.connection
        ? config.connection.enabled === "true"
          ? "Enabled"
          : "Disabled"
        : "—",
      environment: config.environmentReady ? "Ready" : "Not ready",
      logoDocumentId: config.logoDocumentId,
    };
  });
});
const viewing = shallowRef<(typeof methodRows.value)[number] | null>(null);
const changed = computed(() =>
  settings.value?.available.some(
    (code) => settings.value!.active.includes(code) !== selected.value.includes(code),
  ),
);
function applySettings(result: PaymentDefaults) {
  lastTest.value = null;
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
function responseSummary(result: ConnectionResult) {
  const status = result.httpStatus ? "HTTP " + result.httpStatus : "No HTTP response";
  return status + " · " + result.response;
}
async function testConnection(code: MethodCode) {
  const current = settings.value;
  if (
    !current ||
    busy.value ||
    changed.value ||
    !current.credentialsWritable ||
    !current.configured.includes(code)
  )
    return;
  lastTest.value = null;
  testing.value = code;
  try {
    const result = await api.request<PaymentDefaults>(endpoint + "/" + code + "/test-connection", {
      method: "POST",
      body: { version: current.version },
    });
    applySettings(result);
    if (result.testResult) lastTest.value = { ...result.testResult, method: methodName(code) };
    else if (!result.available.includes(code)) {
      await showError(
        methodName(code) + " connection failed",
        "Check the saved gateway and credentials, then test again.",
      );
    }
  } catch (error) {
    await refresh();
    await showError("Connection test could not finish", api.errorMessage(error));
  } finally {
    testing.value = null;
  }
}
async function save() {
  if (!settings.value || busy.value || !changed.value) return;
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
        <template #right>
          <UButton
            v-if="changed && settings"
            label="Undo"
            icon="i-lucide-undo-2"
            variant="ghost"
            color="neutral"
            :disabled="busy"
            @click="selected = [...settings.active]"
          />
          <UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :disabled="busy || changed || !!editing || !!viewing"
            :loading="loading"
            @click="refresh"
          />
          <UButton
            icon="i-lucide-save"
            label="Save defaults"
            :loading="saving"
            :disabled="busy || !changed"
            @click="save"
          />
        </template>
      </UDashboardNavbar>
    </template>
    <template #body>
      <UAlert
        v-if="loadError"
        title="Payment methods unavailable"
        color="error"
        :description="loadError"
      />

      <USkeleton v-else-if="loading" class="h-56 w-full" />
      <section
        v-else-if="settings"
        aria-labelledby="payment-heading"
        class="emhare-panel min-w-0 overflow-hidden"
      >
        <EmharePaginatedTable
          report="paymentMethods"
          :columns="methodColumns"
          :data="methodRows"
          aria-label="Online payment methods"
        >
          <template #toolbar>
            <div class="mr-auto flex items-center min-w-0 px-2">
              <h2 id="payment-heading" class="font-semibold text-highlighted">
                Online payment methods
              </h2>
              <EmhareInfoTip
                label="About payment methods"
                text="These methods apply to applicants and students. Connection tests do not take payments."
              />
            </div>
            <UButton
              label="Select ready methods"
              color="neutral"
              variant="outline"
              icon="i-lucide-list-checks"
              :disabled="busy || !settings.available.length"
              @click="selected = [...settings.available]"
            />
          </template>
          <template #methodName-cell="{ row: { original: method } }">
            <div class="flex items-center gap-2 font-semibold text-highlighted">
              <EmharePaymentMethodLogo
                v-if="method.logoDocumentId"
                :document-id="method.logoDocumentId"
                :name="method.methodName"
              />
              {{ method.methodName }}
            </div>
          </template>
          <template #status-cell="{ row: { original: method } }">
            <EmhareStatusPill
              :label="method.status"
              :tone="
                method.available
                  ? 'success'
                  : method.status === 'Unavailable'
                    ? 'neutral'
                    : 'warning'
              "
            />
          </template>
          <template #selection-cell="{ row: { original: method } }">
            <input
              type="checkbox"
              v-model="selected"
              :aria-label="method.methodName"
              :value="method.code"
              :disabled="busy || !method.available"
              class="size-4 align-middle accent-primary"
            />
          </template>
          <template #actions-cell="{ row: { original: method } }">
            <div class="flex items-center gap-1">
              <EmhareRowAction
                icon="i-lucide-plug-zap"
                label="Test connection"
                size="xs"
                variant="outline"
                class="whitespace-nowrap"
                :aria-label="'Test connection for ' + method.methodName"
                :title="
                  !settings.credentialsWritable
                    ? 'Finance credential key unavailable'
                    : !method.configured
                      ? 'Complete and save the configuration first'
                      : changed
                        ? 'Save or undo your selection first'
                        : 'Check the saved connection without taking payment'
                "
                :loading="testing === method.code"
                :disabled="busy || changed || !method.configured || !settings.credentialsWritable"
                @click="testConnection(method.code)"
              />
              <EmhareRowAction
                label="View"
                icon="i-lucide-eye"
                :aria-label="'View ' + method.methodName"
                :disabled="busy"
                @click="viewing = method"
              />
              <EmhareRowAction
                label="Configure"
                icon="i-lucide-sliders-horizontal"
                :aria-label="'Configure ' + method.methodName"
                :disabled="busy || changed"
                @click="configure(method.code)"
              />
            </div>
          </template>
        </EmharePaginatedTable>
        <div
          v-if="lastTest"
          role="status"
          class="flex items-start gap-3 border-t border-emhare-border px-4 py-3 text-sm"
          :class="lastTest.passed ? 'bg-success/5' : 'bg-error/5'"
        >
          <UIcon
            class="mt-0.5 size-5 shrink-0"
            :name="lastTest.passed ? 'i-lucide-circle-check' : 'i-lucide-circle-alert'"
            :class="lastTest.passed ? 'text-success' : 'text-error'"
          />
          <div class="min-w-0 grow space-y-1">
            <div class="flex flex-wrap items-center justify-between gap-x-4 gap-y-1">
              <p class="font-semibold text-highlighted">
                {{ lastTest.method }} connection {{ lastTest.passed ? "successful" : "failed" }}
              </p>
              <code class="break-all text-xs text-muted">{{ lastTest.operation }}</code>
            </div>
            <p class="break-words text-default">Response · {{ responseSummary(lastTest) }}</p>
          </div>
          <UButton
            aria-label="Dismiss test result"
            icon="i-lucide-x"
            size="xs"
            color="neutral"
            variant="ghost"
            @click="lastTest = null"
          />
        </div>
        <p
          v-if="changed"
          class="border-t border-emhare-border px-4 py-2 text-sm text-muted"
          role="status"
        >
          Save or undo your selection before configuring or testing a method.
        </p>
      </section>

      <EmhareRecordDrawer
        v-if="viewing && settings"
        :open="!!viewing"
        :title="viewing.methodName"
        :description="viewing.detail"
        @update:open="viewing = null"
      >
        <dl class="grid grid-cols-2 gap-3 text-sm">
          <dt class="text-muted">Setup status</dt>
          <dd>{{ viewing.status }}</dd>
          <dt class="text-muted">Shown to applicants and students</dt>
          <dd>{{ settings.active.includes(viewing.code) ? "Yes" : "No" }}</dd>
          <dt class="text-muted">Accepted currencies</dt>
          <dd>{{ viewing.currencies }}</dd>
          <dt class="text-muted">Supported currencies</dt>
          <dd>{{ viewing.supportedCurrencies }}</dd>
          <dt class="text-muted">Connector</dt>
          <dd>{{ viewing.connector }}</dd>
          <dt class="text-muted">Environment</dt>
          <dd>{{ viewing.environment }}</dd>
        </dl>
        <div v-if="settings.methods[viewing.code].connection" class="space-y-2 text-sm">
          <h3 class="font-semibold">Connection</h3>
          <dl class="space-y-2">
            <template v-for="(label, key) in connectionLabels" :key="key">
              <div v-if="settings.methods[viewing.code].connection?.[key]">
                <dt class="text-muted">{{ label }}</dt>
                <dd class="break-all">{{ settings.methods[viewing.code].connection?.[key] }}</dd>
              </div>
            </template>
          </dl>
        </div>
        <div class="space-y-2 text-sm">
          <h3 class="font-semibold">Merchant credentials</h3>
          <dl class="space-y-2">
            <div
              v-for="(label, key) in credentialFields[viewing.code]"
              :key="key"
              class="flex justify-between gap-2"
            >
              <dt>{{ label }}</dt>
              <dd>
                {{
                  settings.methods[viewing.code].configuredKeys.includes(key)
                    ? "Stored"
                    : "Not stored"
                }}
              </dd>
            </div>
          </dl>
        </div>
        <template #footer>
          <UButton
            label="Close"
            class="ml-auto"
            color="neutral"
            variant="outline"
            @click="viewing = null"
          />
        </template>
      </EmhareRecordDrawer>

      <EmhareRecordDrawer
        v-if="editing && settings"
        :open="!!editing"
        :title="'Configure ' + methodName(editing)"
        width="xl"
        form-id="payment-method-form"
        submit-label="Save method"
        :busy="saving"
        @update:open="closeEditor"
      >
        <form id="payment-method-form" class="space-y-5" @submit.prevent="saveMethod">
          <fieldset :disabled="saving" class="min-w-0 space-y-5">
            <div class="flex flex-wrap items-center gap-4">
              <img
                v-if="preview"
                :src="preview"
                class="h-12 w-24 object-contain"
                alt="New logo preview"
              />
              <label class="text-sm font-medium">
                <span>{{
                  settings.methods[editing].logoDocumentId ? "Replace logo" : "Upload logo"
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
                v-if="settings.methods[editing].connection"
                :disabled="!settings.credentialsWritable"
                class="mb-5 min-w-0 space-y-3"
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
                  Changing credentials, connection settings or currencies disables this method until
                  it is tested and selected again.
                </p>
                <div class="grid gap-3 sm:grid-cols-2">
                  <template v-for="(label, key) in connectionLabels" :key="key">
                    <label
                      v-if="key in connection"
                      class="min-w-0 text-sm font-medium"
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
                          key === 'baseUrl' || (key === 'gatewayUrl' && editing === 'IVERI')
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
                <EmhareInfoTip
                  v-if="editing === 'ZIMSWITCH'"
                  label="Brand codes"
                  text="Separate brand codes with spaces."
                />
              </fieldset>
              <fieldset class="space-y-2">
                <legend class="font-medium text-sm">Accepted currencies</legend>
                <div class="flex flex-wrap gap-5">
                  <label
                    v-for="currency in settings.methods[editing].supportedCurrencies"
                    :key="currency"
                    class="flex items-center gap-2 text-sm"
                  >
                    <input
                      type="checkbox"
                      class="size-4 accent-primary"
                      v-model="currencies"
                      :value="currency"
                    />{{ currency }}
                  </label>
                </div>
                <EmhareInfoTip
                  v-if="editing === 'IVERI'"
                  label="iVeri currencies"
                  text="Select the currencies enabled by your bank for this iVeri application ID."
                />
                <p v-if="editing === 'ECOCASH'" class="text-sm text-muted">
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
                      ? "Leave stored credentials blank to keep their current values."
                      : "Credential editing is unavailable until the Finance encryption key is mounted."
                  }}
                </p>
                <div class="grid gap-4 sm:grid-cols-2">
                  <label
                    v-for="(label, key) in credentialFields[editing]"
                    :key="key"
                    class="text-sm font-medium"
                  >
                    <span class="flex items-center justify-between gap-2"
                      >{{ label
                      }}<span
                        v-if="settings.methods[editing].configuredKeys.includes(key)"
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
                        settings.methods[editing].configuredKeys.includes(key)
                          ? '••••••••'
                          : 'Enter value'
                      "
                    />
                  </label>
                </div>
              </div>
            </div>
          </fieldset>
        </form>
      </EmhareRecordDrawer>
    </template>
  </UDashboardPanel>
</template>
