<script setup lang="ts">
// Author: Tinashe K
import { computed, onMounted, ref } from "vue";
type Mode = "DEFAULT" | "DISABLED" | "CUSTOM";
type Provider = "LOCAL_LOG" | "DISABLED" | "SMTP" | "SMS_HTTPS";
interface Settings {
  mode: Mode;
  provider: Provider;
  endpoint: string | null;
  port: number | null;
  security: "STARTTLS" | "TLS" | null;
  sender: string | null;
  displayName: string | null;
  username: string | null;
  credentialStored: boolean;
  storageReady: boolean;
  version: number;
}
type Feedback = { success: boolean; message: string };
const { channel } = defineProps<{ channel: "EMAIL" | "SMS" }>();
const email = channel === "EMAIL";
const label = email ? "Email" : "SMS";
const noun = email ? "email" : "SMS";
const path = "/api/notifications/defaults/" + channel;
const names: Record<Provider, string> = {
  DISABLED: "Disabled",
  LOCAL_LOG: "Log only",
  SMTP: "SMTP",
  SMS_HTTPS: "HTTPS gateway",
};
const api = useEmhareApi();
const { confirmAction } = useEmhareConfirm();
const saved = ref<Settings>();
const busy = ref(false);
const feedback = ref<Feedback>();
const recipient = ref("");
function fields(data?: Settings) {
  return {
    mode: data?.mode ?? "DEFAULT",
    endpoint: data?.endpoint ?? "",
    port: data?.port ?? 587,
    security: data?.security ?? "STARTTLS",
    sender: data?.sender ?? "",
    displayName: data?.displayName ?? "",
    username: data?.username ?? "",
    credential: "",
  };
}
const draft = ref(fields());
const custom = computed(() => draft.value.mode === "CUSTOM");
const dirty = computed(() => JSON.stringify(draft.value) !== JSON.stringify(fields(saved.value)));
const active = computed(
  () => saved.value?.provider === "SMTP" || saved.value?.provider === "SMS_HTTPS",
);
async function run(operation: () => Promise<Feedback | undefined>) {
  busy.value = true;
  feedback.value = undefined;
  try {
    feedback.value = await operation();
  } catch (error) {
    feedback.value = {
      success: false,
      message: api.errorMessage(error, "Could not complete the request."),
    };
  } finally {
    busy.value = false;
  }
}
function load() {
  return run(async () => {
    saved.value = await api.request<Settings>(path);
    draft.value = fields(saved.value);
    return undefined;
  });
}
onMounted(load);
async function importCredential(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  if (!file) return;
  input.value = "";
  busy.value = true;
  draft.value.credential = "";
  feedback.value = undefined;
  try {
    const value = file.size > 2050 ? "" : (await file.text()).replace(/\r?\n$/, "");
    if (!value.trim() || value.length > 2048 || /[\r\n\0]/.test(value)) throw new Error();
    draft.value.credential = value;
    feedback.value = {
      success: true,
      message: "Credential loaded locally. Save to apply the change.",
    };
  } catch {
    feedback.value = {
      success: false,
      message: "Choose a text file containing one credential only.",
    };
  } finally {
    busy.value = false;
  }
}
async function save() {
  const current = saved.value!;
  if (
    !(await confirmAction({
      title: "Save " + noun + " defaults?",
      text: custom.value
        ? "Queued messages and retries will use this provider immediately."
        : "This removes any saved custom credentials for this channel.",
      confirmButtonText: "Save defaults",
      icon: "warning",
    }))
  )
    return;
  await run(async () => {
    const { mode, endpoint, port, security, sender, displayName, username, credential } =
      draft.value;
    saved.value = await api.request<Settings>(path, {
      method: "PUT",
      body: {
        mode,
        expectedVersion: current.version,
        ...(custom.value
          ? {
              endpoint,
              sender,
              credential,
              ...(email ? { port, security, displayName, username } : {}),
            }
          : {}),
      },
    });
    draft.value = fields(saved.value);
    return { success: true, message: label + " defaults saved." };
  });
}
async function test(send: boolean) {
  const address = send ? recipient.value.trim() : null;
  if (
    send &&
    !(await confirmAction({
      title: "Send test " + noun + "?",
      text: "A test message will be sent to " + address + ".",
      confirmButtonText: "Send test",
      icon: "question",
    }))
  )
    return;
  await run(() =>
    api.request<Feedback>(path + "/test", {
      method: "POST",
      body: { recipient: address, expectedVersion: saved.value!.version },
    }),
  );
}
</script>
<template>
  <section
    class="rounded-lg border border-default bg-default p-4"
    :aria-label="label + ' defaults'"
  >
    <div class="mb-4 flex flex-wrap items-center justify-between gap-2">
      <h2 class="flex items-center gap-2 font-semibold">
        <UIcon
          :name="email ? 'i-lucide-mail' : 'i-lucide-message-square'"
          class="size-5 text-primary"
        />{{ label }}
      </h2>
      <span v-if="saved" class="rounded-md bg-muted px-2 py-1 text-xs font-medium"
        >Current · {{ names[saved.provider] }}</span
      >
    </div>
    <fieldset v-if="saved" :disabled="busy" class="min-w-0 space-y-3">
      <label
        >Delivery mode<select v-model="draft.mode" :aria-label="label + ' mode'">
          <option value="DEFAULT">Use deployment default</option>
          <option value="CUSTOM">{{ email ? "Configure SMTP" : "Configure HTTPS gateway" }}</option>
          <option value="DISABLED">Disable delivery</option>
        </select></label
      >
      <template v-if="custom">
        <p v-if="!saved.storageReady" class="text-sm text-error">
          Credential storage is unavailable. Ask the server administrator to mount the notification
          key.
        </p>
        <label
          >{{ email ? "SMTP host" : "HTTPS gateway URL"
          }}<input
            :id="channel + '-endpoint'"
            v-model.trim="draft.endpoint"
            :placeholder="email ? 'smtp.example.org' : 'https://sms.example.org/send'"
            maxlength="500"
        /></label>
        <template v-if="email">
          <div class="grid grid-cols-2 gap-3">
            <label
              >Port<select v-model.number="draft.port">
                <option v-for="port in [587, 465, 2525]" :key="port" :value="port">
                  {{ port }}
                </option>
              </select></label
            >
            <label
              >Encryption<select v-model="draft.security">
                <option value="STARTTLS">STARTTLS</option>
                <option value="TLS">Implicit TLS</option>
              </select></label
            >
          </div>
          <label
            >SMTP username<input
              id="EMAIL-username"
              v-model.trim="draft.username"
              autocomplete="off"
              maxlength="254"
          /></label>
          <label
            >Sender name<input
              id="EMAIL-displayName"
              v-model.trim="draft.displayName"
              maxlength="120"
          /></label>
        </template>
        <p v-else class="text-xs text-muted">
          POST JSON with to, from and message using a bearer token. Return a 2xx response with a
          messageId to confirm acceptance.
        </p>
        <label
          >{{ email ? "From address" : "Sender ID or international number"
          }}<input
            :id="channel + '-sender'"
            v-model.trim="draft.sender"
            :placeholder="email ? 'admissions@example.org' : 'UZ'"
            maxlength="254"
        /></label>
        <label
          >{{ email ? "SMTP password" : "Bearer token"
          }}<input
            :id="channel + '-credential'"
            v-model="draft.credential"
            type="password"
            autocomplete="new-password"
            :placeholder="
              saved.credentialStored ? 'Leave blank to keep saved credential' : 'Required'
            "
            maxlength="2048"
        /></label>
        <details class="text-xs text-muted">
          <summary class="cursor-pointer font-medium text-primary">
            Load credential from a file
          </summary>
          <p class="mt-2">
            Select a text file containing only the password or token. The file stays on this device.
            Save to apply its contents.
          </p>
          <input
            type="file"
            :id="channel + '-import'"
            accept=".txt,text/plain"
            :aria-label="'Load ' + noun + ' credential'"
            @change="importCredential"
          />
        </details>
        <p v-if="saved.credentialStored" class="text-xs text-muted">
          Re-enter the credential when changing the server or account.
        </p>
      </template>
      <p v-else-if="!active" class="text-sm text-muted">
        No external messages are being sent through this channel.
      </p>
      <div class="flex flex-wrap gap-2">
        <UButton
          :label="'Save ' + noun + ' defaults'"
          :disabled="!dirty || (custom && !saved.storageReady)"
          @click="save"
        />
        <UButton
          v-if="dirty"
          label="Discard changes"
          variant="outline"
          color="neutral"
          @click="
            draft = fields(saved);
            feedback = undefined;
          "
        />
      </div>
      <div v-if="active && !dirty" class="space-y-3 border-t border-default pt-3">
        <UButton
          v-if="email"
          label="Check SMTP connection"
          color="neutral"
          variant="outline"
          @click="test(false)"
        />
        <label
          >{{ email ? "Test email address" : "Test phone number"
          }}<input
            :id="channel + '-recipient'"
            v-model.trim="recipient"
            :placeholder="email ? 'you@example.org' : '+263…'"
            maxlength="254"
        /></label>
        <UButton
          :label="'Send test ' + noun"
          :disabled="!recipient"
          variant="outline"
          @click="test(true)"
        />
      </div>
    </fieldset>
    <UButton v-else :label="'Reload ' + noun" :loading="busy" @click="load" />
    <p
      v-if="feedback"
      role="status"
      class="mt-3 text-sm font-medium"
      :class="feedback.success ? 'text-success' : 'text-error'"
    >
      {{ feedback.message }}
    </p>
  </section>
</template>
<style scoped>
label {
  display: block;
  font-size: 0.875rem;
  font-weight: 500;
}
input,
select {
  display: block;
  margin-top: 0.25rem;
  width: 100%;
  border: 1px solid var(--ui-border-accented);
  border-radius: 0.375rem;
  padding: 0.5rem 0.625rem;
  background: var(--ui-bg);
  font-weight: 400;
}
input:focus,
select:focus {
  outline: 2px solid var(--ui-primary);
  outline-offset: 1px;
}
</style>
