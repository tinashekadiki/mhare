<script setup lang="ts">
// Author: Tinashe K
import { computed, onMounted, ref } from "vue";
import { useEmhareConfirm } from "@emhare/portal-shell/composables/useEmhareConfirm";
import { mountedPublicPath } from "@emhare/portal-shell/utils/public-path";
import type { NotificationTemplateSummary } from "@emhare/portal-shell/types/notifications";

const props = defineProps<{
  record: NotificationTemplateSummary;
  testing: boolean;
  canSend: boolean;
}>();
const emit = defineEmits<{ close: [] }>();
const api = useEmhareApi();
const { confirmAction } = useEmhareConfirm();
const path = "/api/notifications/templates/" + props.record.id;
const example = ref<{ subject: string; body: string; html: string }>();
const testing = ref(props.testing);
const busy = ref(false);
const address = ref("");
const error = ref("");
const feedback = ref("");
const valid = computed(() => /^[^\s@,;<>]+@[^\s@,;<>]+\.[a-z]{2,}$/i.test(address.value.trim()));
const html = computed(() =>
  example.value?.html
    .replaceAll("cid:uz-crest", mountedPublicPath("/images/brand/university-of-zimbabwe-logo.png"))
    .replaceAll(
      "cid:emhare-wordmark",
      mountedPublicPath("/images/brand/emhare-wordmark-blue-gold.png"),
    ),
);
onMounted(async () => {
  try {
    example.value = await api.request(path + "/preview?expectedVersion=" + props.record.version);
  } catch (reason) {
    error.value = api.errorMessage(
      reason,
      "Unable to load the template. Refresh the register and try again.",
    );
  }
});

async function send() {
  if (!valid.value || busy.value) return;
  const recipient = address.value.trim();
  busy.value = true;
  error.value = "";
  feedback.value = "";
  try {
    if (
      !(await confirmAction({
        title: "Send test email?",
        text:
          "Send a sample of " +
          props.record.name +
          " (version " +
          props.record.templateVersion +
          ") to " +
          recipient +
          "?",
        confirmButtonText: "Send test",
      }))
    )
      return;
    const result = await api.request<{ success: boolean; message: string }>(path + "/test-email", {
      method: "POST",
      body: { recipient, expectedVersion: props.record.version },
    });
    if (result.success) {
      feedback.value = result.message;
      address.value = "";
    } else error.value = result.message;
  } catch (reason) {
    error.value = api.errorMessage(
      reason,
      "Unable to confirm delivery. Check the inbox before trying again.",
    );
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <EmhareRecordDrawer
    :open="true"
    :title="testing ? 'Send test email' : 'Preview'"
    :description="
      record.name +
      ' · Version ' +
      record.templateVersion +
      ' · ' +
      record.channel.replace('_', ' ')
    "
    width="xl"
    :busy="busy"
    @update:open="emit('close')"
  >
    <div class="space-y-4">
      <p v-if="error" role="alert" class="text-sm text-error">{{ error }}</p>
      <p v-if="feedback" role="status" class="text-sm font-medium text-success">{{ feedback }}</p>
      <template v-if="example">
        <form
          v-if="testing && canSend"
          data-email-test
          class="flex flex-wrap items-end gap-3"
          @submit.prevent="send"
        >
          <UFormField label="Test email address" required class="min-w-48 flex-1">
            <UInput
              v-model="address"
              type="email"
              aria-label="Test email address"
              autocomplete="off"
              required
              maxlength="254"
              placeholder="name@example.org"
              icon="i-lucide-mail"
              class="w-full"
              :disabled="busy"
            />
          </UFormField>
          <UButton
            type="submit"
            icon="i-lucide-send"
            label="Send test email"
            :disabled="!valid || busy"
            :loading="busy"
          />
        </form>
        <p class="text-sm text-muted">
          Sample data only. Test emails have a [TEST] subject, with links disabled and attachments
          omitted.
        </p>
        <iframe
          v-if="testing || record.channel === 'EMAIL'"
          title="Email preview"
          sandbox=""
          referrerpolicy="no-referrer"
          class="block w-full rounded-md border border-default"
          style="height: clamp(26rem, 62vh, 48rem)"
          :srcdoc="html"
        />
        <article v-else class="space-y-3 rounded-md border border-default p-5">
          <h3 class="font-semibold">{{ example.subject }}</h3>
          <p class="whitespace-pre-wrap break-words">{{ example.body }}</p>
        </article>
      </template>
      <p v-else-if="!error" role="status">Loading preview…</p>
    </div>
    <template #footer>
      <div class="ml-auto flex items-center gap-2">
        <UButton
          label="Close"
          color="neutral"
          variant="outline"
          :disabled="busy"
          @click="emit('close')"
        />
        <UButton
          v-if="example && canSend && !testing"
          label="Send test email"
          icon="i-lucide-send"
          @click="testing = true"
        />
      </div>
    </template>
  </EmhareRecordDrawer>
</template>
